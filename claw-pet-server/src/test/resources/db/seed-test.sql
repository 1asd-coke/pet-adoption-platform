-- 集成测试最小夹具（幂等）：账号 admin/user/user2 密码均为 admin123
SET NAMES utf8mb4;

INSERT IGNORE INTO users (id, username, password, nickname, role, auth_status) VALUES
(1, 'admin', '$2b$10$IkazYtHNcjZnPVEESwya5e5fULG8qwU6gZVVn8Du5TkLcrkq6Ngda', '管理员', 'admin', 'unauth'),
(2, 'user', '$2b$10$IkazYtHNcjZnPVEESwya5e5fULG8qwU6gZVVn8Du5TkLcrkq6Ngda', '用户', 'user', 'unauth'),
(3, 'user2', '$2b$10$IkazYtHNcjZnPVEESwya5e5fULG8qwU6gZVVn8Du5TkLcrkq6Ngda', '用户二', 'user', 'unauth');

INSERT IGNORE INTO pet_category (id, name, status) VALUES
(1, '猫咪', 'active'),
(2, '狗狗', 'active'),
(3, '已禁用分类', 'disabled');

INSERT IGNORE INTO pet_info (id, name, category_id, breed, age, gender, weight, health_status, vaccine_status, description, status) VALUES
(1, '集成测试奶糖', 1, '布偶猫', '2岁', 'female', '4.8kg', 'healthy', 'vaccinated', '集成测试宠物', 'available'),
(2, '集成测试年糕', 1, '橘猫', '8个月', 'male', '4.2kg', 'healthy', 'vaccinating', '集成测试宠物', 'available'),
(3, '集成测试铁柱', 2, '中华田园犬', '2岁', 'male', '18kg', 'healthy', 'vaccinated', '集成测试宠物', 'available'),
(4, '集成测试下线', 2, '柴犬', '1岁', 'female', '9kg', 'healthy', 'vaccinated', '离线宠物', 'offline'),
(5, '禁用分类宠物', 3, '兔子', '1岁', 'male', '1.5kg', 'healthy', 'vaccinated', '禁用分类', 'available');

INSERT IGNORE INTO pet_image (id, pet_id, url, is_cover, sort) VALUES
(1, 1, '/profile/pet/demo-01.jpg', 1, 0),
(2, 2, '/profile/pet/demo-02.jpg', 1, 0),
(3, 3, '/profile/pet/demo-03.jpg', 1, 0);

INSERT IGNORE INTO shelter_info (id, name, address, phone, email, work_hours, wechat, description, image) VALUES
(1, '集成测试领养中心', '测试地址', '021-00000000', 'test@clawpet.local', '10:00-20:00', 'test', '测试收容所', '/profile/pet/shelter.jpg');

INSERT IGNORE INTO adoption_guide (id, title, content) VALUES
(1, '领养须知', '集成测试须知内容');

INSERT IGNORE INTO pet_tip (id, title, content, sort) VALUES
(1, '集成测试小常识', '集成测试小常识内容', 1);
