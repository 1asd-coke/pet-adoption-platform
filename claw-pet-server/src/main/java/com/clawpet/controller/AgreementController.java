package com.clawpet.controller;

import com.clawpet.common.Result;
import com.clawpet.entity.AdoptionAgreement;
import com.clawpet.entity.AgreementTemplate;
import com.clawpet.service.AgreementService;
import com.clawpet.service.impl.AuditServiceImpl;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 领养协议：模板、协议详情、在线签署与 PDF 存档 */
@RestController
@RequestMapping("/api/agreement")
public class AgreementController {

    private final AgreementService agreementService;

    public AgreementController(AgreementService agreementService) {
        this.agreementService = agreementService;
    }

    @GetMapping("/template")
    public Result<AgreementTemplate> template() {
        return Result.success(agreementService.getActiveTemplate());
    }

    @GetMapping("/application/{applicationId}")
    public Result<Map<String, Object>> info(Authentication authentication, @PathVariable Long applicationId) {
        Long userId = (Long) authentication.getPrincipal();
        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return Result.success(agreementService.getAgreementInfo(applicationId, userId, isAdmin));
    }

    @PostMapping("/application/{applicationId}/sign")
    public Result<AdoptionAgreement> sign(Authentication authentication,
                                          @PathVariable Long applicationId,
                                          @RequestBody Map<String, String> body,
                                          HttpServletRequest request) {
        Long userId = (Long) authentication.getPrincipal();
        String signedName = body == null ? null : body.get("signedName");
        AdoptionAgreement agreement = agreementService.sign(applicationId, userId, signedName,
                AuditServiceImpl.clientIp(request), request.getHeader("User-Agent"));
        return Result.success("协议签署成功", agreement);
    }
}
