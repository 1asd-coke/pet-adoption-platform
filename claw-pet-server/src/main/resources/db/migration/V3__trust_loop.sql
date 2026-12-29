-- Flyway V3: Phase 3 信任闭环 MVP（电子协议、回访计划、审计/登录日志、黑名单、通知 Outbox）
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `agreement_template` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `version` varchar(20) NOT NULL COMMENT '模板版本号',
  `title` varchar(200) NOT NULL COMMENT '协议标题',
  `content` mediumtext NOT NULL COMMENT '协议正文',
  `effective_at` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '生效时间',
  `active` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否当前生效模板',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_agreement_template_version` (`version`),
  KEY `idx_agreement_template_active` (`active`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='领养协议模板（版本化）';

CREATE TABLE IF NOT EXISTS `adoption_agreement` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `application_id` bigint NOT NULL COMMENT '领养申请ID',
  `record_id` bigint DEFAULT NULL COMMENT '领养记录ID',
  `template_version` varchar(20) NOT NULL COMMENT '协议模板版本',
  `content_hash` varchar(64) NOT NULL COMMENT '协议内容 SHA-256',
  `signed_name` varchar(50) NOT NULL COMMENT '签署人姓名',
  `signed_at` datetime NOT NULL COMMENT '签署时间',
  `ip` varchar(64) DEFAULT '' COMMENT '签署 IP',
  `user_agent` varchar(500) DEFAULT '' COMMENT '签署 UA',
  `pdf_url` varchar(500) DEFAULT '' COMMENT 'PDF 存档地址',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_agreement_application` (`application_id`),
  KEY `idx_agreement_record` (`record_id`),
  KEY `idx_agreement_user_time` (`signed_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='领养协议签署记录';

CREATE TABLE IF NOT EXISTS `followup_plan` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `record_id` bigint NOT NULL COMMENT '领养记录ID',
  `pet_id` bigint DEFAULT NULL,
  `user_id` bigint NOT NULL COMMENT '领养人ID',
  `due_date` date NOT NULL COMMENT '应回访日期',
  `status` varchar(20) NOT NULL DEFAULT 'pending' COMMENT 'pending/done/overdue',
  `channel` varchar(20) NOT NULL DEFAULT 'in_app' COMMENT '提醒渠道 in_app/sms/email',
  `note` varchar(500) DEFAULT '' COMMENT '备注',
  `completed_at` datetime DEFAULT NULL COMMENT '完成时间',
  `reminder_sent` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否已发送到期提醒',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_plan_record` (`record_id`),
  KEY `idx_plan_user_due` (`user_id`,`due_date`),
  KEY `idx_plan_status_due` (`status`,`due_date`),
  CONSTRAINT `chk_plan_status` CHECK ((`status` in (_utf8mb4'pending',_utf8mb4'done',_utf8mb4'overdue')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='回访计划';

CREATE TABLE IF NOT EXISTS `audit_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `actor_id` bigint DEFAULT NULL COMMENT '操作人ID（0 表示系统）',
  `actor_role` varchar(20) DEFAULT '' COMMENT '操作人角色',
  `action` varchar(64) NOT NULL COMMENT '操作动作',
  `resource_type` varchar(64) DEFAULT '' COMMENT '资源类型',
  `resource_id` bigint DEFAULT NULL COMMENT '资源ID',
  `before_json` mediumtext COMMENT '变更前数据',
  `after_json` mediumtext COMMENT '变更后数据',
  `ip` varchar(64) DEFAULT '',
  `user_agent` varchar(500) DEFAULT '',
  `request_id` varchar(64) DEFAULT '',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_audit_actor_time` (`actor_id`,`created_at`),
  KEY `idx_audit_action_time` (`action`,`created_at`),
  KEY `idx_audit_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='操作审计日志';

CREATE TABLE IF NOT EXISTS `login_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint DEFAULT NULL,
  `username` varchar(80) DEFAULT '',
  `ip` varchar(64) DEFAULT '',
  `user_agent` varchar(500) DEFAULT '',
  `success` tinyint(1) NOT NULL DEFAULT '0',
  `reason` varchar(200) DEFAULT '',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_login_user_time` (`user_id`,`created_at`),
  KEY `idx_login_success_time` (`success`,`created_at`),
  KEY `idx_login_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='登录审计日志';

CREATE TABLE IF NOT EXISTS `blacklist` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL COMMENT '被列入黑名单的用户ID',
  `reason` varchar(500) NOT NULL COMMENT '原因',
  `evidence` varchar(1000) DEFAULT '' COMMENT '证据/备注',
  `created_by` bigint DEFAULT NULL COMMENT '操作管理员ID',
  `expires_at` datetime DEFAULT NULL COMMENT '到期时间，NULL 表示永久',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_blacklist_user_expires` (`user_id`,`expires_at`),
  KEY `idx_blacklist_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='领养黑名单';

CREATE TABLE IF NOT EXISTS `notification_outbox` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `notification_id` bigint DEFAULT NULL COMMENT '关联站内通知ID',
  `channel` varchar(20) NOT NULL DEFAULT 'sms' COMMENT 'sms/email/in_app',
  `recipient` varchar(200) NOT NULL COMMENT '接收地址（手机号/邮箱）',
  `title` varchar(200) DEFAULT '',
  `content` varchar(1000) DEFAULT '',
  `status` varchar(20) NOT NULL DEFAULT 'pending' COMMENT 'pending/sent/failed',
  `retry_count` int NOT NULL DEFAULT '0',
  `next_retry_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `error` varchar(500) DEFAULT '',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_outbox_status_next` (`status`,`next_retry_at`),
  KEY `idx_outbox_notification` (`notification_id`),
  CONSTRAINT `chk_outbox_channel` CHECK ((`channel` in (_utf8mb4'in_app',_utf8mb4'sms',_utf8mb4'email'))),
  CONSTRAINT `chk_outbox_status` CHECK ((`status` in (_utf8mb4'pending',_utf8mb4'sent',_utf8mb4'failed')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='通知 Outbox（短信/邮件异步重试）';

INSERT INTO agreement_template (version, title, content, active)
VALUES ('v1', 'Claw Pet 宠物领养协议', '甲方（送养方）：Claw Pet 领养中心\n乙方（领养人）：以电子签署姓名为准\n\n第一条 领养对象\n乙方自愿领养甲方平台登记的待领养宠物，宠物名称、品种及健康信息以领养申请及平台档案为准。\n\n第二条 领养条件\n乙方已年满 18 周岁，具有完全民事行为能力，有稳定住所和收入来源，并已如实填写联系方式、居住条件及养宠经验。\n\n第三条 科学饲养\n乙方承诺为宠物提供安全、卫生的生活环境，按时接种疫苗、定期驱虫体检，不虐待、不遗弃、不用于繁殖或商业牟利。\n\n第四条 回访配合\n乙方同意甲方在领养后第 7 天、第 30 天、第 90 天进行回访，并配合提供宠物近况与照片；如联系方式或住址变更，应在 7 日内主动告知甲方。\n\n第五条 不得转送\n未经甲方书面同意，乙方不得将宠物转送、出售或交由他人饲养。如因客观原因无法继续饲养，应第一时间联系甲方协商安置。\n\n第六条 违约责任\n乙方违反本协议约定的，甲方有权要求整改、收回宠物、将乙方列入领养黑名单，并保留追究相应责任的权利。\n\n第七条 个人信息\n甲方仅在领养审核、协议存档与回访服务范围内处理乙方个人信息，并采取脱敏、权限控制等保护措施。\n\n第八条 生效\n本协议自乙方在线确认并完成电子签署时生效，协议正文、签署时间、IP/UA 摘要及 PDF 存档由甲方留存。', 1)
ON DUPLICATE KEY UPDATE title = VALUES(title), content = VALUES(content), active = 1;
