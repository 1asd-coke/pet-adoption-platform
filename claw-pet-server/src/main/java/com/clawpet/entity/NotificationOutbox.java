package com.clawpet.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("notification_outbox")
public class NotificationOutbox {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long notificationId;
    private String channel;
    private String recipient;
    private String title;
    private String content;
    private String status;
    private Integer retryCount;
    private LocalDateTime nextRetryAt;
    private String error;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
