-- Flyway V2: 初始演示数据（默认账号 admin/user、分类、15 只演示宠物、图片、收容所、领养须知、小常识）
-- 默认账号密码均为 admin123（BCrypt），生产部署后请立即修改。
SET NAMES utf8mb4;

-- 默认管理员（密码 admin123 / BCrypt 加密）
INSERT IGNORE INTO users (id, username, password, role) VALUES
(1, 'admin', '$2b$10$IkazYtHNcjZnPVEESwya5e5fULG8qwU6gZVVn8Du5TkLcrkq6Ngda', 'admin'),
(2, 'user', '$2b$10$IkazYtHNcjZnPVEESwya5e5fULG8qwU6gZVVn8Du5TkLcrkq6Ngda', 'user');

-- 上海领养中心信息
-- image 指向 demo-data/images/pet/shelter.jpg（随仓库分发，启动脚本会自动拷到 claw-pet-server/upload/pet/）
INSERT INTO shelter_info (id, name, address, phone, email, work_hours, wechat, description, image) VALUES (
  1,
  'Claw Pet 上海领养中心',
  '上海市静安区南京西路 1601 号',
  '021-58886666',
  'shanghai@clawpet.com',
  '周一至周日 10:00-20:00',
  'ClawPet_SH',
  '欢迎来到 Claw Pet 上海领养中心！我们位于静安核心商圈，是一家致力于为流浪动物寻找温暖家庭的非营利机构。中心占地 800 平方米，可同时容纳 50 只猫狗，所有动物均经过专业兽医团队的健康评估和行为训练。期待您来与我们一起，为这些小生命找到属于它们的家。',
  '/profile/pet/shelter.jpg'
) ON DUPLICATE KEY UPDATE
  name = VALUES(name), address = VALUES(address), phone = VALUES(phone),
  email = VALUES(email), work_hours = VALUES(work_hours), wechat = VALUES(wechat),
  description = VALUES(description), image = VALUES(image);

-- ========================================
-- 五：领养须知初始内容
-- ========================================

INSERT INTO adoption_guide (id, title, content) VALUES (
  1,
  '领养须知',
  '1、领养人需年满 22 周岁，具有完全民事行为能力，有稳定的工作和收入来源，能为宠物提供长期稳定的生活条件。\n2、本平台仅支持同城领养，方便后续回访跟进；异地申请暂不受理。\n3、申请领养时请认真填写联系方式、家庭住址，并保持手机畅通；工作人员会在 3 个工作日内通过电话或微信与您联系。\n4、领养不收取任何费用。首次领养建议到 Claw Pet 上海领养中心实地探访，与待领养宠物见面后再做决定。\n5、所有领养宠物均已完成基础疫苗接种和绝育手术，并经过 7 天健康观察期；幼龄宠物在适龄后会由收容所统一安排绝育。\n6、领养人需保证居住环境安全：阳台需加装防护网、窗户需安装防护栏，避免宠物发生坠楼、跑失等意外。\n7、领养人需加入 Claw Pet 上海领养互助群，定期在群内分享宠物近况（照片/视频）；长期不分享且联系不上者，工作人员将主动上门回访。\n8、领养后请定期带宠物到正规宠物医院进行体检、疫苗加强和驱虫；宠物生病时应及时就医，不得自行用药。\n9、领养后如因工作变动、住所变更、家庭变故等无法继续饲养，请第一时间联系 Claw Pet 工作人员，我们会协助安排新领养家庭；任何情况下请勿将宠物遗弃街头。\n10、如领养的宠物不慎走失，请在 24 小时内联系 Claw Pet 工作人员；走失宠物在走失后 3 天内找回的概率最高，及时联系能大幅提升找回成功率。\n11、本平台保留对违反领养协议者的追责权利，包括但不限于：收回宠物、取消后续领养资格、必要时追究法律责任。\n12、本须知最终解释权归 Claw Pet 宠物领养平台所有。如有疑问，请通过站内消息联系客服。\n13、来访路线：地铁 2 号线 / 7 号线 静安寺站 6 号口出，沿南京西路步行约 600 米即到；自驾可停对面梅龙镇广场 B2 停车场（首小时免费）。\n14、工作时间：周一至周日 10:00-20:00（含节假日）；如需周末上门看猫狗请提前 1 天微信预约（微信号 ClawPet_SH）。'
) ON DUPLICATE KEY UPDATE
  title = VALUES(title),
  content = VALUES(content);

