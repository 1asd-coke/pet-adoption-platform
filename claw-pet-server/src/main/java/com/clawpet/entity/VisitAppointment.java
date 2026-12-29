package com.clawpet.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("visit_appointment")
public class VisitAppointment {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long petId;

    private LocalDate visitDate;

    private String timeSlot;

    private String visitorName;

    private String phone;

    private String note;

    /** pending / approved / rejected / completed / cancelled */
    private String status;

    private String adminRemark;

    private Long reviewedBy;

    private LocalDateTime reviewedAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableLogic
    private Integer deleted;

    @TableField(exist = false)
    private String petName;

    @TableField(exist = false)
    private String petCover;

    @TableField(exist = false)
    private String username;

    @TableField(exist = false)
    private String nickname;
}
