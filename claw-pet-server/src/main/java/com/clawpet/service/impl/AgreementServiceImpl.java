package com.clawpet.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.clawpet.common.BusinessException;
import com.clawpet.entity.AdoptApplication;
import com.clawpet.entity.AdoptRecord;
import com.clawpet.entity.AdoptionAgreement;
import com.clawpet.entity.AgreementTemplate;
import com.clawpet.entity.FollowupPlan;
import com.clawpet.entity.PetInfo;
import com.clawpet.mapper.AdoptApplicationMapper;
import com.clawpet.mapper.AdoptRecordMapper;
import com.clawpet.mapper.AdoptionAgreementMapper;
import com.clawpet.mapper.AgreementTemplateMapper;
import com.clawpet.mapper.FollowupPlanMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.service.AdoptEventService;
import com.clawpet.service.AgreementPdfGenerator;
import com.clawpet.service.AgreementService;
import com.clawpet.service.AuditService;
import com.clawpet.service.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class AgreementServiceImpl implements AgreementService {

    private static final int[] FOLLOWUP_DAYS = {7, 30, 90};

    private final AgreementTemplateMapper templateMapper;
    private final AdoptionAgreementMapper agreementMapper;
    private final AdoptApplicationMapper applicationMapper;
    private final AdoptRecordMapper adoptRecordMapper;
    private final PetInfoMapper petInfoMapper;
    private final FollowupPlanMapper followupPlanMapper;
    private final AdoptEventService eventService;
    private final NotificationService notificationService;
    private final AgreementPdfGenerator pdfGenerator;
    private final AuditService auditService;

    public AgreementServiceImpl(AgreementTemplateMapper templateMapper,
                                AdoptionAgreementMapper agreementMapper,
                                AdoptApplicationMapper applicationMapper,
                                AdoptRecordMapper adoptRecordMapper,
                                PetInfoMapper petInfoMapper,
                                FollowupPlanMapper followupPlanMapper,
                                AdoptEventService eventService,
                                NotificationService notificationService,
                                AgreementPdfGenerator pdfGenerator,
                                AuditService auditService) {
        this.templateMapper = templateMapper;
        this.agreementMapper = agreementMapper;
        this.applicationMapper = applicationMapper;
        this.adoptRecordMapper = adoptRecordMapper;
        this.petInfoMapper = petInfoMapper;
        this.followupPlanMapper = followupPlanMapper;
        this.eventService = eventService;
        this.notificationService = notificationService;
        this.pdfGenerator = pdfGenerator;
        this.auditService = auditService;
    }

    @Override
    public AgreementTemplate getActiveTemplate() {
        List<AgreementTemplate> list = templateMapper.selectList(
                new LambdaQueryWrapper<AgreementTemplate>()
                        .eq(AgreementTemplate::getActive, 1)
                        .orderByDesc(AgreementTemplate::getEffectiveAt)
                        .orderByDesc(AgreementTemplate::getId)
                        .last("LIMIT 1"));
        if (list == null || list.isEmpty()) {
            throw BusinessException.notFound("协议模板未配置");
        }
        return list.get(0);
    }

    @Override
    public Map<String, Object> getAgreementInfo(Long applicationId, Long userId, boolean isAdmin) {
        AdoptApplication app = applicationMapper.selectById(applicationId);
        if (app == null) throw BusinessException.notFound("领养申请不存在");
        if (!isAdmin && !app.getUserId().equals(userId)) {
            throw BusinessException.forbidden("无权查看该申请的协议");
        }
        AgreementTemplate template = getActiveTemplate();
        List<AdoptionAgreement> existing = agreementMapper.selectList(
                new LambdaQueryWrapper<AdoptionAgreement>()
                        .eq(AdoptionAgreement::getApplicationId, applicationId)
                        .last("LIMIT 1"));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("applicationId", applicationId);
        result.put("applicationStatus", app.getStatus());
        result.put("template", template);
        result.put("agreement", existing.isEmpty() ? null : existing.get(0));
        result.put("signed", !existing.isEmpty());
        return result;
    }

    @Override
    @Transactional
    public AdoptionAgreement sign(Long applicationId, Long userId, String signedName, String ip, String userAgent) {
        if (!StringUtils.hasText(signedName)) {
            throw BusinessException.badRequest("请填写签署人姓名");
        }
        String name = signedName.trim();
        if (name.length() > 50) {
            throw BusinessException.badRequest("签署人姓名不能超过 50 字");
        }
        AdoptApplication app = applicationMapper.selectById(applicationId);
        if (app == null) throw BusinessException.notFound("领养申请不存在");
        if (!app.getUserId().equals(userId)) {
            throw BusinessException.forbidden("只能签署自己的领养协议");
        }
        if (!"approved".equals(app.getStatus())) {
            throw BusinessException.conflict("仅审核通过的申请可以签署领养协议");
        }
        List<AdoptionAgreement> existing = agreementMapper.selectList(
                new LambdaQueryWrapper<AdoptionAgreement>()
                        .eq(AdoptionAgreement::getApplicationId, applicationId)
                        .last("LIMIT 1"));
        if (!existing.isEmpty()) {
            throw BusinessException.conflict("该申请已签署领养协议");
        }
        AgreementTemplate template = getActiveTemplate();
        LocalDateTime now = LocalDateTime.now();
        String hash = sha256(template.getVersion() + "\n" + template.getTitle() + "\n"
                + template.getContent() + "\n" + name + "\n" + now);

        AdoptRecord record = null;
        List<AdoptRecord> existingRecords = adoptRecordMapper.selectList(
                new LambdaQueryWrapper<AdoptRecord>()
                        .eq(AdoptRecord::getApplicationId, applicationId)
                        .last("LIMIT 1"));
        if (!existingRecords.isEmpty()) {
            record = existingRecords.get(0);
        } else {
            record = new AdoptRecord();
            record.setApplicationId(app.getId());
            record.setPetId(app.getPetId());
            record.setUserId(app.getUserId());
            record.setAdoptTime(now);
            record.setFollowupStatus("pending");
            adoptRecordMapper.insert(record);
        }

        PetInfo pet = petInfoMapper.selectById(app.getPetId());
        if (pet == null) throw BusinessException.notFound("宠物不存在");
        if ("adopting".equals(pet.getStatus())) {
            int updated = petInfoMapper.updateStatusIfCurrent(app.getPetId(), "adopting", "adopted");
            if (updated == 0) {
                PetInfo latest = petInfoMapper.selectById(app.getPetId());
                if (latest == null || !"adopted".equals(latest.getStatus())) {
                    throw BusinessException.conflict("宠物当前状态异常，无法完成领养交接");
                }
            }
        } else if (!"adopted".equals(pet.getStatus())) {
            throw BusinessException.conflict("宠物当前状态不是领养中，无法完成领养交接");
        }

        AdoptionAgreement agreement = new AdoptionAgreement();
        agreement.setApplicationId(applicationId);
        agreement.setRecordId(record.getId());
        agreement.setTemplateVersion(template.getVersion());
        agreement.setContentHash(hash);
        agreement.setSignedName(name);
        agreement.setSignedAt(now);
        agreement.setIp(truncate(ip, 64));
        agreement.setUserAgent(truncate(userAgent, 500));
        agreement.setPdfUrl(pdfGenerator.generatePdf(agreement, template));
        agreementMapper.insert(agreement);

        LocalDate adoptDate = now.toLocalDate();
        for (int days : FOLLOWUP_DAYS) {
            FollowupPlan plan = new FollowupPlan();
            plan.setRecordId(record.getId());
            plan.setPetId(app.getPetId());
            plan.setUserId(app.getUserId());
            plan.setDueDate(adoptDate.plusDays(days));
            plan.setStatus("pending");
            plan.setChannel("in_app");
            plan.setReminderSent(0);
            followupPlanMapper.insert(plan);
        }

        eventService.record(app.getId(), app.getPetId(), app.getUserId(), "AGREEMENT_SIGNED",
                "approved", "adopted", userId, "签署领养协议并完成领养交接");

        String petName = pet.getName() == null ? "宠物" : pet.getName();
        notificationService.create(app.getUserId(), "ADOPT_RESULT", "领养协议已签署",
                "宠物: " + petName + " 的领养协议已存档，系统将按 7/30/90 天回访计划提醒您配合回访", app.getId());

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("applicationId", applicationId);
        after.put("recordId", record.getId());
        after.put("templateVersion", template.getVersion());
        after.put("signedName", name);
        after.put("contentHash", hash);
        auditService.record("SIGN_AGREEMENT", "ADOPTION_AGREEMENT", agreement.getId(), null, after);
        return agreement;
    }

    @Override
    public void enrichApplications(List<AdoptApplication> applications) {
        if (applications == null || applications.isEmpty()) return;
        List<Long> ids = applications.stream()
                .map(AdoptApplication::getId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toList());
        Map<Long, AdoptionAgreement> map = new LinkedHashMap<>();
        if (!ids.isEmpty()) {
            List<AdoptionAgreement> agreements = agreementMapper.selectList(
                    new LambdaQueryWrapper<AdoptionAgreement>()
                            .in(AdoptionAgreement::getApplicationId, ids));
            if (agreements != null) {
                for (AdoptionAgreement a : agreements) map.put(a.getApplicationId(), a);
            }
        }
        for (AdoptApplication app : applications) {
            AdoptionAgreement agreement = map.get(app.getId());
            app.setAgreementSigned(agreement != null);
            app.setAgreementPdfUrl(agreement == null ? null : agreement.getPdfUrl());
        }
    }

    @Override
    public List<AgreementTemplate> listTemplates() {
        return templateMapper.selectList(new LambdaQueryWrapper<AgreementTemplate>()
                .orderByDesc(AgreementTemplate::getEffectiveAt)
                .orderByDesc(AgreementTemplate::getId));
    }

    @Override
    @Transactional
    public AgreementTemplate createTemplate(String version, String title, String content) {
        if (!StringUtils.hasText(version) || !StringUtils.hasText(title) || !StringUtils.hasText(content)) {
            throw BusinessException.badRequest("模板版本、标题与正文不能为空");
        }
        if (version.trim().length() > 20) throw BusinessException.badRequest("模板版本号不能超过 20 字");
        Long exists = templateMapper.selectCount(new LambdaQueryWrapper<AgreementTemplate>()
                .eq(AgreementTemplate::getVersion, version.trim()));
        if (exists != null && exists > 0) throw BusinessException.conflict("该模板版本已存在");
        templateMapper.update(null, new LambdaUpdateWrapper<AgreementTemplate>()
                .eq(AgreementTemplate::getActive, 1)
                .set(AgreementTemplate::getActive, 0));
        AgreementTemplate template = new AgreementTemplate();
        template.setVersion(version.trim());
        template.setTitle(title.trim());
        template.setContent(content.trim());
        template.setEffectiveAt(LocalDateTime.now());
        template.setActive(1);
        templateMapper.insert(template);
        auditService.record("CREATE_AGREEMENT_TEMPLATE", "AGREEMENT_TEMPLATE", template.getId(), null,
                Map.of("version", template.getVersion(), "title", template.getTitle()));
        return template;
    }

    private static String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }
}
