package com.clawpet.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.clawpet.common.BusinessException;
import com.clawpet.entity.AdoptRecord;
import com.clawpet.entity.PetCategory;
import com.clawpet.entity.PetInfo;
import com.clawpet.entity.User;
import com.clawpet.mapper.AdoptRecordMapper;
import com.clawpet.mapper.PetCategoryMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.mapper.UserMapper;
import com.clawpet.service.AuditService;
import com.clawpet.service.ImportService;
import com.clawpet.service.PetService;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CSV 数据导入：宠物档案与历史领养记录（管理端初始化工具）。
 * 逐行校验并落库，单行失败不影响其他行；最多 500 行 / 2MB。
 */
@Service
public class ImportServiceImpl implements ImportService {

    private static final int MAX_ROWS = 500;
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final int MAX_ERRORS = 20;

    private static final Map<String, String> PET_HEADERS = new LinkedHashMap<>();
    private static final Map<String, String> RECORD_HEADERS = new LinkedHashMap<>();

    static {
        PET_HEADERS.put("name", "name");
        PET_HEADERS.put("名称", "name");
        PET_HEADERS.put("宠物名称", "name");
        PET_HEADERS.put("category", "category");
        PET_HEADERS.put("分类", "category");
        PET_HEADERS.put("breed", "breed");
        PET_HEADERS.put("品种", "breed");
        PET_HEADERS.put("age", "age");
        PET_HEADERS.put("年龄", "age");
        PET_HEADERS.put("gender", "gender");
        PET_HEADERS.put("性别", "gender");
        PET_HEADERS.put("weight", "weight");
        PET_HEADERS.put("体重", "weight");
        PET_HEADERS.put("healthstatus", "healthStatus");
        PET_HEADERS.put("健康状况", "healthStatus");
        PET_HEADERS.put("vaccinestatus", "vaccineStatus");
        PET_HEADERS.put("疫苗情况", "vaccineStatus");
        PET_HEADERS.put("description", "description");
        PET_HEADERS.put("描述", "description");
        PET_HEADERS.put("image", "image");
        PET_HEADERS.put("图片url", "image");

        RECORD_HEADERS.put("username", "username");
        RECORD_HEADERS.put("用户名", "username");
        RECORD_HEADERS.put("petname", "petName");
        RECORD_HEADERS.put("宠物名称", "petName");
        RECORD_HEADERS.put("adopttime", "adoptTime");
        RECORD_HEADERS.put("领养时间", "adoptTime");
        RECORD_HEADERS.put("followupstatus", "followupStatus");
        RECORD_HEADERS.put("回访状态", "followupStatus");
    }

    private final PetService petService;
    private final PetInfoMapper petInfoMapper;
    private final PetCategoryMapper categoryMapper;
    private final UserMapper userMapper;
    private final AdoptRecordMapper recordMapper;
    private final AuditService auditService;

    public ImportServiceImpl(PetService petService, PetInfoMapper petInfoMapper,
                             PetCategoryMapper categoryMapper, UserMapper userMapper,
                             AdoptRecordMapper recordMapper, AuditService auditService) {
        this.petService = petService;
        this.petInfoMapper = petInfoMapper;
        this.categoryMapper = categoryMapper;
        this.userMapper = userMapper;
        this.recordMapper = recordMapper;
        this.auditService = auditService;
    }

