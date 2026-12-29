package com.clawpet.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("audit_log")
public class AuditLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long actorId;
    private String actorRole;
    private String action;
    private String resourceType;
    private Long resourceId;
    private String beforeJson;
    private String afterJson;
    private String ip;
    private String userAgent;
    private String requestId;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
