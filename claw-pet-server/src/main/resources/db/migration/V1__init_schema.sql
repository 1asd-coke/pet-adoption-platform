-- Flyway V1: Claw Pet 基础表结构（16 表，含 Phase 1-B/C 约束与索引）
SET NAMES utf8mb4;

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
CREATE TABLE IF NOT EXISTS `adoption_guide` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `title` varchar(200) NOT NULL DEFAULT '领养须知',
  `content` mediumtext NOT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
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
CREATE TABLE IF NOT EXISTS `pet_favorite` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '收藏ID',
  `user_id` bigint DEFAULT NULL COMMENT '用户ID',
  `pet_id` bigint DEFAULT NULL COMMENT '宠物ID',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_pet` (`user_id`,`pet_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='收藏表';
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
CREATE TABLE IF NOT EXISTS `user_security_question` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `question` varchar(255) NOT NULL COMMENT '密保问题',
  `answer` varchar(255) NOT NULL COMMENT '密保答案（BCrypt 加密）',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='密保问题表';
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