    @Override
    public Map<String, Object> importPets(InputStream in, Long operatorId) {
        List<List<String>> rows = readCsv(in);
        if (rows.isEmpty()) throw BusinessException.badRequest("CSV 文件为空");
        Map<String, Integer> header = headerIndex(rows.get(0), PET_HEADERS, "name");
        List<String> errors = new ArrayList<>();
        int success = 0;
        int total = 0;
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            if (isBlankRow(row)) continue;
            total++;
            try {
                String name = cell(row, header, "name");
                if (!StringUtils.hasText(name)) throw new IllegalArgumentException("名称不能为空");
                if (name.length() > 100) throw new IllegalArgumentException("名称不能超过 100 字符");
                Long categoryId = resolveCategory(cell(row, header, "category"));
                PetInfo pet = new PetInfo();
                pet.setName(name);
                pet.setCategoryId(categoryId);
                pet.setBreed(limit(cell(row, header, "breed"), 100, "品种"));
                pet.setAge(limit(cell(row, header, "age"), 20, "年龄"));
                pet.setGender(mapGender(cell(row, header, "gender")));
                pet.setWeight(limit(cell(row, header, "weight"), 20, "体重"));
                pet.setHealthStatus(mapHealth(cell(row, header, "healthStatus")));
                pet.setVaccineStatus(mapVaccine(cell(row, header, "vaccineStatus")));
                String desc = cell(row, header, "description");
                pet.setDescription(desc.length() > 2000 ? desc.substring(0, 2000) : desc);
                pet.setStatus("available");
                pet.setPublishUserId(operatorId);
                String image = cell(row, header, "image");
                if (StringUtils.hasText(image)) pet.setImageUrls(List.of(image));
                petService.create(pet);
                success++;
            } catch (RuntimeException e) {
                addError(errors, i + 1, e.getMessage());
            }
        }
        Map<String, Object> result = result(total, success, errors);
        auditService.record("IMPORT_PETS", "PET_INFO", null, null, result);
        return result;
    }

    @Override
    public Map<String, Object> importRecords(InputStream in, Long operatorId) {
        List<List<String>> rows = readCsv(in);
        if (rows.isEmpty()) throw BusinessException.badRequest("CSV 文件为空");
        Map<String, Integer> header = headerIndex(rows.get(0), RECORD_HEADERS, "username");
        List<String> errors = new ArrayList<>();
        int success = 0;
        int total = 0;
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            if (isBlankRow(row)) continue;
            total++;
            try {
                String username = cell(row, header, "username");
                String petName = cell(row, header, "petName");
                if (!StringUtils.hasText(username)) throw new IllegalArgumentException("用户名不能为空");
                if (!StringUtils.hasText(petName)) throw new IllegalArgumentException("宠物名称不能为空");
                User user = userMapper.selectOne(new LambdaQueryWrapper<User>()
                        .eq(User::getUsername, username).last("LIMIT 1"));
                if (user == null) throw new IllegalArgumentException("用户不存在: " + username);
                List<PetInfo> pets = petInfoMapper.selectList(new LambdaQueryWrapper<PetInfo>()
                        .eq(PetInfo::getName, petName)
                        .eq(PetInfo::getDeleted, 0)
                        .orderByDesc(PetInfo::getId)
                        .last("LIMIT 2"));
                if (pets.isEmpty()) throw new IllegalArgumentException("宠物不存在: " + petName);
                if (pets.size() > 1) throw new IllegalArgumentException("存在同名宠物，请先区分名称: " + petName);
                PetInfo pet = pets.get(0);
                AdoptRecord record = new AdoptRecord();
                record.setPetId(pet.getId());
                record.setUserId(user.getId());
                record.setAdoptTime(parseTime(cell(row, header, "adoptTime")));
                String followup = cell(row, header, "followupStatus");
                record.setFollowupStatus("done".equalsIgnoreCase(followup) ? "done" : "pending");
                recordMapper.insert(record);
                pet.setStatus("adopted");
                petInfoMapper.updateById(pet);
                success++;
            } catch (RuntimeException e) {
                addError(errors, i + 1, e.getMessage());
            }
        }
        Map<String, Object> result = result(total, success, errors);
        auditService.record("IMPORT_RECORDS", "ADOPT_RECORD", null, null, result);
        return result;
    }

    @Override
    public byte[] template(String type) {
        String content;
        if ("pets".equalsIgnoreCase(type)) {
            content = "name,category,breed,age,gender,weight,healthStatus,vaccineStatus,description,image\n"
                    + "示例宠物,猫咪,布偶猫,2岁,female,4.8kg,healthy,vaccinated,性格温顺（导入前请删除示例行）,\n";
        } else if ("records".equalsIgnoreCase(type)) {
            content = "username,petName,adoptTime,followupStatus\n"
                    + "user,示例宠物,2026-01-01 10:00:00,pending\n";
        } else {
            throw BusinessException.badRequest("不支持的导入模板类型");
        }
        byte[] body = content.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xEF);
        out.write(0xBB);
        out.write(0xBF);
        out.writeBytes(body);
        return out.toByteArray();
    }

    private Long resolveCategory(String raw) {
        if (!StringUtils.hasText(raw)) throw new IllegalArgumentException("分类不能为空");
        String value = raw.trim();
        PetCategory category = null;
        if (value.matches("\\d+")) {
            category = categoryMapper.selectById(Long.parseLong(value));
        }
        if (category == null) {
            category = categoryMapper.selectOne(new LambdaQueryWrapper<PetCategory>()
                    .eq(PetCategory::getName, value).last("LIMIT 1"));
        }
        if (category == null) throw new IllegalArgumentException("分类不存在: " + value);
        if ("disabled".equals(category.getStatus())) throw new IllegalArgumentException("分类已禁用: " + value);
        return category.getId();
    }

    private static String limit(String value, int max, String field) {
        if (value.length() > max) throw new IllegalArgumentException(field + "不能超过 " + max + " 字符");
        return value;
    }

    private static String mapGender(String raw) {
        String v = raw.trim().toLowerCase();
        return switch (v) {
            case "male", "公", "雄", "男" -> "male";
            case "female", "母", "雌", "女" -> "female";
            case "", "unknown", "未知" -> "unknown";
            default -> throw new IllegalArgumentException("性别取值无效: " + raw);
        };
    }

    private static String mapHealth(String raw) {
        String v = raw.trim().toLowerCase();
        return switch (v) {
            case "healthy", "健康" -> "healthy";
            case "sick", "生病", "患病" -> "sick";
            case "recovering", "恢复中", "康复中" -> "recovering";
            case "", "unknown", "未知" -> "healthy";
            default -> throw new IllegalArgumentException("健康状况取值无效: " + raw);
        };
    }

    private static String mapVaccine(String raw) {
        String v = raw.trim().toLowerCase();
        return switch (v) {
            case "vaccinated", "已接种" -> "vaccinated";
            case "unvaccinated", "未接种" -> "unvaccinated";
            case "vaccinating", "接种中" -> "vaccinating";
            case "", "unknown", "未知" -> "unvaccinated";
            default -> throw new IllegalArgumentException("疫苗情况取值无效: " + raw);
        };
    }

    private static LocalDateTime parseTime(String raw) {
        if (!StringUtils.hasText(raw)) return LocalDateTime.now();
        String v = raw.trim();
        List<DateTimeFormatter> formatters = List.of(
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
                DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"),
                DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        for (DateTimeFormatter f : formatters) {
            try {
                return LocalDateTime.parse(v, f);
            } catch (DateTimeParseException ignored) {
                // try next
            }
        }
        try {
            return LocalDate.parse(v, DateTimeFormatter.ofPattern("yyyy-MM-dd")).atStartOfDay();
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("领养时间格式无效（示例 2026-01-01 或 2026-01-01 10:00:00）");
        }
    }

    private static Map<String, Object> result(int total, int success, List<String> errors) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", total);
        data.put("success", success);
        data.put("failed", total - success);
        data.put("errors", errors);
        return data;
    }

    private static void addError(List<String> errors, int line, String message) {
        if (errors.size() < MAX_ERRORS) errors.add("第 " + line + " 行: " + message);
    }

    private static boolean isBlankRow(List<String> row) {
        for (String c : row) {
            if (StringUtils.hasText(c)) return false;
        }
        return true;
    }

    private static String cell(List<String> row, Map<String, Integer> header, String key) {
        Integer idx = header.get(key);
        if (idx == null || idx >= row.size()) return "";
        return row.get(idx).trim();
    }

    private static Map<String, Integer> headerIndex(List<String> headerRow, Map<String, String> aliases, String required) {
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < headerRow.size(); i++) {
            String raw = headerRow.get(i).replace("\uFEFF", "").trim();
            String key = aliases.get(raw.toLowerCase());
            if (key != null && !index.containsKey(key)) index.put(key, i);
        }
        if (!index.containsKey(required)) {
            throw BusinessException.badRequest("CSV 表头缺少必需列: " + required);
        }
        return index;
    }

    private static List<List<String>> readCsv(InputStream in) {
        try {
            byte[] bytes = in.readAllBytes();
            if (bytes.length > MAX_BYTES) throw BusinessException.badRequest("CSV 文件不能超过 2MB");
            String text = new String(bytes, StandardCharsets.UTF_8);
            if (text.startsWith("\uFEFF")) text = text.substring(1);
            List<List<String>> rows = parseCsv(text);
            if (rows.size() > MAX_ROWS + 1) {
                throw BusinessException.badRequest("单次最多导入 " + MAX_ROWS + " 行");
            }
            return rows;
        } catch (IOException e) {
            throw BusinessException.badRequest("读取 CSV 文件失败");
        }
    }

    private static List<List<String>> parseCsv(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> current = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                current.add(field.toString());
                field.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                current.add(field.toString());
                field.setLength(0);
                rows.add(current);
                current = new ArrayList<>();
            } else {
                field.append(c);
            }
        }
        if (field.length() > 0 || !current.isEmpty()) {
            current.add(field.toString());
            rows.add(current);
        }
        return rows;
    }
}
