package com.clawpet.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("followup_plan")
public class FollowupPlan {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long recordId;
    private Long petId;
    private Long userId;
    private LocalDate dueDate;
    private String status;
    private String channel;
    private String note;
    private LocalDateTime completedAt;
    private Integer reminderSent;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableField(exist = false)
    private String petName;
    @TableField(exist = false)
    private String userName;
    @TableField(exist = false)
    private String phone;
}
