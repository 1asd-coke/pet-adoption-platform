package com.clawpet.controller;

import com.clawpet.common.Result;
import com.clawpet.service.AuditService;
import com.clawpet.service.AuthService;
import com.clawpet.task.FileCleanupTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.sql.DataSource;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 清理/重置控制器（仅管理员）- 数据清理、缓存管理、演示数据重置。
 * 敏感操作均需在请求体中二次提交当前管理员密码，缓存清理使用 SCAN 而非 KEYS。
 */
@RestController
@RequestMapping("/api/admin/cleanup")
public class CleanupController {

    private static final Logger log = LoggerFactory.getLogger(CleanupController.class);

    private static final long MAX_SQL_FILE_BYTES = 2 * 1024 * 1024;
    private static final int MAX_SQL_STATEMENTS = 500;
    private static final int SCAN_COUNT = 200;
    private static final int DELETE_BATCH_SIZE = 500;

    /** 演示数据 SQL 严格白名单：只允许字符集声明、演示表 INSERT、收容所图片 UPDATE */
    private static final Pattern ALLOWED_DEMO_SQL = Pattern.compile(
            "^(?:SET\\s+NAMES\\s+utf8mb4"
                    + "|INSERT\\s+(?:IGNORE\\s+)?INTO\\s+(?:pet_category|pet_info|pet_image)\\s*"
                    + "\\([A-Za-z0-9_,\\s]+\\)\\s*VALUES\\s*\\(.*"
                    + "|UPDATE\\s+shelter_info\\s+SET\\s+image\\s*=\\s*'[^']*'\\s+WHERE\\s+id\\s*=\\s*1)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** 即使在白名单语句内也禁止出现的高危关键字（防子查询/文件读写/延时注入） */
    private static final Pattern FORBIDDEN_SQL_KEYWORDS = Pattern.compile(
            "\\b(SELECT|OUTFILE|DUMPFILE|LOAD_FILE|INFORMATION_SCHEMA|SLEEP|BENCHMARK)\\b",
            Pattern.CASE_INSENSITIVE);

    private final FileCleanupTask fileCleanupTask;
    private final DataSource dataSource;
    private final RedisTemplate<String, Object> redisTemplate;
    private final AuthService authService;
    private final AuditService auditService;

    public CleanupController(FileCleanupTask fileCleanupTask, DataSource dataSource,
                             RedisTemplate<String, Object> redisTemplate, AuthService authService,
                             AuditService auditService) {
        this.fileCleanupTask = fileCleanupTask;
        this.dataSource = dataSource;
        this.redisTemplate = redisTemplate;
        this.authService = authService;
        this.auditService = auditService;
    }

    /**
     * 手动触发孤儿文件清理
     *
     * @param dryRun true = 只列出将要删除的文件，不真正删除（推荐先跑一次预演再执行）
     */
    @PostMapping("/orphans")
    public Result<Map<String, Object>> manualCleanup(
            Authentication authentication,
            @RequestParam(value = "dryRun", required = false, defaultValue = "false") boolean dryRun,
            @RequestBody(required = false) Map<String, String> body) {
        if (!verifyAdminPassword(authentication, body == null ? null : body.get("password"))) {
            return Result.error(403, "管理员密码错误或未提供");
        }
        FileCleanupTask.CleanupResult result = fileCleanupTask.cleanupNow(dryRun);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("dryRun", dryRun);
        data.put("deletedCount", result.deletedCount);
        data.put("freedBytes", result.freedBytes);
        data.put("freedDisplay", formatBytes(result.freedBytes));
        data.put("costMs", result.costMs);
        // 受影响文件清单：预演时用于人工确认，正式清理时作为审计记录
        data.put("files", result.files);
        String msg;
        if (result.skipped) {
            msg = "未执行删除：清理功能被禁用，或未查到任何被引用的图片（请检查数据库连接）";
        } else if (dryRun) {
            msg = "预演完成，共 " + result.deletedCount + " 个文件将被删除";
        } else {
            msg = "清理完成，已删除 " + result.deletedCount + " 个文件";
        }
        auditService.record("CLEANUP_ORPHANS", "FILE", null, null,
                Map.of("dryRun", dryRun, "deletedCount", result.deletedCount));
        return Result.success(msg, data);
    }

    /**
     * 查看文件存储统计
     */
    @GetMapping("/stats")
    public Result<Map<String, Object>> stats() {
        FileCleanupTask.CleanupStats stats = fileCleanupTask.getStats();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("totalFiles", stats.totalFiles);
        data.put("totalSize", formatBytes(stats.totalBytes));
        data.put("orphanCount", stats.orphanCount);
        data.put("petSize", formatBytes(stats.petBytes));
        data.put("petOrphanCount", stats.petOrphanCount);
        data.put("avatarSize", formatBytes(stats.avatarBytes));
        data.put("avatarOrphanCount", stats.avatarOrphanCount);
        return Result.success(data);
    }

    /** 将字节数格式化为人类可读的容量单位 */
    private String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return new DecimalFormat("#.##").format(bytes / 1024.0) + " KB";
        return new DecimalFormat("#.##").format(bytes / (1024.0 * 1024)) + " MB";
    }