-- 第二条：法律法规
INSERT INTO adoption_guide (id, title, content) VALUES (
  2,
  '相关法律依据',
  '一、宠物饲养与管理\n根据《中华人民共和国民法典》第一千二百四十五条，饲养的动物造成他人损害的，动物饲养人或者管理人应当承担侵权责任，除非能证明损害是因被侵权人故意或者重大过失造成的。这要求宠物收容中心在管理宠物时，需采取必要措施防止宠物伤人。\n\n依据《中华人民共和国民法典》第一千二百四十六条，若违反管理规定未对动物采取安全措施造成他人损害，同样应承担侵权责任。宠物收容中心需确保宠物在收容期间得到妥善管理，避免对他人造成损害。\n\n《中华人民共和国民法典》第一千二百四十七条规定，禁止饲养的烈性犬等危险动物造成他人损害的，动物饲养人或者管理人应承担严格侵权责任。宠物收容中心不得收容禁止饲养的烈性犬等危险动物。\n\n二、动物防疫\n宠物收容中心需遵守《中华人民共和国动物防疫法》的相关规定，定期为收容的宠物接种疫苗，进行疫病预防和控制，确保宠物健康，防止疫病传播。\n\n三、市容环境卫生管理\n根据《城市市容和环境卫生管理条例》，宠物收容中心在公共场所活动时，需及时清理宠物的排泄物，维护公共环境卫生。同时，需遵守地方关于宠物进入公共场所的限制规定，确保公共秩序和卫生。'
) ON DUPLICATE KEY UPDATE
  title = VALUES(title),
  content = VALUES(content);

-- ========================================
-- 六：小常识初始内容
-- ========================================

INSERT INTO pet_tip (id, title, content, sort) VALUES
(1, '领养宠物的准备', '在领养之前，请确保您已经准备好以下物品：\n1. 食盆、水盆\n2. 合适的宠物粮食\n3. 牵引绳、项圈（狗狗）\n4. 猫砂盆、猫砂（猫咪）\n5. 舒适的窝或垫子\n6. 适合的玩具\n7. 身份证件', 1),
(2, '如何与新领养的宠物建立信任', '新领养的宠物需要时间适应新环境，建议：\n1. 给它一个安静的小空间，让它能躲藏休息\n2. 不要急着强行互动，让它主动接近你\n3. 用零食建立正面关联\n4. 保持规律喂食和作息\n5. 多用温和的语气和缓慢的动作\n6. 第一次 1-2 周内尽量不带它外出', 2),
(3, '宠物定期体检的重要性', '即使是领养的健康宠物，也建议：\n1. 每年至少体检一次\n2. 按时接种疫苗\n3. 定期驱虫（体内 + 体外）\n4. 绝育手术建议在 6-12 月龄进行\n5. 出现异常及时就医，不要自行用药', 3)
ON DUPLICATE KEY UPDATE title = VALUES(title), content = VALUES(content), sort = VALUES(sort);

-- 宠物分类
INSERT IGNORE INTO pet_category (id, name) VALUES
(1, '猫咪'),
(2, '狗狗'),
(3, '兔子'),
(4, '仓鼠'),
(5, '其他');

