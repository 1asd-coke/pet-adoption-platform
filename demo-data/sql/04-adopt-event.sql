-- 领养状态变更事件日志（幂等迁移脚本）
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
