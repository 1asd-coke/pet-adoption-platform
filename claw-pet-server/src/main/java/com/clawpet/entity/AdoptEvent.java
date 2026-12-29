package com.clawpet.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 领养申请状态变更事件日志（同一事务写入，便于追溯与审计）。
 */
@Data
@TableName("adopt_event")
public class AdoptEvent {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long applicationId;

    private Long petId;

    private Long userId;

    /** APPLIED / APPROVED / REJECTED / CANCELLED / EXPIRED / DELETED */
    private String eventType;

    private String fromStatus;

    private String toStatus;

    /** 操作人：申请人/管理员/系统为 0 */
    private Long operatorId;

    private String note;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
