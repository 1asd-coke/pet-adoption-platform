package com.clawpet.service;

import com.clawpet.entity.AdoptApplication;
import com.clawpet.entity.AdoptionAgreement;
import com.clawpet.entity.AgreementTemplate;

import java.util.List;
import java.util.Map;

public interface AgreementService {
    AgreementTemplate getActiveTemplate();
    Map<String, Object> getAgreementInfo(Long applicationId, Long userId, boolean isAdmin);
    AdoptionAgreement sign(Long applicationId, Long userId, String signedName, String ip, String userAgent);
    void enrichApplications(List<AdoptApplication> applications);
    List<AgreementTemplate> listTemplates();
    AgreementTemplate createTemplate(String version, String title, String content);
}
