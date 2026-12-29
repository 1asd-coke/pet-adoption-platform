-- 集成测试每个用例前重置夹具数据（幂等）
SET NAMES utf8mb4;

DELETE FROM notification_outbox;
DELETE FROM visit_appointment;
DELETE FROM followup_plan;
DELETE FROM adoption_agreement;
DELETE FROM agreement_template;
DELETE FROM audit_log;
DELETE FROM login_log;
DELETE FROM blacklist;
DELETE FROM notification;
DELETE FROM followup_record;
DELETE FROM adoption_story;
DELETE FROM adopt_record;
DELETE FROM adopt_application;
DELETE FROM adopt_event;
DELETE FROM pet_comment;
DELETE FROM pet_favorite;
DELETE FROM user_security_question;
DELETE FROM pet_image;
DELETE FROM pet_info;
DELETE FROM pet_category;
DELETE FROM adoption_guide;
DELETE FROM pet_tip;
DELETE FROM shelter_info;
DELETE FROM users;

INSERT INTO users (id, username, password, nickname, role, auth_status) VALUES
(1, 'admin', '$2b$10$IkazYtHNcjZnPVEESwya5e5fULG8qwU6gZVVn8Du5TkLcrkq6Ngda', '管理员', 'admin', 'unauth'),
(2, 'user', '$2b$10$IkazYtHNcjZnPVEESwya5e5fULG8qwU6gZVVn8Du5TkLcrkq6Ngda', '用户', 'user', 'unauth'),
(3, 'user2', '$2b$10$IkazYtHNcjZnPVEESwya5e5fULG8qwU6gZVVn8Du5TkLcrkq6Ngda', '用户二', 'user', 'unauth');

INSERT INTO pet_category (id, name, status) VALUES
(1, '猫咪', 'active'),
(2, '狗狗', 'active'),
(3, '已禁用分类', 'disabled');

INSERT INTO pet_info (id, name, category_id, breed, age, gender, weight, health_status, vaccine_status, description, status) VALUES
(1, '集成测试奶糖', 1, '布偶猫', '2岁', 'female', '4.8kg', 'healthy', 'vaccinated', '集成测试宠物', 'available'),
(2, '集成测试年糕', 1, '橘猫', '8个月', 'male', '4.2kg', 'healthy', 'vaccinating', '集成测试宠物', 'available'),
(3, '集成测试铁柱', 2, '中华田园犬', '2岁', 'male', '18kg', 'healthy', 'vaccinated', '集成测试宠物', 'available'),
(4, '集成测试下线', 2, '柴犬', '1岁', 'female', '9kg', 'healthy', 'vaccinated', '离线宠物', 'offline'),
(5, '禁用分类宠物', 3, '兔子', '1岁', 'male', '1.5kg', 'healthy', 'vaccinated', '禁用分类', 'available');

INSERT INTO pet_image (id, pet_id, url, is_cover, sort) VALUES
(1, 1, '/profile/pet/demo-01.jpg', 1, 0),
(2, 2, '/profile/pet/demo-02.jpg', 1, 0),
(3, 3, '/profile/pet/demo-03.jpg', 1, 0);

INSERT INTO shelter_info (id, name, address, phone, email, work_hours, wechat, description, image) VALUES
(1, '集成测试领养中心', '测试地址', '021-00000000', 'test@clawpet.local', '10:00-20:00', 'test', '测试收容所', '/profile/pet/shelter.jpg');

INSERT INTO adoption_guide (id, title, content) VALUES
(1, '领养须知', '集成测试须知内容');

INSERT INTO pet_tip (id, title, content, sort) VALUES
(1, '集成测试小常识', '集成测试小常识内容', 1);

INSERT INTO agreement_template (id, version, title, content, active) VALUES
(1, 'v1', 'Claw Pet 宠物领养协议', '甲方（送养方）：Claw Pet 领养中心
乙方（领养人）：以电子签署姓名为准
第一条 领养对象：乙方自愿领养甲方平台登记的待领养宠物。
第二条 回访配合：乙方同意甲方在领养后第 7 天、第 30 天、第 90 天进行回访。
第三条 不得转送：未经甲方同意不得转送、出售或遗弃宠物。
第四条 生效：本协议自乙方在线确认并完成电子签署时生效。', 1);
