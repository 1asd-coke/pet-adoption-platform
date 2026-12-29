package com.clawpet.controller;

import com.clawpet.common.Result;
import com.clawpet.service.AuditService;
import com.clawpet.service.AuthService;
import com.clawpet.task.FileCleanupTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisKeyCommands;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.Authentication;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CleanupControllerTest {

    @Mock
    private FileCleanupTask fileCleanupTask;
    @Mock
    private DataSource dataSource;
    @Mock
    private RedisTemplate<String, Object> redisTemplate;
    @Mock
    private AuthService authService;
    @Mock
    private AuditService auditService;

    private CleanupController controller;
    private Connection connection;
    private Statement statement;

    @BeforeEach
    void setUp() throws Exception {
        controller = new CleanupController(fileCleanupTask, dataSource, redisTemplate, authService, auditService);
        connection = mock(Connection.class);
        statement = mock(Statement.class);
        lenient().when(dataSource.getConnection()).thenReturn(connection);
        lenient().when(connection.createStatement()).thenReturn(statement);
        lenient().when(statement.execute(anyString())).thenReturn(false);
        lenient().when(statement.getUpdateCount()).thenReturn(0);
    }

    private static Authentication adminAuth() {
        Authentication auth = mock(Authentication.class);
        lenient().when(auth.getPrincipal()).thenReturn(2L);
        return auth;
    }

    @Test
    void 敏感操作缺少或错误密码返回403且不执行() {
        Authentication auth = adminAuth();
        when(authService.verifyPassword(anyLong(), anyString())).thenReturn(false);

        assertThat(controller.resetAll(auth, null).getCode()).isEqualTo(403);
        assertThat(controller.resetBusiness(auth, Map.of("password", "wrong")).getCode()).isEqualTo(403);
        assertThat(controller.resetDemo(auth, Map.of()).getCode()).isEqualTo(403);
        assertThat(controller.manualCleanup(auth, true, Map.of("password", "wrong")).getCode()).isEqualTo(403);
        MockMultipartFile file = new MockMultipartFile("file", "demo.sql", "application/sql",
                "SET NAMES utf8mb4;".getBytes(StandardCharsets.UTF_8));
        assertThat(controller.reloadDemo(auth, file, "wrong").getCode()).isEqualTo(403);
        verifyNoInteractions(dataSource, fileCleanupTask);
    }

    @Test
    void reloadDemo按严格白名单执行合法演示SQL() throws Exception {
        Authentication auth = adminAuth();
        when(authService.verifyPassword(2L, "admin123")).thenReturn(true);
        when(redisTemplate.execute(any(RedisCallback.class))).thenReturn(Set.of());
        String sql = "-- 注释\nSET NAMES utf8mb4;\n"
                + "INSERT IGNORE INTO pet_category (id, name) VALUES (1, '猫咪');\n"
                + "INSERT INTO pet_info (id, name, description) VALUES (1, '奶糖', '含;分号');\n"
                + "UPDATE shelter_info SET image = '/profile/pet/shelter.jpg' WHERE id = 1;";
        MockMultipartFile file = new MockMultipartFile("file", "demo.sql", "application/sql",
                sql.getBytes(StandardCharsets.UTF_8));

        Result<String> result = controller.reloadDemo(auth, file, "admin123");

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).contains("4 条");
        verify(statement, times(4)).execute(anyString());
        verify(connection).commit();
    }

    @Test
    void reloadDemo拒绝非白名单语句子查询与超大文件() {
        Authentication auth = adminAuth();
        when(authService.verifyPassword(anyLong(), anyString())).thenReturn(true);

        MockMultipartFile drop = new MockMultipartFile("file", "evil.sql", "application/sql",
                "DROP TABLE users;".getBytes(StandardCharsets.UTF_8));
        assertThat(controller.reloadDemo(auth, drop, "admin123").getCode()).isEqualTo(400);

        MockMultipartFile subquery = new MockMultipartFile("file", "evil.sql", "application/sql",
                "INSERT INTO pet_info (id, name) VALUES (1, (SELECT password FROM users LIMIT 1));"
                        .getBytes(StandardCharsets.UTF_8));
        assertThat(controller.reloadDemo(auth, subquery, "admin123").getCode()).isEqualTo(400);

        MockMultipartFile delete = new MockMultipartFile("file", "evil.sql", "application/sql",
                "DELETE FROM users;".getBytes(StandardCharsets.UTF_8));
        assertThat(controller.reloadDemo(auth, delete, "admin123").getCode()).isEqualTo(400);

        byte[] huge = new byte[2 * 1024 * 1024 + 1];
        MockMultipartFile big = new MockMultipartFile("file", "big.sql", "application/sql", huge);
        assertThat(controller.reloadDemo(auth, big, "admin123").getCode()).isEqualTo(400);

        verifyNoInteractions(dataSource);
    }

    @Test
    void clearCaches使用SCAN游标分批删除而非KEYS() throws Exception {
        Authentication auth = adminAuth();
        when(authService.verifyPassword(2L, "admin123")).thenReturn(true);
        when(redisTemplate.execute(any(RedisCallback.class))).thenAnswer(invocation -> {
            RedisCallback<Set<String>> callback = invocation.getArgument(0);
            RedisConnection conn = mock(RedisConnection.class);
            RedisKeyCommands keyCommands = mock(RedisKeyCommands.class);
            Cursor<byte[]> cursor = mock(Cursor.class);
            when(conn.keyCommands()).thenReturn(keyCommands);
            when(keyCommands.scan(any(ScanOptions.class))).thenReturn(cursor);
            when(cursor.hasNext()).thenReturn(true, true, false);
            when(cursor.next()).thenReturn("k1".getBytes(StandardCharsets.UTF_8),
                    "k2".getBytes(StandardCharsets.UTF_8));
            return callback.doInRedis(conn);
        });

        Result<Map<String, Object>> result = controller.resetBusiness(auth, Map.of("password", "admin123"));

        assertThat(result.getCode()).isEqualTo(200);
        verify(redisTemplate, never()).keys(anyString());
        verify(redisTemplate).delete(argThat((Collection<String> c) ->
                c.size() == 2 && c.contains("k1") && c.contains("k2")));
        verify(connection).commit();
    }

    @Test
    void resetDemo使用种子脚本并清空业务与宠物数据() throws Exception {
        Authentication auth = adminAuth();
        when(authService.verifyPassword(2L, "admin123")).thenReturn(true);
        when(redisTemplate.execute(any(RedisCallback.class))).thenReturn(Set.of());

        Result<Map<String, Object>> result = controller.resetDemo(auth, Map.of("password", "admin123"));

        assertThat(result.getCode()).isEqualTo(200);
        assertThat((Integer) result.getData().get("executed")).isGreaterThan(0);
        verify(statement).execute("DELETE FROM pet_info");
        verify(statement).execute("DELETE FROM pet_category");
        verify(connection).commit();
    }

    @Test
    void manualCleanup校验密码后委托清理任务() {
        Authentication auth = adminAuth();
        when(authService.verifyPassword(2L, "admin123")).thenReturn(true);
        when(fileCleanupTask.cleanupNow(true))
                .thenReturn(new FileCleanupTask.CleanupResult(2, 1024, 10, List.of("a.jpg"), false));

        Result<Map<String, Object>> result = controller.manualCleanup(auth, true, Map.of("password", "admin123"));

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData().get("deletedCount")).isEqualTo(2);
        verify(fileCleanupTask).cleanupNow(true);
    }

    @Test
    void splitSqlStatements正确处理注释引号与转义() {
        List<String> statements = CleanupController.splitSqlStatements(
                "-- a;b\nINSERT INTO t (c) VALUES ('x;y', 'it''s'); /* block; comment */ UPDATE t SET c = 'a\\'b';");
        assertThat(statements).hasSize(2);
        assertThat(statements.get(0)).contains("'x;y'");
        assertThat(statements.get(1)).contains("UPDATE t");
    }
}
