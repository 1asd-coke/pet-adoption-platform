-- Flyway V4: Phase 5 选做——探访预约（到访评估前置于领养申请）
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `visit_appointment` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL COMMENT '预约用户ID',
  `pet_id` bigint DEFAULT NULL COMMENT '意向宠物ID',
  `visit_date` date NOT NULL COMMENT '到访日期',
  `time_slot` varchar(20) NOT NULL COMMENT '时段（09:00-11:00 等）',
  `visitor_name` varchar(50) NOT NULL COMMENT '到访人姓名',
  `phone` varchar(20) NOT NULL COMMENT '联系电话',
  `note` varchar(500) DEFAULT '' COMMENT '备注',
  `status` varchar(20) NOT NULL DEFAULT 'pending' COMMENT 'pending/approved/rejected/completed/cancelled',
  `admin_remark` varchar(500) DEFAULT '' COMMENT '管理员备注/拒绝原因',
  `reviewed_by` bigint DEFAULT NULL COMMENT '审核管理员ID',
  `reviewed_at` datetime DEFAULT NULL COMMENT '审核时间',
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