-- 宠物信息 (15 只, 全部待领养)
INSERT IGNORE INTO pet_info (id, name, category_id, breed, age, gender, weight, health_status, vaccine_status, description, status) VALUES
(1, '奶糖', 1, '布偶猫', '2岁', 'female', '4.8kg', 'healthy', 'vaccinated', '蓝眼睛仙女猫，性格温柔粘人。已绝育疫苗。', 'available'),
(2, '年糕', 1, '橘猫', '8个月', 'male', '4.2kg', 'healthy', 'vaccinating', '活力小橘猫，会用猫砂不挑食。正在打疫苗。', 'available'),
(3, '雪宝', 1, '英短银渐层', '1岁', 'female', '3.6kg', 'healthy', 'vaccinated', '银白色小公主，害羞粘人。已绝育疫苗。', 'available'),
(4, '墨宝', 1, '黑猫', '2岁', 'male', '4.5kg', 'healthy', 'vaccinated', '全黑绿眼中华田园猫，神秘帅气。', 'available'),
(5, '铁柱', 2, '中华田园犬', '2岁', 'male', '18kg', 'healthy', 'vaccinated', '黄狗铁柱，看家好手聪明听话。已绝育疫苗。', 'available'),
(6, '团团', 2, '柴犬', '1岁', 'female', '9kg', 'sick', 'vaccinated', '微笑柴犬妹妹，治疗皮肤病中快好了。', 'available'),
(7, '咖啡', 2, '拉布拉多', '2岁', 'male', '26kg', 'healthy', 'vaccinated', '精力充沛爱玩球，已完成基本训练。', 'available'),
(8, '豆花', 2, '边牧', '1岁半', 'female', '15kg', 'healthy', 'vaccinated', '黑白边牧妹妹，会接飞盘和握手。', 'available'),
(9, '跳跳', 3, '荷兰垂耳兔', '1岁', 'male', '1.5kg', 'healthy', 'vaccinated', '垂耳兔小男生，毛茸茸像棉花糖。', 'available'),
(10, '布丁', 3, '荷兰猪', '8个月', 'female', '0.8kg', 'healthy', 'unvaccinated', '胖胖荷兰猪，爱吃提摩西草和水果。', 'available'),
(11, '绒绒', 4, '金丝熊仓鼠', '5个月', 'male', '0.15kg', 'healthy', 'unvaccinated', '奶茶色金丝熊，腮帮子塞满食物超萌。', 'available'),
(12, '彩虹', 5, '虎皮鹦鹉', '2岁', 'female', '0.03kg', 'healthy', 'unvaccinated', '会说"你好"的聪明小鹦鹉，已上手。', 'available'),
(13, '咕咕', 5, '玄凤鹦鹉', '1岁', 'male', '0.08kg', 'healthy', 'unvaccinated', '黄化玄凤，头顶小羽冠超可爱。', 'available'),
(14, '闪电', 5, '蜜袋鼯', '8个月', 'male', '0.12kg', 'healthy', 'unvaccinated', '会滑翔的小蜜袋鼯，手掌大小超可爱。', 'available'),
(15, '憨憨', 2, '法斗', '3岁', 'male', '13kg', 'healthy', 'vaccinated', '丑萌法斗，不爱叫不拆家。已绝育疫苗。', 'available');

-- 宠物图片（每只一张封面）
-- ⚠️ 图片文件不在 claw-pet-server/upload/pet/ 里，而是随仓库放在 demo-data/images/pet/
--    首次部署：把 demo-data/images/pet/*.jpg 全部拷到 claw-pet-server/upload/pet/ 即可
--    （详见 demo-data/README.md；用 start.bat / scripts/start.sh 启动会自动拷）
--    路径必须带前导斜杠，前端是当绝对路径用的
INSERT IGNORE INTO pet_image (pet_id, url, is_cover, sort) VALUES
(1,  '/profile/pet/demo-01.jpg', 1, 0),
(2,  '/profile/pet/demo-02.jpg', 1, 0),
(3,  '/profile/pet/demo-03.jpg', 1, 0),
(4,  '/profile/pet/demo-04.jpg', 1, 0),
(5,  '/profile/pet/demo-05.jpg', 1, 0),
(6,  '/profile/pet/demo-06.jpg', 1, 0),
(7,  '/profile/pet/demo-07.jpg', 1, 0),
(8,  '/profile/pet/demo-08.jpg', 1, 0),
(9,  '/profile/pet/demo-09.jpg', 1, 0),
(10, '/profile/pet/demo-10.jpg', 1, 0),
(11, '/profile/pet/demo-11.jpg', 1, 0),
(12, '/profile/pet/demo-12.jpg', 1, 0),
(13, '/profile/pet/demo-13.jpg', 1, 0),
(14, '/profile/pet/demo-14.jpg', 1, 0),
(15, '/profile/pet/demo-15.jpg', 1, 0);

-- 收容所图片（首页 hero 图），对应 demo-data/images/pet/shelter.jpg
-- 这里用 UPDATE 而不是 INSERT，方便对已建库的存量数据做修正
UPDATE shelter_info SET image = '/profile/pet/shelter.jpg' WHERE id = 1;
