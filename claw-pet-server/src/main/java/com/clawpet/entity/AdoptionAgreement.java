package com.clawpet.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("adoption_agreement")
public class AdoptionAgreement {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long applicationId;
    private Long recordId;
    private String templateVersion;
    private String contentHash;
    private String signedName;
    private LocalDateTime signedAt;
    private String ip;
    private String userAgent;
    private String pdfUrl;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
