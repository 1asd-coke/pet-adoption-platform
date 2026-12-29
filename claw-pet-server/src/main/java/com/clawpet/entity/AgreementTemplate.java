package com.clawpet.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("agreement_template")
public class AgreementTemplate {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String version;
    private String title;
    private String content;
    private LocalDateTime effectiveAt;
    private Integer active;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
