package com.clawpet.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.clawpet.common.BusinessException;
import com.clawpet.entity.AdoptApplication;
import com.clawpet.entity.AdoptRecord;
import com.clawpet.entity.AuditLog;
import com.clawpet.entity.FollowupRecord;
import com.clawpet.entity.PetInfo;
import com.clawpet.entity.User;
import com.clawpet.mapper.AdoptApplicationMapper;
import com.clawpet.mapper.AdoptRecordMapper;
import com.clawpet.mapper.AuditLogMapper;
import com.clawpet.mapper.FollowupRecordMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.mapper.UserMapper;
import com.clawpet.service.ExportService;
import com.clawpet.util.MaskUtil;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class ExportServiceImpl implements ExportService {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final PetInfoMapper petInfoMapper;
    private final AdoptApplicationMapper applicationMapper;
    private final AdoptRecordMapper recordMapper;
    private final FollowupRecordMapper followupRecordMapper;
    private final UserMapper userMapper;
    private final AuditLogMapper auditLogMapper;

    public ExportServiceImpl(PetInfoMapper petInfoMapper,
                             AdoptApplicationMapper applicationMapper,
                             AdoptRecordMapper recordMapper,
                             FollowupRecordMapper followupRecordMapper,
                             UserMapper userMapper,
                             AuditLogMapper auditLogMapper) {
        this.petInfoMapper = petInfoMapper;
        this.applicationMapper = applicationMapper;
        this.recordMapper = recordMapper;
        this.followupRecordMapper = followupRecordMapper;
        this.userMapper = userMapper;
        this.auditLogMapper = auditLogMapper;
    }

    @Override
    public byte[] exportCsv(String type) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        String key = type == null ? "" : type.toLowerCase();
        switch (key) {
            case "pets" -> exportPets(sb);
            case "applications" -> exportApplications(sb);
            case "records" -> exportRecords(sb);
            case "followups" -> exportFollowups(sb);
            case "users" -> exportUsers(sb);
            case "audit-logs" -> exportAuditLogs(sb);
            default -> throw BusinessException.badRequest("不支持的导出类型");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private void exportPets(StringBuilder sb) {
        row(sb, "ID", "名称", "分类ID", "品种", "年龄", "性别", "体重", "健康状态", "疫苗状态", "领养状态", "浏览量", "创建时间");
        List<PetInfo> list = petInfoMapper.selectList(new LambdaQueryWrapper<PetInfo>()
                .orderByAsc(PetInfo::getId));
        for (PetInfo p : list) {
            row(sb, p.getId(), p.getName(), p.getCategoryId(), p.getBreed(), p.getAge(), p.getGender(),
                    p.getWeight(), p.getHealthStatus(), p.getVaccineStatus(), p.getStatus(),
                    p.getViewCount(), fmt(p.getCreatedAt()));
        }
    }

    private void exportApplications(StringBuilder sb) {
        row(sb, "ID", "宠物", "申请人", "状态", "拒绝原因", "联系电话（脱敏）", "审核人ID", "审核时间", "创建时间");
        List<AdoptApplication> list = applicationMapper.selectList(new LambdaQueryWrapper<AdoptApplication>()
                .orderByDesc(AdoptApplication::getCreatedAt));
        for (AdoptApplication a : list) {
            row(sb, a.getId(), petName(a.getPetId()), userName(a.getUserId()), a.getStatus(),
                    a.getRejectReason(), MaskUtil.maskPhone(a.getContactPhone()), a.getReviewUserId(),
                    fmt(a.getReviewTime()), fmt(a.getCreatedAt()));
        }
    }

    private void exportRecords(StringBuilder sb) {
        row(sb, "ID", "申请ID", "宠物", "领养人", "领养时间", "回访状态", "创建时间");
        List<AdoptRecord> list = recordMapper.selectList(new LambdaQueryWrapper<AdoptRecord>()
                .orderByDesc(AdoptRecord::getCreatedAt));
        for (AdoptRecord r : list) {
            row(sb, r.getId(), r.getApplicationId(), petName(r.getPetId()), userName(r.getUserId()),
                    fmt(r.getAdoptTime()), r.getFollowupStatus(), fmt(r.getCreatedAt()));
        }
    }

    private void exportFollowups(StringBuilder sb) {
        row(sb, "ID", "领养记录ID", "回访内容", "图片", "回访时间", "创建时间");
        List<FollowupRecord> list = followupRecordMapper.selectList(new LambdaQueryWrapper<FollowupRecord>()
                .orderByDesc(FollowupRecord::getCreatedAt));
        for (FollowupRecord f : list) {
            row(sb, f.getId(), f.getRecordId(), f.getContent(), f.getImages(),
                    fmt(f.getFollowupTime()), fmt(f.getCreatedAt()));
        }
    }

    private void exportUsers(StringBuilder sb) {
        row(sb, "ID", "用户名", "昵称", "手机号（脱敏）", "真实姓名（脱敏）", "身份证号（脱敏）", "实名状态", "角色", "创建时间");
        List<User> list = userMapper.selectList(new LambdaQueryWrapper<User>().orderByAsc(User::getId));
        for (User u : list) {
            row(sb, u.getId(), u.getUsername(), u.getNickname(), MaskUtil.maskPhone(u.getPhone()),
                    MaskUtil.maskName(u.getRealName()), MaskUtil.maskIdCard(u.getIdCard()),
                    u.getAuthStatus(), u.getRole(), fmt(u.getCreatedAt()));
        }
    }

    private void exportAuditLogs(StringBuilder sb) {
        row(sb, "ID", "操作人ID", "角色", "动作", "资源类型", "资源ID", "IP", "请求ID", "时间");
        List<AuditLog> list = auditLogMapper.selectList(new LambdaQueryWrapper<AuditLog>()
                .orderByDesc(AuditLog::getCreatedAt)
                .last("LIMIT 5000"));
        for (AuditLog log : list) {
            row(sb, log.getId(), log.getActorId(), log.getActorRole(), log.getAction(),
                    log.getResourceType(), log.getResourceId(), log.getIp(), log.getRequestId(),
                    fmt(log.getCreatedAt()));
        }
    }

    private String petName(Long petId) {
        if (petId == null) return "";
        PetInfo pet = petInfoMapper.selectById(petId);
        return pet == null ? String.valueOf(petId) : pet.getName();
    }

    private String userName(Long userId) {
        if (userId == null) return "";
        User user = userMapper.selectById(userId);
        if (user == null) return String.valueOf(userId);
        return user.getNickname() == null || user.getNickname().isBlank() ? user.getUsername() : user.getNickname();
    }

    private static String fmt(java.time.LocalDateTime time) {
        return time == null ? "" : time.format(DT);
    }

    private static void row(StringBuilder sb, Object... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(escape(cells[i]));
        }
        sb.append("\r\n");
    }

    private static String escape(Object value) {
        if (value == null) return "";
        String s = String.valueOf(value);
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
