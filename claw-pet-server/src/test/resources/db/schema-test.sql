/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `adopt_application` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '申请ID',
  `pet_id` bigint DEFAULT NULL COMMENT '宠物ID',
  `user_id` bigint DEFAULT NULL COMMENT '申请人ID',
  `reason` text COMMENT '领养理由',
  `housing_condition` varchar(200) DEFAULT '' COMMENT '住房条件',
  `experience` varchar(200) DEFAULT '' COMMENT '养宠经验',
  `contact_phone` varchar(20) DEFAULT '' COMMENT '联系电话',
  `contact_address` varchar(200) DEFAULT '' COMMENT '联系地址',
  `status` varchar(20) DEFAULT 'pending' COMMENT '状态: pending/approved/rejected/cancelled/expired',
  `reject_reason` varchar(500) DEFAULT '' COMMENT '拒绝原因',
  `review_user_id` bigint DEFAULT NULL COMMENT '审核人ID',
  `review_time` datetime DEFAULT NULL COMMENT '审核时间',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `active_pet_id` bigint GENERATED ALWAYS AS ((case when (`status` = _utf8mb4'pending') then `pet_id` else NULL end)) STORED COMMENT '活跃申请唯一键：仅 pending 时有值',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_active_pet` (`active_pet_id`),
  KEY `idx_pet` (`pet_id`),
  KEY `idx_user` (`user_id`),
  KEY `idx_status` (`status`),
  KEY `idx_app_status_created` (`status`,`created_at`),
  KEY `idx_app_user_created` (`user_id`,`created_at`),
  CONSTRAINT `chk_app_status` CHECK ((`status` in (_utf8mb4'pending',_utf8mb4'approved',_utf8mb4'rejected',_utf8mb4'cancelled',_utf8mb4'expired')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='领养申请表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `adopt_event` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '事件ID',
  `application_id` bigint NOT NULL COMMENT '领养申请ID',
  `pet_id` bigint DEFAULT NULL COMMENT '宠物ID',
  `user_id` bigint DEFAULT NULL COMMENT '申请人ID',
  `event_type` varchar(30) NOT NULL COMMENT 'APPLIED/APPROVED/REJECTED/CANCELLED/EXPIRED/DELETED',
  `from_status` varchar(20) DEFAULT NULL COMMENT '变更前状态',
  `to_status` varchar(20) DEFAULT NULL COMMENT '变更后状态',
  `operator_id` bigint DEFAULT NULL COMMENT '操作人ID，系统为0',
  `note` varchar(500) DEFAULT '' COMMENT '备注/原因',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_event_application` (`application_id`),
  KEY `idx_event_pet` (`pet_id`),
  KEY `idx_event_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='领养状态变更事件表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `adopt_record` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '记录ID',
  `application_id` bigint DEFAULT NULL COMMENT '申请ID',
  `pet_id` bigint DEFAULT NULL COMMENT '宠物ID',
  `user_id` bigint DEFAULT NULL COMMENT '领养人ID',
  `adopt_time` datetime DEFAULT NULL COMMENT '领养时间',
  `followup_status` varchar(20) DEFAULT 'pending' COMMENT '回访: pending/done',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_record_application` (`application_id`),
  KEY `idx_application` (`application_id`),
  KEY `idx_record_user` (`user_id`),
  KEY `idx_record_pet` (`pet_id`),
  KEY `idx_record_created` (`created_at`),
  CONSTRAINT `chk_followup_status` CHECK ((`followup_status` in (_utf8mb4'pending',_utf8mb4'done')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='领养记录表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `adoption_guide` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `title` varchar(200) NOT NULL DEFAULT '领养须知',
  `content` mediumtext NOT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `adoption_story` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `record_id` bigint NOT NULL,
  `pet_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `story` mediumtext,
  `showcase` tinyint(1) DEFAULT '0',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_record` (`record_id`),
  KEY `idx_user` (`user_id`),
  KEY `idx_showcase` (`showcase`),
  KEY `idx_story_showcase_updated` (`showcase`,`updated_at`),
  CONSTRAINT `chk_story_showcase` CHECK ((`showcase` in (0,1)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `followup_record` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '回访ID',
  `record_id` bigint DEFAULT NULL COMMENT '领养记录ID',
  `content` text COMMENT '回访内容',
  `images` varchar(2000) DEFAULT '' COMMENT '回访图片',
  `followup_time` datetime DEFAULT NULL COMMENT '回访时间',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_record` (`record_id`),
  KEY `idx_followup_record_time` (`record_id`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='回访记录表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `notification` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '通知ID',
  `user_id` bigint NOT NULL COMMENT '接收通知的用户ID',
  `type` varchar(20) NOT NULL COMMENT '通知类型',
  `title` varchar(200) NOT NULL COMMENT '通知标题',
  `content` text COMMENT '通知正文',
  `related_id` bigint DEFAULT NULL COMMENT '关联ID',
  `is_read` tinyint(1) DEFAULT '0' COMMENT '0未读 1已读',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user_read` (`user_id`,`is_read`),
  KEY `idx_created` (`created_at`),
  KEY `idx_notif_user_read_created` (`user_id`,`is_read`,`created_at`),
  CONSTRAINT `chk_notification_read` CHECK ((`is_read` in (0,1)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='通知表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `pet_category` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '分类ID',
  `name` varchar(50) NOT NULL COMMENT '分类名称',
  `icon` varchar(200) DEFAULT '' COMMENT '图标',
  `sort` int DEFAULT '0' COMMENT '排序',
  `status` varchar(10) DEFAULT 'active' COMMENT '状态: active/disabled',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  CONSTRAINT `chk_category_status` CHECK ((`status` in (_utf8mb4'active',_utf8mb4'disabled')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='宠物分类表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `pet_comment` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '评论ID',
  `pet_id` bigint DEFAULT NULL COMMENT '宠物ID',
  `user_id` bigint DEFAULT NULL COMMENT '用户ID',
  `content` varchar(1000) NOT NULL COMMENT '评论内容',
  `parent_id` bigint DEFAULT '0' COMMENT '父评论ID',
  `reply_to_user_id` bigint DEFAULT NULL COMMENT '回复目标用户ID',
  `status` varchar(10) DEFAULT 'active' COMMENT '状态: active/hidden',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_pet` (`pet_id`),
  KEY `idx_comment_pet_status_created` (`pet_id`,`status`,`created_at`),
  KEY `idx_comment_parent` (`parent_id`),
  KEY `idx_comment_user` (`user_id`),
  CONSTRAINT `chk_comment_status` CHECK ((`status` in (_utf8mb4'active',_utf8mb4'hidden')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='评论表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `pet_favorite` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '收藏ID',
  `user_id` bigint DEFAULT NULL COMMENT '用户ID',
  `pet_id` bigint DEFAULT NULL COMMENT '宠物ID',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_pet` (`user_id`,`pet_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='收藏表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `pet_image` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `pet_id` bigint NOT NULL COMMENT '宠物ID',
  `url` varchar(500) NOT NULL COMMENT '图片URL',
  `is_cover` tinyint(1) DEFAULT '0' COMMENT '是否封面 0否 1是',
  `sort` int DEFAULT '0' COMMENT '排序',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pet_url` (`pet_id`,`url`),
  KEY `idx_pet_id` (`pet_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='宠物图片表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `pet_info` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '宠物ID',
  `name` varchar(100) NOT NULL COMMENT '宠物名称',
  `category_id` bigint DEFAULT NULL COMMENT '分类ID',
  `breed` varchar(100) DEFAULT '' COMMENT '品种',
  `age` varchar(20) DEFAULT '' COMMENT '年龄',
  `gender` varchar(10) DEFAULT 'unknown' COMMENT '性别: male/female/unknown',
  `weight` varchar(20) DEFAULT '' COMMENT '体重',
  `health_status` varchar(20) DEFAULT 'healthy' COMMENT '健康: healthy/sick/recovering',
  `vaccine_status` varchar(20) DEFAULT 'unvaccinated' COMMENT '疫苗: unvaccinated/vaccinated/vaccinating',
  `description` text COMMENT '描述',
  `status` varchar(20) DEFAULT 'available' COMMENT '领养状态: available/adopting/adopted/offline',
  `publish_user_id` bigint DEFAULT NULL COMMENT '发布人ID',
  `view_count` int DEFAULT '0' COMMENT '浏览次数',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_category` (`category_id`),
  KEY `idx_status` (`status`),
  KEY `idx_pet_cat_status` (`category_id`,`status`),
  KEY `idx_pet_created` (`created_at`),
  CONSTRAINT `chk_pet_status` CHECK ((`status` in (_utf8mb4'available',_utf8mb4'adopting',_utf8mb4'adopted',_utf8mb4'offline')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='宠物信息表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `pet_tip` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `title` varchar(200) NOT NULL,
  `content` mediumtext NOT NULL,
  `publish_date` datetime DEFAULT CURRENT_TIMESTAMP,
  `sort` int DEFAULT '0',
  `deleted` int DEFAULT '0',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_publish_date` (`publish_date`),
  KEY `idx_deleted` (`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `shelter_info` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `name` varchar(100) DEFAULT '' COMMENT '收容所名称',
  `address` varchar(300) DEFAULT '' COMMENT '地址',
  `phone` varchar(50) DEFAULT '' COMMENT '联系电话',
  `email` varchar(100) DEFAULT '' COMMENT '邮箱',
  `work_hours` varchar(200) DEFAULT '' COMMENT '营业时间',
  `wechat` varchar(100) DEFAULT '' COMMENT '微信号',
  `description` text COMMENT '简介描述',
  `image` varchar(500) DEFAULT '' COMMENT '展示图片',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='收容所信息表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `user_security_question` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `question` varchar(255) NOT NULL COMMENT '密保问题',
  `answer` varchar(255) NOT NULL COMMENT '密保答案（BCrypt 加密）',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='密保问题表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `users` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '用户ID',
  `username` varchar(50) NOT NULL COMMENT '用户名',
  `password` varchar(255) NOT NULL COMMENT '密码',
  `nickname` varchar(50) DEFAULT '' COMMENT '昵称',
  `email` varchar(100) DEFAULT '' COMMENT '邮箱',
  `phone` varchar(20) DEFAULT '' COMMENT '手机号',
  `real_name` varchar(50) DEFAULT '' COMMENT '真实姓名',
  `id_card` varchar(20) DEFAULT '' COMMENT '身份证号',
  `address` varchar(200) DEFAULT '' COMMENT '地址',
  `avatar` varchar(500) DEFAULT '' COMMENT '头像URL',
  `auth_status` varchar(10) DEFAULT 'unauth' COMMENT '认证状态: unauth/pending/verified',
  `role` varchar(20) NOT NULL DEFAULT 'user' COMMENT '角色: admin/user',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_username` (`username`),
  KEY `idx_users_role` (`role`),
  CONSTRAINT `chk_user_role` CHECK ((`role` in (_utf8mb4'admin',_utf8mb4'user')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户表';
/*!40101 SET character_set_client = @saved_cs_client */;

-- Phase 3 V3 tables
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

CREATE TABLE IF NOT EXISTS `visit_appointment` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL COMMENT '预约用户ID',
  `pet_id` bigint DEFAULT NULL COMMENT '意向宠物ID',
  `visit_date` date NOT NULL COMMENT '到访日期',
  `time_slot` varchar(20) NOT NULL COMMENT '时段',
  `visitor_name` varchar(50) NOT NULL COMMENT '到访人姓名',
  `phone` varchar(20) NOT NULL COMMENT '联系电话',
  `note` varchar(500) DEFAULT '' COMMENT '备注',
  `status` varchar(20) NOT NULL DEFAULT 'pending' COMMENT 'pending/approved/rejected/completed/cancelled',
  `admin_remark` varchar(500) DEFAULT '' COMMENT '管理员备注',
  `reviewed_by` bigint DEFAULT NULL,
  `reviewed_at` datetime DEFAULT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_visit_user_date` (`user_id`,`visit_date`),
  KEY `idx_visit_date_slot` (`visit_date`,`time_slot`),
  KEY `idx_visit_status` (`status`),
  KEY `idx_visit_pet` (`pet_id`),
  CONSTRAINT `chk_visit_status` CHECK ((`status` in (_utf8mb4'pending',_utf8mb4'approved',_utf8mb4'rejected',_utf8mb4'completed',_utf8mb4'cancelled')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='探访预约';