    /**
     * 统一重置：清空业务数据 + 宠物数据，重新插入演示宠物
     */
    @PostMapping("/reset-all")
    public Result<String> resetAll(Authentication authentication,
                                   @RequestBody(required = false) Map<String, String> body) {
        if (!verifyAdminPassword(authentication, body == null ? null : body.get("password"))) {
            return Result.error(403, "管理员密码错误或未提供");
        }
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            conn.setAutoCommit(false);
            try {
                // 清空业务表
                String[] bizTables = {"pet_comment", "pet_favorite", "adopt_application",
                                      "adopt_record", "followup_record", "notification",
                                      "user_security_question", "pet_category", "adoption_story"};
                for (String t : bizTables) {
                    stmt.execute("DELETE FROM " + t);
                    stmt.execute("ALTER TABLE " + t + " AUTO_INCREMENT = 1");
                }
                // 清空宠物表
                stmt.execute("DELETE FROM pet_image");
                stmt.execute("DELETE FROM pet_info");
                stmt.execute("ALTER TABLE pet_info AUTO_INCREMENT = 1");
                stmt.execute("ALTER TABLE pet_image AUTO_INCREMENT = 1");
                // 清除除了 admin 和 user 以外的所有用户
                stmt.execute("DELETE FROM user_security_question WHERE user_id > 2");
                stmt.execute("DELETE FROM users WHERE id > 2");
                stmt.execute("ALTER TABLE users AUTO_INCREMENT = 3");
                stmt.execute("ALTER TABLE user_security_question AUTO_INCREMENT = 1");
                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (Exception e) {
            log.error("重置演示数据失败", e);
            return Result.error(500, "重置失败，请稍后重试");
        }
        clearCaches();
        auditService.record("CLEANUP_RESET_ALL", "SYSTEM", null, null, Map.of("action", "reset-all"));
        return Result.success("已清空所有数据");
    }

    /** 从 SQL 文件导入演示数据（严格白名单：分类 / 宠物 / 宠物图片 / 收容所图片 / 字符集） */
    @PostMapping("/reload-demo")
    public Result<String> reloadDemo(Authentication authentication,
                                     @RequestParam("file") MultipartFile file,
                                     @RequestParam(value = "password", required = false) String password) {
        if (!verifyAdminPassword(authentication, password)) {
            return Result.error(403, "管理员密码错误或未提供");
        }
        if (file.isEmpty()) return Result.error(400, "请选择 SQL 文件");
        if (file.getSize() > MAX_SQL_FILE_BYTES) {
            return Result.error(400, "SQL 文件过大（上限 2MB）");
        }
        List<String> statements;
        try {
            String sql = new String(file.getBytes(), StandardCharsets.UTF_8);
            statements = splitSqlStatements(sql);
        } catch (Exception e) {
            return Result.error(400, "SQL 文件解析失败：" + e.getMessage());
        }
        if (statements.size() > MAX_SQL_STATEMENTS) {
            return Result.error(400, "SQL 语句数量超过上限（" + MAX_SQL_STATEMENTS + " 条）");
        }
        for (String stmt : statements) {
            if (!ALLOWED_DEMO_SQL.matcher(stmt).matches()
                    || FORBIDDEN_SQL_KEYWORDS.matcher(stmt).find()) {
                return Result.error(400, "SQL 文件包含不允许的语句，仅允许导入演示分类/宠物/图片/收容所图片数据");
            }
        }
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            conn.setAutoCommit(false);
            try {
                for (String s : statements) {
                    stmt.execute(s);
                }
                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
            clearCaches();
            auditService.record("CLEANUP_RELOAD_DEMO", "SYSTEM", null, null,
                    Map.of("statements", statements.size()));
            return Result.success("已导入 " + statements.size() + " 条 SQL 语句");
        } catch (Exception e) {
            log.error("导入演示数据失败", e);
            return Result.error(500, "导入失败，请稍后重试");
        }
    }

    /**
     * 重置业务数据：清空评论/收藏/申请/通知/回访/密保，保留宠物数据
     */
    @PostMapping("/reset-business")
    public Result<Map<String, Object>> resetBusiness(Authentication authentication,
                                                     @RequestBody(required = false) Map<String, String> body) {
        if (!verifyAdminPassword(authentication, body == null ? null : body.get("password"))) {
            return Result.error(403, "管理员密码错误或未提供");
        }
        long start = System.currentTimeMillis();
        int total = 0;
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            conn.setAutoCommit(false);
            try {
                String[] tables = {"pet_comment", "pet_favorite", "adopt_application",
                                   "adopt_record", "followup_record", "notification",
                                   "user_security_question"};
                for (String t : tables) {
                    stmt.execute("DELETE FROM " + t);
                    total += stmt.getUpdateCount();
                }
                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (Exception e) {
            log.error("重置演示数据失败", e);
            return Result.error(500, "重置失败，请稍后重试");
        }
        clearCaches();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("deleted", total);
        data.put("costMs", System.currentTimeMillis() - start);
        auditService.record("CLEANUP_RESET_BUSINESS", "SYSTEM", null, null,
                Map.of("deleted", total));
        return Result.success("业务数据已清空", data);
    }

    /**
     * 重置演示数据（清空业务数据，重新插入初始宠物/图片）
     */
    @PostMapping("/reset-demo")
    public Result<Map<String, Object>> resetDemo(Authentication authentication,
                                                 @RequestBody(required = false) Map<String, String> body) {
        if (!verifyAdminPassword(authentication, body == null ? null : body.get("password"))) {
            return Result.error(403, "管理员密码错误或未提供");
        }
        long start = System.currentTimeMillis();
        int totalStatements = 0;
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            conn.setAutoCommit(false);
            try {
                String[] tables = {"pet_comment", "pet_favorite", "adopt_application",
                                   "adopt_record", "followup_record", "notification",
                                   "user_security_question", "adoption_story",
                                   "pet_image", "pet_info", "pet_category"};
                for (String t : tables) {
                    stmt.execute("DELETE FROM " + t);
                }
                try (InputStream is = getClass().getResourceAsStream("/db/migration/V2__seed_demo_data.sql")) {
                    if (is == null) {
                        conn.rollback();
                        return Result.error(500, "重置脚本未找到");
                    }
                    String sql = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                    for (String s : splitSqlStatements(sql)) {
                        stmt.execute(s);
                        totalStatements++;
                    }
                }
                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (Exception e) {
            log.error("重置演示数据失败", e);
            return Result.error(500, "重置失败，请稍后重试");
        }
        long cost = System.currentTimeMillis() - start;
        clearCaches();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("executed", totalStatements);
        data.put("costMs", cost);
        auditService.record("CLEANUP_RESET_DEMO", "SYSTEM", null, null,
                Map.of("executed", totalStatements));
        return Result.success("演示数据重置完成", data);
    }

    /** 校验当前管理员二次密码 */
    private boolean verifyAdminPassword(Authentication authentication, String password) {
        if (authentication == null || authentication.getPrincipal() == null) return false;
        if (password == null || password.isBlank()) return false;
        Object principal = authentication.getPrincipal();
        if (!(principal instanceof Long userId)) return false;
        return authService.verifyPassword(userId, password);
    }

    /** 清除所有 Redis 缓存：使用 SCAN 迭代 + 分批 DEL，避免 KEYS 阻塞 Redis */
    private void clearCaches() {
        Set<String> keys = scanKeys("*");
        if (keys == null || keys.isEmpty()) return;
        List<String> list = new ArrayList<>(keys);
        for (int i = 0; i < list.size(); i += DELETE_BATCH_SIZE) {
            List<String> batch = list.subList(i, Math.min(i + DELETE_BATCH_SIZE, list.size()));
            redisTemplate.delete(batch);
        }
    }

    /** 使用 SCAN 游标收集匹配的 key（不阻塞 Redis） */
    private Set<String> scanKeys(String pattern) {
        Set<String> keys = redisTemplate.execute((RedisCallback<Set<String>>) connection -> {
            Set<String> found = new LinkedHashSet<>();
            ScanOptions options = ScanOptions.scanOptions().match(pattern).count(SCAN_COUNT).build();
            try (Cursor<byte[]> cursor = connection.keyCommands().scan(options)) {
                while (cursor.hasNext()) {
                    found.add(new String(cursor.next(), StandardCharsets.UTF_8));
                }
            }
            return found;
        });
        return keys == null ? Set.of() : keys;
    }

    /**
     * 拆分 SQL 语句：忽略行注释和块注释，正确处理单引号/双引号/反引号内的分号与转义。
     */
    static List<String> splitSqlStatements(String sql) {
        List<String> result = new ArrayList<>();
        if (sql == null || sql.isBlank()) return result;
        StringBuilder current = new StringBuilder();
        boolean inSingle = false, inDouble = false, inBacktick = false;
        int n = sql.length();
        for (int i = 0; i < n; i++) {
            char ch = sql.charAt(i);
            if (!inSingle && !inDouble && !inBacktick) {
                if (ch == '-' && i + 1 < n && sql.charAt(i + 1) == '-') {
                    while (i < n && sql.charAt(i) != '\n') i++;
                    if (i < n) current.append('\n');
                    continue;
                }
                if (ch == '#') {
                    while (i < n && sql.charAt(i) != '\n') i++;
                    if (i < n) current.append('\n');
                    continue;
                }
                if (ch == '/' && i + 1 < n && sql.charAt(i + 1) == '*') {
                    int end = sql.indexOf("*/", i + 2);
                    if (end < 0) throw new IllegalArgumentException("SQL 注释未闭合");
                    i = end + 1;
                    continue;
                }
                if (ch == ';') {
                    String stmt = current.toString().trim();
                    if (!stmt.isEmpty()) result.add(stmt);
                    current.setLength(0);
                    continue;
                }
            }
            if (ch == '\'' && !inDouble && !inBacktick) {
                if (inSingle && i + 1 < n && sql.charAt(i + 1) == '\'') {
                    current.append("''");
                    i++;
                    continue;
                }
                boolean escaped = i > 0 && sql.charAt(i - 1) == '\\';
                if (!escaped) inSingle = !inSingle;
            } else if (ch == '"' && !inSingle && !inBacktick) {
                if (inDouble && i + 1 < n && sql.charAt(i + 1) == '"') {
                    current.append("\"\"");
                    i++;
                    continue;
                }
                boolean escaped = i > 0 && sql.charAt(i - 1) == '\\';
                if (!escaped) inDouble = !inDouble;
            } else if (ch == '`' && !inSingle && !inDouble) {
                inBacktick = !inBacktick;
            }
            current.append(ch);
        }
        if (inSingle || inDouble || inBacktick) {
            throw new IllegalArgumentException("SQL 引号未闭合");
        }
        String tail = current.toString().trim();
        if (!tail.isEmpty()) result.add(tail);
        return result;
    }
}
