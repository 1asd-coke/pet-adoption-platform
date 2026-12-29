package com.clawpet.controller;

import com.clawpet.common.BusinessException;
import com.clawpet.common.Result;
import com.clawpet.entity.AdoptApplication;
import com.clawpet.entity.AdoptRecord;
import com.clawpet.entity.PetImage;
import com.clawpet.entity.PetInfo;
import com.clawpet.mapper.AdoptRecordMapper;
import com.clawpet.mapper.PetImageMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.service.AdoptService;
import com.clawpet.service.AgreementService;
import com.clawpet.service.AuditService;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 领养控制器 - 领养申请提交、审核、取消、记录查询
 */
@RestController
@RequestMapping("/api/adopt")
public class AdoptController {

    private final AdoptService adoptService;
    private final AdoptRecordMapper adoptRecordMapper;
    private final PetInfoMapper petInfoMapper;
    private final PetImageMapper petImageMapper;
    private final AgreementService agreementService;
    private final AuditService auditService;

    public AdoptController(AdoptService adoptService, AdoptRecordMapper adoptRecordMapper,
                           PetInfoMapper petInfoMapper, PetImageMapper petImageMapper,
                           AgreementService agreementService, AuditService auditService) {
        this.adoptService = adoptService;
        this.adoptRecordMapper = adoptRecordMapper;
        this.petInfoMapper = petInfoMapper;
        this.petImageMapper = petImageMapper;
        this.agreementService = agreementService;
        this.auditService = auditService;
    }

    /** 获取当前用户已领养的宠物列表 */
    @GetMapping("/my-pets")
    public Result<List<Map<String, Object>>> myPets(Authentication authentication) {
        Long userId = (Long) authentication.getPrincipal();
        List<AdoptRecord> records = adoptRecordMapper.selectList(
                new LambdaQueryWrapper<AdoptRecord>().eq(AdoptRecord::getUserId, userId));
        List<Map<String, Object>> list = new ArrayList<>();
        for (AdoptRecord r : records) {
            PetInfo pet = petInfoMapper.selectById(r.getPetId());
            if (pet == null) continue;
            // 单独查 pet_image 表，因为 imageUrls 是 @TableField(exist = false)
            List<PetImage> imgs = petImageMapper.selectList(
                    new LambdaQueryWrapper<PetImage>()
                            .eq(PetImage::getPetId, pet.getId())
                            .orderByDesc(PetImage::getIsCover)
                            .orderByAsc(PetImage::getSort)
            );
            String cover = imgs.isEmpty() ? "" : imgs.get(0).getUrl();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("recordId", r.getId());
            item.put("petId", pet.getId());
            item.put("petName", pet.getName());
            item.put("breed", pet.getBreed());
            item.put("petCover", cover);
            item.put("adoptedAt", r.getCreatedAt());
            list.add(item);
        }
        return Result.success(list);
    }

    /** 提交领养申请 */
    @PostMapping("/apply")
    public Result<Void> apply(Authentication authentication, @RequestBody AdoptApplication app) {
        Long userId = (Long) authentication.getPrincipal();
        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        if (isAdmin) return Result.badRequest("管理员不能提交领养申请");
        app.setUserId(userId);
        adoptService.apply(app);
        auditService.record("APPLY_ADOPT", "ADOPT_APPLICATION", app.getId(), null,
                Map.of("petId", app.getPetId(), "userId", userId));
        return Result.success("申请成功", null);
    }

    /**
     * 分页查询领养申请列表
     * 管理员看到全部，普通用户只看到自己的
     */
    @GetMapping("/list")
    public Result<Page<AdoptApplication>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String status,
            Authentication authentication) {
        String role = authentication.getAuthorities().stream()
                .findFirst().map(a -> a.getAuthority()).orElse("");
        Page<AdoptApplication> result;
        if ("ROLE_ADMIN".equals(role)) {
            result = adoptService.listAll(page, size, status);
        } else {
            Long userId = (Long) authentication.getPrincipal();
            result = adoptService.listByUser(page, size, userId);
        }
        if (result != null) {
            agreementService.enrichApplications(result.getRecords());
        }
        return Result.success(result);
    }

    /** 根据 ID 获取申请详情（仅本人或管理员） */
    @GetMapping("/{id}")
    public Result<AdoptApplication> getById(Authentication authentication, @PathVariable Long id) {
        AdoptApplication app = adoptService.getById(id);
        Long userId = (Long) authentication.getPrincipal();
        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (!isAdmin && !userId.equals(app.getUserId())) {
            throw new AccessDeniedException("无权查看他人申请");
        }
        agreementService.enrichApplications(List.of(app));
        return Result.success(app);
    }

    /** 管理员审核领养申请 */
    @PutMapping("/review")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> review(Authentication authentication, @RequestBody Map<String, Object> body) {
        if (body.get("id") == null) throw BusinessException.badRequest("申请ID不能为空");
        Long id;
        try {
            id = Long.valueOf(body.get("id").toString());
        } catch (NumberFormatException e) {
            throw BusinessException.badRequest("申请ID格式不正确");
        }
        String status = body.get("status") == null ? null : body.get("status").toString();
        String rejectReason = body.get("rejectReason") == null ? null : body.get("rejectReason").toString();
        Long reviewUserId = (Long) authentication.getPrincipal();
        adoptService.review(id, status, rejectReason, reviewUserId);
        auditService.record("REVIEW_ADOPT", "ADOPT_APPLICATION", id, null,
                Map.of("status", status == null ? "" : status,
                        "rejectReason", rejectReason == null ? "" : rejectReason));
        return Result.success();
    }

    /** 用户取消自己的待审核申请 */
    @PutMapping("/cancel/{id}")
    public Result<Void> cancel(@PathVariable Long id, Authentication authentication) {
        Long userId = (Long) authentication.getPrincipal();
        adoptService.cancel(id, userId);
        auditService.record("CANCEL_ADOPT", "ADOPT_APPLICATION", id, null, Map.of("userId", userId));
        return Result.success();
    }

    /** 管理员删除申请记录 */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> delete(@PathVariable Long id) {
        adoptService.delete(id);
        auditService.record("DELETE_ADOPT", "ADOPT_APPLICATION", id, null, null);
        return Result.success("删除成功", null);
    }
}
