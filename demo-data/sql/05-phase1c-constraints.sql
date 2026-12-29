-- ========================================
-- Phase 1-C：约束、索引、字符集统一（幂等迁移脚本）
-- 运行：mysql -u root claw_pet < demo-data/sql/05-phase1c-constraints.sql
-- ========================================
SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS clawpet_add_column_if_missing;
DROP PROCEDURE IF EXISTS clawpet_ensure_index;
DROP PROCEDURE IF EXISTS clawpet_ensure_check;

DELIMITER $$

CREATE PROCEDURE clawpet_add_column_if_missing(IN tbl VARCHAR(64), IN col VARCHAR(64), IN ddl VARCHAR(1000))
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                 WHERE table_schema = DATABASE() AND table_name = tbl AND column_name = col) THEN
    SET @s = CONCAT('ALTER TABLE `', tbl, '` ADD COLUMN ', ddl);
    PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
  END IF;
END$$

CREATE PROCEDURE clawpet_ensure_index(IN tbl VARCHAR(64), IN idx VARCHAR(64), IN cols VARCHAR(255), IN unique_flag TINYINT)
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.statistics
                 WHERE table_schema = DATABASE() AND table_name = tbl AND index_name = idx) THEN
    SET @s = CONCAT('ALTER TABLE `', tbl, '` ADD ', IF(unique_flag = 1, 'UNIQUE ', ''), 'INDEX `', idx, '` (', cols, ')');
    PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
  END IF;
END$$

CREATE PROCEDURE clawpet_ensure_check(IN tbl VARCHAR(64), IN cname VARCHAR(64), IN expr VARCHAR(500))
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.table_constraints
                 WHERE constraint_schema = DATABASE() AND table_name = tbl
                   AND constraint_name = cname AND constraint_type = 'CHECK') THEN
    SET @s = CONCAT('ALTER TABLE `', tbl, '` ADD CONSTRAINT `', cname, '` CHECK (', expr, ')');
    PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
  END IF;
END$$

DELIMITER ;

-- 1) 活跃申请唯一：pending 时 active_pet_id=pet_id，其余状态为 NULL（唯一索引允许多个 NULL）
CALL clawpet_add_column_if_missing('adopt_application', 'active_pet_id',
  '`active_pet_id` bigint GENERATED ALWAYS AS (CASE WHEN `status` = ''pending'' THEN `pet_id` ELSE NULL END) STORED COMMENT ''活跃申请唯一键：仅 pending 时有值''');
CALL clawpet_ensure_index('adopt_application', 'uk_active_pet', '`active_pet_id`', 1);

-- 2) 领养记录：一个申请只生成一条记录
CALL clawpet_ensure_index('adopt_record', 'uk_record_application', '`application_id`', 1);

-- 3) 宠物图片：同一宠物同一 URL 不重复
CALL clawpet_ensure_index('pet_image', 'uk_pet_url', '`pet_id`,`url`', 1);

-- 4) CHECK 约束
CALL clawpet_ensure_check('pet_info', 'chk_pet_status', '`status` IN (''available'',''adopting'',''adopted'',''offline'')');
CALL clawpet_ensure_check('adopt_application', 'chk_app_status', '`status` IN (''pending'',''approved'',''rejected'',''cancelled'',''expired'')');
CALL clawpet_ensure_check('users', 'chk_user_role', '`role` IN (''admin'',''user'')');
CALL clawpet_ensure_check('pet_category', 'chk_category_status', '`status` IN (''active'',''disabled'')');
CALL clawpet_ensure_check('pet_comment', 'chk_comment_status', '`status` IN (''active'',''hidden'')');
CALL clawpet_ensure_check('adopt_record', 'chk_followup_status', '`followup_status` IN (''pending'',''done'')');
CALL clawpet_ensure_check('adoption_story', 'chk_story_showcase', '`showcase` IN (0,1)');
CALL clawpet_ensure_check('notification', 'chk_notification_read', '`is_read` IN (0,1)');

-- 5) 查询/排序索引
CALL clawpet_ensure_index('adopt_application', 'idx_app_status_created', '`status`,`created_at`', 0);
CALL clawpet_ensure_index('adopt_application', 'idx_app_user_created', '`user_id`,`created_at`', 0);
CALL clawpet_ensure_index('adopt_record', 'idx_record_user', '`user_id`', 0);
CALL clawpet_ensure_index('adopt_record', 'idx_record_pet', '`pet_id`', 0);
CALL clawpet_ensure_index('adopt_record', 'idx_record_created', '`created_at`', 0);
CALL clawpet_ensure_index('notification', 'idx_notif_user_read_created', '`user_id`,`is_read`,`created_at`', 0);
CALL clawpet_ensure_index('pet_comment', 'idx_comment_pet_status_created', '`pet_id`,`status`,`created_at`', 0);
CALL clawpet_ensure_index('pet_comment', 'idx_comment_parent', '`parent_id`', 0);
CALL clawpet_ensure_index('pet_comment', 'idx_comment_user', '`user_id`', 0);
CALL clawpet_ensure_index('pet_info', 'idx_pet_cat_status', '`category_id`,`status`', 0);
CALL clawpet_ensure_index('pet_info', 'idx_pet_created', '`created_at`', 0);
CALL clawpet_ensure_index('followup_record', 'idx_followup_record_time', '`record_id`,`created_at`', 0);
CALL clawpet_ensure_index('adoption_story', 'idx_story_showcase_updated', '`showcase`,`updated_at`', 0);
CALL clawpet_ensure_index('users', 'idx_users_role', '`role`', 0);

-- 6) 注释修正
ALTER TABLE pet_info MODIFY COLUMN `status` varchar(20) DEFAULT 'available'
  COMMENT '领养状态: available/adopting/adopted/offline';
ALTER TABLE adopt_application MODIFY COLUMN `status` varchar(20) DEFAULT 'pending'
  COMMENT '状态: pending/approved/rejected/cancelled/expired';

-- 7) 字符集统一（5 个 utf8mb4_general_ci 列所在表）
ALTER TABLE adoption_guide CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE adoption_story CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE pet_tip CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

DROP PROCEDURE IF EXISTS clawpet_add_column_if_missing;
DROP PROCEDURE IF EXISTS clawpet_ensure_index;
DROP PROCEDURE IF EXISTS clawpet_ensure_check;
