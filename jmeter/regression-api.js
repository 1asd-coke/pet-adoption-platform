'use strict';

/**
 * Phase 1-E 运行时接口回归（P0/P1 + 权限矩阵 + 状态机 + 约束）。
 * 运行前提：后端已连接测试库（默认 claw_pet_perf，从演示库备份克隆），Redis 已启动。
 * 用法：node jmeter/regression-api.js
 * 结果：控制台 PASS/FAIL 列表 + 结果 JSON 写入 ~/.capy/work/phase1e/results/regression-results.json
 */

const fs = require('fs');
const path = require('path');
const c = require('./lib/common');

const BASE = process.env.BASE_URL || 'http://127.0.0.1:8081';
const DB = process.env.DB_NAME || 'claw_pet_perf';
const RESULTS_DIR = path.join(c.WORK_ROOT, 'results');

const results = [];
let seq = 0;

function check(area, name, pass, detail) {
  const id = 'R' + String(++seq).padStart(2, '0');
  const rec = { id, area, name, pass: !!pass, detail: detail || '' };
  results.push(rec);
  console.log(`${pass ? 'PASS' : 'FAIL'} ${id} [${area}] ${name}${pass ? '' : ' :: ' + detail}`);
  return rec;
}

function expectStatus(area, name, method, urlPath, opts, expected) {
  return c.http(BASE, method, urlPath, opts).then((r) => {
    const list = Array.isArray(expected) ? expected : [expected];
    const ok = list.includes(r.status);
    check(area, name, ok, `expected=${list.join('/')} actual=HTTP ${r.status} body=${(r.text || '').slice(0, 200)}`);
    return r;
  });
}

function expectBodyCode(area, name, method, urlPath, opts, expectedCode, msgIncludes) {
  return c.http(BASE, method, urlPath, opts).then((r) => {
    const list = Array.isArray(expectedCode) ? expectedCode : [expectedCode];
    const code = r.json ? r.json.code : null;
    const msg = r.json ? String(r.json.message || '') : '';
    const ok = list.includes(code) && (!msgIncludes || msg.includes(msgIncludes));
    check(area, name, ok, `expected code=${list.join('/')}${msgIncludes ? ' msg~' + msgIncludes : ''} actual=HTTP ${r.status} code=${code} msg=${msg}`);
    return r;
  });
}

async function register(username, password, extra = {}) {
  const cap = await c.getCaptcha(BASE);
  return c.http(BASE, 'POST', '/api/auth/register', {
    body: { username, password, captchaKey: cap.key, captchaCode: cap.answer, ...extra },
  });
}

async function loginRaw(username, password) {
  const cap = await c.getCaptcha(BASE);
  return c.http(BASE, 'POST', '/api/auth/login', {
    body: { username, password, captchaKey: cap.key, captchaCode: cap.answer },
  });
}

function dbOne(sql) {
  const rows = c.mysql(DB, sql);
  return rows.length ? rows[0] : null;
}

async function createPet(adminToken, name, overrides = {}) {
  const body = {
    name,
    categoryId: 1,
    breed: '中华田园猫',
    age: '1岁',
    gender: 'male',
    weight: '3kg',
    healthStatus: 'healthy',
    vaccineStatus: 'vaccinated',
    description: 'REG_运行时回归测试宠物',
    status: 'available',
    ...overrides,
  };
  const r = await c.http(BASE, 'POST', '/api/pet', { token: adminToken, body });
  if (!r.json || r.json.code !== 200) throw new Error('createPet failed: ' + r.text);
  return Number(r.json.data);
}

async function wsCheck(ticket, waitMs) {
  return new Promise((resolve) => {
    const ws = new WebSocket('ws://127.0.0.1:8081/ws/notification?ticket=' + encodeURIComponent(ticket));
    let opened = false;
    let closed = null;
    let settled = false;
    const done = (result) => {
      if (settled) return;
      settled = true;
      try { ws.close(); } catch (e) { /* ignore */ }
      resolve(result);
    };
    ws.addEventListener('open', () => { opened = true; });
    ws.addEventListener('close', (ev) => {
      closed = { code: ev.code, reason: ev.reason };
      if (waitMs === 0) done({ opened, closed });
    });
    ws.addEventListener('error', () => { /* close follows */ });
    setTimeout(() => done({ opened, closed }), waitMs || 1500);
  });
}

(async () => {
  fs.mkdirSync(RESULTS_DIR, { recursive: true });
  const secret = c.readJwtSecret();

  // ---------- 基础账号与夹具 ----------
  const admin = await c.login(BASE, 'admin', 'admin123');
  const user = await c.login(BASE, 'user', 'admin123');
  const user2 = await c.login(BASE, 'user2', 'admin123');
  check('夹具', '演示账号登录（admin/user/user2，验证码+BCrypt）', !!(admin.token && user.token && user2.token), 'login failed');

  // 清理可能残留的 REG 夹具（测试库专用）
  c.mysql(DB, `
    DELETE FROM notification WHERE title LIKE 'REG_%' OR content LIKE '%REG_%';
    DELETE FROM adopt_event WHERE note LIKE 'REG_%';
    DELETE FROM adopt_event WHERE pet_id IN (SELECT id FROM pet_info WHERE name LIKE 'REG_%');
    DELETE FROM followup_record WHERE content LIKE 'REG_%';
    DELETE FROM adoption_story WHERE story LIKE 'REG_%';
    DELETE FROM adopt_record WHERE pet_id IN (SELECT id FROM pet_info WHERE name LIKE 'REG_%');
    DELETE FROM adopt_application WHERE pet_id IN (SELECT id FROM pet_info WHERE name LIKE 'REG_%');
    DELETE FROM pet_comment WHERE content LIKE 'REG_%';
    DELETE FROM pet_favorite WHERE pet_id IN (SELECT id FROM pet_info WHERE name LIKE 'REG_%');
    DELETE FROM pet_image WHERE pet_id IN (SELECT id FROM pet_info WHERE name LIKE 'REG_%');
    DELETE FROM pet_info WHERE name LIKE 'REG_%';
    DELETE FROM pet_category WHERE name LIKE 'REG_%';
    DELETE FROM users WHERE username LIKE 'reg_%';
  `);

  const regPass = 'RegPass123';
  const userA = { username: 'reg_user_a', password: regPass };
  const userB = { username: 'reg_user_b', password: regPass };

  // ================= A. 认证 / 令牌 / 密码策略 / 密保 =================
  const A = 'A 认证令牌';
  await expectStatus(A, '未登录访问 /api/adopt/list 被拒绝', 'GET', '/api/adopt/list', {}, [401, 403]);
  await expectStatus(A, '未登录提交领养申请被拒绝', 'POST', '/api/adopt/apply', { body: { petId: 1 } }, [401, 403]);
  await expectStatus(A, '未登录调用 change-password 被拒绝（P0-1）', 'POST', '/api/auth/change-password', { body: { oldPassword: 'admin123', newPassword: 'Hacked123' } }, [401, 403]);
  await expectStatus(A, '未登录访问 dashboard 被拒绝（P0-5）', 'GET', '/api/stats/dashboard', {}, [401, 403]);

  {
    const r = await register('reg_weak1', '12345678');
    check(A, '注册拒绝纯数字密码 12345678（R1-03）', r.status === 400 && r.json && r.json.code === 400, `HTTP ${r.status} ${r.text.slice(0, 160)}`);
  }
  {
    const r = await register('reg_weak2', 'abcdefgh');
    check(A, '注册拒绝纯字母密码 abcdefgh（R1-03）', r.status === 400 && r.json && r.json.code === 400, `HTTP ${r.status} ${r.text.slice(0, 160)}`);
  }
  {
    const r = await register(userA.username, userA.password, { securityQuestion: 'REG_我的小学', securityAnswer: 'REG_答案' });
    check(A, '注册 reg_user_a（8-64 位字母+数字 + 密保）', r.status === 200 && r.json && r.json.code === 200, `HTTP ${r.status} ${r.text.slice(0, 160)}`);
  }
  {
    const r = await register(userA.username, userA.password);
    check(A, '重复用户名注册返回 409', r.status === 409 && r.json && r.json.code === 409, `HTTP ${r.status} ${r.text.slice(0, 160)}`);
  }
  {
    const r = await loginRaw(userA.username, 'WrongPass1');
    check(A, '错误密码登录返回 401', r.status === 401 && r.json && r.json.code === 401, `HTTP ${r.status} ${r.text.slice(0, 160)}`);
  }
  {
    const r = await loginRaw(userA.username, userA.password);
    check(A, '正确密码登录成功并返回 user 角色', r.status === 200 && r.json && r.json.data && r.json.data.token && r.json.data.user.role === 'user', `HTTP ${r.status} ${r.text.slice(0, 160)}`);
  }
  {
    let statuses = [];
    for (let i = 0; i < 10; i++) {
      const r = await loginRaw('reg_ratelimit', 'WrongPass1');
      statuses.push(r.status);
    }
    const eleventh = await loginRaw('reg_ratelimit', 'WrongPass1');
    check(A, '登录失败 10 次后第 11 次被限流（P1 限流）', statuses.every((s) => s === 401) && eleventh.status === 400 && /登录失败次数过多/.test(eleventh.text),
      `first10=${statuses.join(',')} 11th=HTTP ${eleventh.status} ${eleventh.text.slice(0, 120)}`);
  }
  {
    const r = await c.http(BASE, 'GET', '/api/auth/forgot-password?username=reg_no_such_user', {});
    check(A, '不存在的用户密保问题返回空列表（防枚举）', r.status === 200 && r.json && Array.isArray(r.json.data) && r.json.data.length === 0, `HTTP ${r.status} ${r.text.slice(0, 160)}`);
  }
  {
    const r = await c.http(BASE, 'POST', '/api/auth/verify-answer', { body: { username: 'reg_no_such_user', questionId: '1', answer: 'x' } });
    check(A, '不存在的用户校验密保返回统一提示（防枚举）', r.status === 400 && /密保问题或答案错误/.test(r.text), `HTTP ${r.status} ${r.text.slice(0, 160)}`);
  }
  let resetToken = null;
  {
    const q = await c.http(BASE, 'GET', '/api/auth/forgot-password?username=' + userA.username, {});
    const list = q.json && Array.isArray(q.json.data) ? q.json.data : [];
    check(A, '查询密保问题列表（不含答案）', q.status === 200 && list.length >= 1 && list[0].includes('REG_我的小学') && !list[0].includes('REG_答案'), `HTTP ${q.status} ${q.text.slice(0, 160)}`);
    const questionId = list.length ? list[0].split(':')[0] : '0';
    const wrong = await c.http(BASE, 'POST', '/api/auth/verify-answer', { body: { username: userA.username, questionId, answer: '错误答案' } });
    check(A, '密保答案错误返回 400 统一提示', wrong.status === 400 && /密保问题或答案错误/.test(wrong.text), `HTTP ${wrong.status} ${wrong.text.slice(0, 160)}`);
    const right = await c.http(BASE, 'POST', '/api/auth/verify-answer', { body: { username: userA.username, questionId, answer: 'REG_答案' } });
    resetToken = right.json && right.json.data;
    check(A, '密保答案正确签发 reset token（请求体参数）', right.status === 200 && typeof resetToken === 'string' && resetToken.split('.').length === 3, `HTTP ${right.status} ${right.text.slice(0, 120)}`);
  }
  if (resetToken) {
    await expectStatus(A, 'reset token 不能访问业务接口（P0-6 typ=reset 隔离）', 'GET', '/api/adopt/list', { token: resetToken }, [401, 403]);
    const me = await c.http(BASE, 'GET', '/api/auth/me', { token: resetToken });
    check(A, 'reset token 在 /api/auth/me 中不被识别为登录态', me.status === 200 && me.json && me.json.data === null, `HTTP ${me.status} ${me.text.slice(0, 160)}`);
    const accessAsReset = await c.http(BASE, 'POST', '/api/auth/reset-password', { body: { token: admin.token, newPassword: 'Reset1234' } });
    check(A, 'access token 不能用于 reset-password', accessAsReset.status === 400 && /重置链接无效/.test(accessAsReset.text), `HTTP ${accessAsReset.status} ${accessAsReset.text.slice(0, 160)}`);
    const reset = await c.http(BASE, 'POST', '/api/auth/reset-password', { body: { token: resetToken, newPassword: 'Reset1234' } });
    check(A, '使用 reset token 重置密码成功', reset.status === 200 && reset.json && reset.json.code === 200, `HTTP ${reset.status} ${reset.text.slice(0, 160)}`);
    const reuse = await c.http(BASE, 'POST', '/api/auth/reset-password', { body: { token: resetToken, newPassword: 'Reset5678' } });
    check(A, 'reset token 一次性消费，重复使用被拒绝（Q4）', reuse.status === 400 && /已失效/.test(reuse.text), `HTTP ${reuse.status} ${reuse.text.slice(0, 160)}`);
    const oldLogin = await loginRaw(userA.username, userA.password);
    check(A, '重置后旧密码登录失败', oldLogin.status === 401, `HTTP ${oldLogin.status} ${oldLogin.text.slice(0, 120)}`);
  }
  let userAToken = null;
  {
    const r = await loginRaw(userA.username, 'Reset1234');
    userAToken = r.json && r.json.data ? r.json.data.token : null;
    check(A, '重置后新密码登录成功', r.status === 200 && !!userAToken, `HTTP ${r.status} ${r.text.slice(0, 160)}`);
  }
  if (userAToken) {
    const wrongOld = await c.http(BASE, 'POST', '/api/auth/change-password', { token: userAToken, body: { oldPassword: 'WrongPass1', newPassword: 'Final1234' } });
    check(A, 'change-password 校验旧密码（P0-1）', wrongOld.status === 400 && /当前密码错误/.test(wrongOld.text), `HTTP ${wrongOld.status} ${wrongOld.text.slice(0, 160)}`);
    const okChange = await c.http(BASE, 'POST', '/api/auth/change-password', { token: userAToken, body: { oldPassword: 'Reset1234', newPassword: 'Final1234' } });
    check(A, 'change-password 使用登录态 userId 修改本人密码', okChange.status === 200 && okChange.json && okChange.json.code === 200, `HTTP ${okChange.status} ${okChange.text.slice(0, 160)}`);
    const oldLogin = await loginRaw(userA.username, 'Reset1234');
    const newLogin = await loginRaw(userA.username, 'Final1234');
    check(A, '改密后旧密码失效、新密码可登录', oldLogin.status === 401 && newLogin.status === 200, `old=HTTP ${oldLogin.status} new=HTTP ${newLogin.status}`);
    userAToken = newLogin.json && newLogin.json.data ? newLogin.json.data.token : userAToken;
  }
  {
    const r = await c.http(BASE, 'GET', '/api/adopt/list', { token: 'garbage.token.value' });
    check(A, '伪造/损坏 JWT 被拒绝', [401, 403].includes(r.status), `HTTP ${r.status} ${r.text.slice(0, 120)}`);
  }
  {
    const noAuth = await c.http(BASE, 'POST', '/api/auth/ws-ticket', {});
    check(A, 'ws-ticket 未登录被拒绝', [401, 403].includes(noAuth.status), `HTTP ${noAuth.status}`);
    const withAuth = await c.http(BASE, 'POST', '/api/auth/ws-ticket', { token: user.token });
    const ticket = withAuth.json && withAuth.json.data && withAuth.json.data.ticket;
    check(A, 'ws-ticket 已登录签发一次性票据（60s）', withAuth.status === 200 && !!ticket && withAuth.json.data.expiresIn === 60, `HTTP ${withAuth.status} ${withAuth.text.slice(0, 160)}`);
    const bad = await wsCheck('not-a-valid-ticket', 0);
    const badRejected = !bad.opened || (bad.closed && bad.closed.code === 1008);
    check(A, 'WebSocket 无效票据被拒绝（POLICY_VIOLATION 1008）', badRejected, JSON.stringify(bad));
    const good = ticket ? await wsCheck(ticket, 600) : { opened: false, closed: null };
    check(A, 'WebSocket 有效票据建连成功且票据一次性', good.opened === true && (good.closed === null || good.closed.code !== 1008), JSON.stringify(good));
    const replay = ticket ? await wsCheck(ticket, 0) : { opened: false, closed: null };
    const replayRejected = !replay.opened || (replay.closed && replay.closed.code === 1008);
    check(A, 'WebSocket 票据重放被拒绝', replayRejected, JSON.stringify(replay));
  }
  {
    const me = await c.http(BASE, 'GET', '/api/auth/me', { token: user.token });
    const d = me.json && me.json.data;
    check(A, '/api/auth/me 返回当前用户且不泄露密码哈希', me.status === 200 && d && d.username === 'user' && d.password === null, `HTTP ${me.status} ${me.text.slice(0, 160)}`);
  }

  // ================= B. 权限矩阵 / IDOR / 安全 =================
  const B = 'B 权限与安全';
  const adminOnly = [
    ['普通用户新增宠物被拒绝（P0-2）', 'POST', '/api/pet', { name: 'REG_HACK', categoryId: 1 }],
    ['普通用户修改宠物被拒绝（P0-2）', 'PUT', '/api/pet', { id: 1, name: 'REG_HACK' }],
    ['普通用户删除宠物被拒绝（P0-2）', 'DELETE', '/api/pet/1', undefined],
    ['普通用户新增分类被拒绝（P0-2）', 'POST', '/api/category', { name: 'REG_HACK' }],
    ['普通用户修改分类被拒绝（P0-2）', 'PUT', '/api/category/1', { name: 'REG_HACK' }],
    ['普通用户删除分类被拒绝（P0-2）', 'DELETE', '/api/category/1', undefined],
    ['普通用户查看领养记录被拒绝（P0-5）', 'GET', '/api/record/list', undefined],
    ['普通用户查看记录详情被拒绝（P0-5）', 'GET', '/api/record/1', undefined],
    ['普通用户新增回访被拒绝（P0-5）', 'POST', '/api/record/followup', { recordId: 1, content: 'REG_HACK' }],
    ['普通用户查看回访被拒绝（P0-5）', 'GET', '/api/record/followup/1', undefined],
    ['普通用户查看仪表盘被拒绝（P0-5）', 'GET', '/api/stats/dashboard', undefined],
    ['普通用户查看用户列表被拒绝', 'GET', '/api/users/list', undefined],
    ['普通用户删除用户被拒绝', 'POST', '/api/users/delete', { userId: 3 }],
    ['普通用户审核申请被拒绝', 'PUT', '/api/adopt/review', { id: 1, status: 'approved' }],
    ['普通用户删除申请被拒绝', 'DELETE', '/api/adopt/1', undefined],
    ['普通用户切换故事展示被拒绝', 'PUT', '/api/adoption-story/1/showcase?showcase=true', undefined],
    ['普通用户查看故事管理列表被拒绝', 'GET', '/api/adoption-story/admin-list', undefined],
    ['普通用户访问清理接口被拒绝', 'GET', '/api/admin/cleanup/stats', undefined],
    ['普通用户新增小常识被拒绝', 'POST', '/api/tip', { title: 'REG_HACK' }],
    ['普通用户修改领养须知被拒绝', 'PUT', '/api/guide', { title: 'REG_HACK' }],
    ['普通用户修改收容所信息被拒绝', 'PUT', '/api/shelter', { name: 'REG_HACK' }],
  ];
  for (const [name, method, p, body] of adminOnly) {
    await expectStatus(B, name, method, p, { token: user.token, body }, 403);
  }
  await expectStatus(B, '管理员查看用户列表', 'GET', '/api/users/list', { token: admin.token }, 200);
  await expectStatus(B, '管理员查看领养记录', 'GET', '/api/record/list', { token: admin.token }, 200);
  await expectStatus(B, '管理员查看仪表盘', 'GET', '/api/stats/dashboard', { token: admin.token }, 200);

  for (const p of ['/api/pet/list', '/api/category/list', '/api/stats/home', '/api/comment/list/1', '/api/guide', '/api/shelter', '/api/tip/list', '/api/adoption-story/list']) {
    await expectStatus(B, `游客可访问公开接口 ${p}`, 'GET', p, {}, 200);
  }
  await expectStatus(B, '游客访问收藏列表被拒绝', 'GET', '/api/favorite/list', {}, [401, 403]);
  await expectStatus(B, '游客访问通知列表被拒绝', 'GET', '/api/notification/list', {}, [401, 403]);
  await expectStatus(B, '游客上传头像被拒绝（上传需登录）', 'POST', '/api/upload/avatar', {}, [401, 403]);

  // Profile authStatus / role 防伪造（R1-01 / Q1）
  {
    const r = await register('reg_profile', 'Profile123');
    check(B, '注册 reg_profile', r.status === 200, `HTTP ${r.status} ${r.text.slice(0, 120)}`);
    const pLogin = await c.login(BASE, 'reg_profile', 'Profile123');
    const tok = pLogin.token;
    await c.http(BASE, 'PUT', '/api/profile', { token: tok, body: { nickname: 'REG_昵称', authStatus: 'verified', role: 'admin' } });
    const me1 = await c.http(BASE, 'GET', '/api/auth/me', { token: tok });
    const d1 = me1.json && me1.json.data;
    check(B, 'PUT /api/profile 不能伪造 authStatus/role（R1-01）', d1 && d1.authStatus === 'unauth' && d1.role === 'user', `me=${JSON.stringify(d1 && { authStatus: d1.authStatus, role: d1.role })}`);
    await c.http(BASE, 'PUT', '/api/profile', { token: tok, body: { realName: 'REG_张三', idCard: '110101199001011234' } });
    const me2 = await c.http(BASE, 'GET', '/api/auth/me', { token: tok });
    check(B, '提交实名信息后服务端计算 authStatus=verified', me2.json && me2.json.data && me2.json.data.authStatus === 'verified', `me=${me2.text.slice(0, 160)}`);
    await c.http(BASE, 'PUT', '/api/profile', { token: tok, body: { nickname: 'REG_只改昵称' } });
    const me3 = await c.http(BASE, 'GET', '/api/auth/me', { token: tok });
    check(B, '局部更新昵称保持已实名状态（Q1）', me3.json && me3.json.data && me3.json.data.authStatus === 'verified' && me3.json.data.nickname === 'REG_只改昵称', `me=${me3.text.slice(0, 160)}`);
    await c.http(BASE, 'PUT', '/api/profile', { token: tok, body: { realName: '', idCard: '' } });
    const me4 = await c.http(BASE, 'GET', '/api/auth/me', { token: tok });
    check(B, '显式清空实名信息后 authStatus=unauth', me4.json && me4.json.data && me4.json.data.authStatus === 'unauth', `me=${me4.text.slice(0, 160)}`);
  }

  // 评论 IDOR（P0-3）
  {
    const regB = await register(userB.username, userB.password);
    check(B, '注册 reg_user_b', regB.status === 200, `HTTP ${regB.status} ${regB.text.slice(0, 120)}`);
  }
  const userBLogin = await c.login(BASE, userB.username, userB.password);
  const userBToken = userBLogin.token;
  let regCommentId = null;
  {
    const add = await c.http(BASE, 'POST', '/api/comment', { token: user.token, body: { petId: 1, content: 'REG_原始评论' } });
    regCommentId = add.json && add.json.data;
    check(B, '普通用户发表评论', add.status === 200 && !!regCommentId, `HTTP ${add.status} ${add.text.slice(0, 120)}`);
  }
  if (regCommentId) {
    await expectStatus(B, '他人修改评论被拒绝（P0-3）', 'PUT', '/api/comment/' + regCommentId, { token: userBToken, body: { content: 'REG_越权修改' } }, 403);
    await expectStatus(B, '他人删除评论被拒绝（P0-3）', 'DELETE', '/api/comment/' + regCommentId, { token: userBToken }, 403);
    const upd = await c.http(BASE, 'PUT', '/api/comment/' + regCommentId, {
      token: user.token,
      body: { content: 'REG_更新后的评论', petId: 999, status: 'hidden', userId: 1 },
    });
    const row = dbOne(`SELECT pet_id, status, content FROM pet_comment WHERE id=${regCommentId}`);
    check(B, '评论作者更新只允许修改 content（P0-3）', upd.status === 200 && row && row[0] === '1' && row[1] === 'active' && row[2] === 'REG_更新后的评论',
      `HTTP ${upd.status} row=${row ? row.join('|') : 'null'}`);
    const del = await c.http(BASE, 'DELETE', '/api/comment/' + regCommentId, { token: user.token });
    const gone = dbOne(`SELECT COUNT(*) FROM pet_comment WHERE id=${regCommentId}`);
    check(B, '评论作者删除自己的评论', del.status === 200 && gone && gone[0] === '0', `HTTP ${del.status} count=${gone && gone[0]}`);
  }

  // 夹具宠物（需要管理员 token）
  const petIdor = await createPet(admin.token, 'REG_PET_IDOR');
  const pet1 = await createPet(admin.token, 'REG_PET_1');
  const pet2 = await createPet(admin.token, 'REG_PET_2');
  const pet3 = await createPet(admin.token, 'REG_PET_3');
  const petOffline = await createPet(admin.token, 'REG_PET_OFFLINE', { status: 'offline' });
  const petAdopted = await createPet(admin.token, 'REG_PET_ADOPTED', { status: 'adopted' });
  const petReject = await createPet(admin.token, 'REG_PET_REJECT');
  const petCascade = await createPet(admin.token, 'REG_PET_CASCADE');
  const catDisabledRes = await c.http(BASE, 'POST', '/api/category', { token: admin.token, body: { name: 'REG_禁用分类', status: 'disabled', sort: 99 } });
  const catDisabled = catDisabledRes.json && catDisabledRes.json.data;
  const petDisabled = await createPet(admin.token, 'REG_禁用宠物', { categoryId: catDisabled });

  // 申请详情 IDOR（P0-4）
  {
    const apply = await c.http(BASE, 'POST', '/api/adopt/apply', { token: user.token, body: { petId: petIdor, phone: '13800138000', address: 'REG_地址' } });
    check(B, '用户提交申请用于详情 IDOR 验证', apply.status === 200, `HTTP ${apply.status} ${apply.text.slice(0, 120)}`);
    const appRow = dbOne(`SELECT id, status, contact_phone, contact_address FROM adopt_application WHERE pet_id=${petIdor} ORDER BY id DESC LIMIT 1`);
    const appId = appRow && Number(appRow[0]);
    check(B, '申请联系方式快照落库（B2）', appRow && appRow[2] === '13800138000' && appRow[3] === 'REG_地址', `row=${appRow ? appRow.join('|') : 'null'}`);
    await expectStatus(B, '他人查看申请详情被拒绝（P0-4）', 'GET', '/api/adopt/' + appId, { token: userBToken }, 403);
    await expectStatus(B, '申请人查看自己的申请详情', 'GET', '/api/adopt/' + appId, { token: user.token }, 200);
    await expectStatus(B, '管理员查看申请详情', 'GET', '/api/adopt/' + appId, { token: admin.token }, 200);
    const listB = await c.http(BASE, 'GET', '/api/adopt/list?page=1&size=100', { token: userBToken });
    const recs = listB.json && listB.json.data && listB.json.data.records ? listB.json.data.records : [];
    check(B, '普通用户申请列表只包含本人申请', listB.status === 200 && !recs.some((x) => x.id === appId), `count=${recs.length} hasApp=${recs.some((x) => x.id === appId)}`);
  }

  // 静态资源 404 / 分页上限 / CORS / 异常脱敏 / 禁用分类过滤
  {
    const r = await c.http(BASE, 'GET', '/profile/avatar/nope.png', {});
    check(B, '缺失静态资源返回 404 而非 500（D1/N9）', r.status === 404 && /资源不存在/.test(r.text), `HTTP ${r.status} ${r.text.slice(0, 120)}`);
  }
  {
    const big = await c.http(BASE, 'GET', '/api/pet/list?page=1&size=1000', {});
    const zero = await c.http(BASE, 'GET', '/api/pet/list?page=0&size=0', {});
    check(B, '分页参数上限保护 size<=100 / page>=1（R1-08）', big.status === 200 && big.json.data.size === 100 && zero.status === 200 && zero.json.data.size === 1 && zero.json.data.current === 1,
      `big=${big.json && big.json.data && big.json.data.size} zero=${zero.json && zero.json.data && zero.json.data.size}/${zero.json && zero.json.data && zero.json.data.current}`);
  }
  {
    const evil = await c.http(BASE, 'OPTIONS', '/api/pet/list', { headers: { Origin: 'http://evil.example', 'Access-Control-Request-Method': 'GET' } });
    const good = await c.http(BASE, 'OPTIONS', '/api/pet/list', { headers: { Origin: 'http://localhost:3001', 'Access-Control-Request-Method': 'GET' } });
    const evilAcao = evil.headers.get('access-control-allow-origin');
    const goodAcao = good.headers.get('access-control-allow-origin');
    check(B, 'CORS 拒绝未授权来源、放行 localhost:3001', (evil.status === 403 || !evilAcao || evilAcao !== 'http://evil.example') && goodAcao === 'http://localhost:3001',
      `evil=HTTP ${evil.status} acao=${evilAcao}; good=HTTP ${good.status} acao=${goodAcao}`);
  }
  {
    const r = await c.http(BASE, 'GET', '/api/pet/abc', { token: user.token });
    const noLeak = !/java\.|Exception|SQL|at com\./i.test(r.text);
    check(B, '未预期异常返回 500 通用文案，不泄露堆栈/SQL（R1-06）', r.status === 500 && /服务器内部错误/.test(r.text) && noLeak, `HTTP ${r.status} ${r.text.slice(0, 160)}`);
  }
  {
    const r = await c.http(BASE, 'GET', '/api/pet/list?categoryId=' + catDisabled, {});
    const kw = await c.http(BASE, 'GET', '/api/pet/list?keyword=' + encodeURIComponent('REG_禁用宠物') + '&size=100', {});
    const all = await c.http(BASE, 'GET', '/api/pet/list?size=100', {});
    const kwRecs = kw.json && kw.json.data ? kw.json.data.records : [];
    const allRecs = all.json && all.json.data ? all.json.data.records : [];
    check(B, '禁用分类下宠物前台不可见（R1-05）',
      r.status === 200 && r.json.data.total === 0 && !kwRecs.some((p) => p.id === petDisabled) && !allRecs.some((p) => p.id === petDisabled),
      `byCat total=${r.json && r.json.data && r.json.data.total} kwHit=${kwRecs.some((p) => p.id === petDisabled)} allHit=${allRecs.some((p) => p.id === petDisabled)}`);
  }
  {
    const adminList = await c.http(BASE, 'GET', '/api/pet/list?categoryId=' + catDisabled + '&includeDisabled=true', { token: admin.token });
    const adminAll = await c.http(BASE, 'GET', '/api/pet/list?includeDisabled=true&size=100', { token: admin.token });
    const adminKw = await c.http(BASE, 'GET', '/api/pet/list?includeDisabled=true&keyword=' + encodeURIComponent('REG_禁用宠物'), { token: admin.token });
    const userList = await c.http(BASE, 'GET', '/api/pet/list?categoryId=' + catDisabled + '&includeDisabled=true', { token: user.token });
    const guestList = await c.http(BASE, 'GET', '/api/pet/list?categoryId=' + catDisabled + '&includeDisabled=true', {});
    const adminRecs = adminList.json && adminList.json.data ? adminList.json.data.records : [];
    const adminAllRecs = adminAll.json && adminAll.json.data ? adminAll.json.data.records : [];
    const adminKwRecs = adminKw.json && adminKw.json.data ? adminKw.json.data.records : [];
    check(B, '管理员 includeDisabled=true 可检索禁用分类下宠物（Q3）',
      adminList.status === 200 && adminRecs.some((p) => p.id === petDisabled) && adminAllRecs.some((p) => p.id === petDisabled) && adminKwRecs.some((p) => p.id === petDisabled),
      `byCat=${adminRecs.length} all=${adminAllRecs.length} kw=${adminKwRecs.length}`);
    check(B, '非管理员传 includeDisabled=true 不生效（Q3）',
      userList.status === 200 && userList.json.data.total === 0 && guestList.status === 200 && guestList.json.data.total === 0,
      `userTotal=${userList.json && userList.json.data && userList.json.data.total} guestTotal=${guestList.json && guestList.json.data && guestList.json.data.total}`);
    const cat2Res = await c.http(BASE, 'POST', '/api/category', { token: admin.token, body: { name: 'REG_禁用分类2', status: 'disabled', sort: 101 } });
    const cat2 = cat2Res.json && cat2Res.json.data;
    const pet2 = await createPet(admin.token, 'REG_禁用宠物2', { categoryId: cat2 });
    const beforeMove = await c.http(BASE, 'GET', '/api/pet/list?keyword=' + encodeURIComponent('REG_禁用宠物2'), {});
    const move = await c.http(BASE, 'PUT', '/api/pet', { token: admin.token, body: { id: pet2, categoryId: 1 } });
    const afterMove = await c.http(BASE, 'GET', '/api/pet/list?keyword=' + encodeURIComponent('REG_禁用宠物2'), {});
    const delCat2 = await c.http(BASE, 'DELETE', '/api/category/' + cat2, { token: admin.token });
    const afterRecs = afterMove.json && afterMove.json.data ? afterMove.json.data.records : [];
    check(B, '管理员可将禁用分类下宠物迁移回启用分类（Q3）',
      cat2Res.status === 200 && beforeMove.status === 200 && beforeMove.json.data.total === 0 && move.status === 200 && afterRecs.some((p) => p.id === pet2) && delCat2.status === 200,
      `before=${beforeMove.json && beforeMove.json.data && beforeMove.json.data.total} move=${move.status} after=${afterRecs.length} delCat=${delCat2.status}`);
  }

  // ================= C. 状态机 / 业务 / 约束 =================
  const C = 'C 状态机与约束';
  await expectBodyCode(C, '管理员不能提交领养申请', 'POST', '/api/adopt/apply', { token: admin.token, body: { petId: pet1 } }, 400, '管理员不能提交领养申请');
  await expectBodyCode(C, 'offline 宠物不可申请（Phase 1-B）', 'POST', '/api/adopt/apply', { token: user.token, body: { petId: petOffline } }, 409);
  await expectBodyCode(C, 'adopted 宠物不可申请', 'POST', '/api/adopt/apply', { token: user.token, body: { petId: petAdopted } }, 409);

  let app1 = null;
  {
    const r = await c.http(BASE, 'POST', '/api/adopt/apply', { token: user.token, body: { petId: pet1, phone: '13800138001', address: 'REG_地址1' } });
    const petRow = dbOne(`SELECT status FROM pet_info WHERE id=${pet1}`);
    const appRow = dbOne(`SELECT id, status FROM adopt_application WHERE pet_id=${pet1} ORDER BY id DESC LIMIT 1`);
    const ev = dbOne(`SELECT COUNT(*) FROM adopt_event WHERE pet_id=${pet1} AND event_type='APPLIED'`);
    app1 = appRow && Number(appRow[0]);
    check(C, 'available 宠物申请成功并条件占用 adopting', r.status === 200 && petRow && petRow[0] === 'adopting' && appRow && appRow[1] === 'pending' && ev && Number(ev[0]) >= 1,
      `HTTP ${r.status} pet=${petRow && petRow[0]} app=${appRow && appRow.join('|')} event=${ev && ev[0]}`);
  }
  {
    const r = await c.http(BASE, 'POST', '/api/adopt/apply', { token: userBToken, body: { petId: pet1, phone: '13800138002', address: 'REG_地址2' } });
    const pending = dbOne(`SELECT COUNT(*) FROM adopt_application WHERE pet_id=${pet1} AND status='pending'`);
    check(C, '同一宠物已有 pending 时其他用户申请返回 409', r.status === 409 && pending && pending[0] === '1', `HTTP ${r.status} pending=${pending && pending[0]} ${r.text.slice(0, 120)}`);
  }
  {
    await expectBodyCode(C, '审核状态白名单：非法状态返回 400', 'PUT', '/api/adopt/review', { token: admin.token, body: { id: app1, status: 'foo' } }, 400);
    await expectBodyCode(C, '拒绝必须填写拒绝原因（B5）', 'PUT', '/api/adopt/review', { token: admin.token, body: { id: app1, status: 'rejected' } }, 400);
    await expectBodyCode(C, '审核缺少 id 返回 400', 'PUT', '/api/adopt/review', { token: admin.token, body: { status: 'approved' } }, 400);
  }
  {
    const r = await c.http(BASE, 'PUT', '/api/adopt/review', { token: admin.token, body: { id: app1, status: 'approved' } });
    const appRow = dbOne(`SELECT status FROM adopt_application WHERE id=${app1}`);
    const petRow = dbOne(`SELECT status FROM pet_info WHERE id=${pet1}`);
    const rec = dbOne(`SELECT COUNT(*) FROM adopt_record WHERE application_id=${app1}`);
    const ev = dbOne(`SELECT COUNT(*) FROM adopt_event WHERE application_id=${app1} AND event_type='APPROVED'`);
    check(C, '审核通过：申请 approved、宠物 adopted、生成 1 条记录与事件', r.status === 200 && appRow && appRow[0] === 'approved' && petRow && petRow[0] === 'adopted' && rec && rec[0] === '1' && ev && ev[0] === '1',
      `HTTP ${r.status} app=${appRow && appRow[0]} pet=${petRow && petRow[0]} rec=${rec && rec[0]} ev=${ev && ev[0]}`);
    const again = await c.http(BASE, 'PUT', '/api/adopt/review', { token: admin.token, body: { id: app1, status: 'approved' } });
    const recAfter = dbOne(`SELECT COUNT(*) FROM adopt_record WHERE application_id=${app1}`);
    check(C, '重复审核返回 409 且记录数仍为 1', again.status === 409 && recAfter && recAfter[0] === '1', `HTTP ${again.status} rec=${recAfter && recAfter[0]}`);
    const del = await c.http(BASE, 'DELETE', '/api/adopt/' + app1, { token: admin.token });
    check(C, '已通过申请禁止直接删除（409）', del.status === 409, `HTTP ${del.status} ${del.text.slice(0, 120)}`);
  }
  {
    const apply = await c.http(BASE, 'POST', '/api/adopt/apply', { token: user.token, body: { petId: petReject } });
    const appId = dbOne(`SELECT id FROM adopt_application WHERE pet_id=${petReject} ORDER BY id DESC LIMIT 1`)[0];
    const noReason = await c.http(BASE, 'PUT', '/api/adopt/review', { token: admin.token, body: { id: Number(appId), status: 'rejected', rejectReason: '   ' } });
    const rej = await c.http(BASE, 'PUT', '/api/adopt/review', { token: admin.token, body: { id: Number(appId), status: 'rejected', rejectReason: 'REG_不符合条件' } });
    const appRow = dbOne(`SELECT status, reject_reason FROM adopt_application WHERE id=${appId}`);
    const petRow = dbOne(`SELECT status FROM pet_info WHERE id=${petReject}`);
    const rec = dbOne(`SELECT COUNT(*) FROM adopt_record WHERE application_id=${appId}`);
    const ev = dbOne(`SELECT COUNT(*) FROM adopt_event WHERE application_id=${appId} AND event_type='REJECTED'`);
    check(C, '审核拒绝：必须原因、宠物恢复 available、不生成记录',
      apply.status === 200 && noReason.status === 400 && rej.status === 200 && appRow && appRow[0] === 'rejected' && petRow && petRow[0] === 'available' && rec && rec[0] === '0' && ev && ev[0] === '1',
      `apply=${apply.status} noReason=${noReason.status} rej=${rej.status} app=${appRow && appRow.join('|')} pet=${petRow && petRow[0]} rec=${rec && rec[0]} ev=${ev && ev[0]}`);
  }
  {
    const apply = await c.http(BASE, 'POST', '/api/adopt/apply', { token: user.token, body: { petId: pet2 } });
    const appId = Number(dbOne(`SELECT id FROM adopt_application WHERE pet_id=${pet2} ORDER BY id DESC LIMIT 1`)[0]);
    const otherCancel = await c.http(BASE, 'PUT', '/api/adopt/cancel/' + appId, { token: userBToken });
    const cancel = await c.http(BASE, 'PUT', '/api/adopt/cancel/' + appId, { token: user.token });
    const appRow = dbOne(`SELECT status FROM adopt_application WHERE id=${appId}`);
    const petRow = dbOne(`SELECT status FROM pet_info WHERE id=${pet2}`);
    const ev = dbOne(`SELECT COUNT(*) FROM adopt_event WHERE application_id=${appId} AND event_type='CANCELLED'`);
    const cancelAgain = await c.http(BASE, 'PUT', '/api/adopt/cancel/' + appId, { token: user.token });
    const reviewCancelled = await c.http(BASE, 'PUT', '/api/adopt/review', { token: admin.token, body: { id: appId, status: 'approved' } });
    check(C, '用户取消：独立 cancelled 状态、释放宠物、不可重复取消/审核',
      apply.status === 200 && otherCancel.status === 403 && cancel.status === 200 && appRow && appRow[0] === 'cancelled' && petRow && petRow[0] === 'available' && ev && ev[0] === '1' && cancelAgain.status === 409 && reviewCancelled.status === 409,
      `other=${otherCancel.status} cancel=${cancel.status} app=${appRow && appRow[0]} pet=${petRow && petRow[0]} ev=${ev && ev[0]} again=${cancelAgain.status} review=${reviewCancelled.status}`);
  }
  {
    const apply = await c.http(BASE, 'POST', '/api/adopt/apply', { token: user.token, body: { petId: pet3 } });
    const appId = Number(dbOne(`SELECT id FROM adopt_application WHERE pet_id=${pet3} ORDER BY id DESC LIMIT 1`)[0]);
    const del = await c.http(BASE, 'DELETE', '/api/adopt/' + appId, { token: admin.token });
    const appCnt = dbOne(`SELECT COUNT(*) FROM adopt_application WHERE id=${appId}`);
    const petRow = dbOne(`SELECT status FROM pet_info WHERE id=${pet3}`);
    const ev = dbOne(`SELECT COUNT(*) FROM adopt_event WHERE application_id=${appId} AND event_type='DELETED'`);
    check(C, '删除待审核申请恢复宠物并写 DELETED 事件', apply.status === 200 && del.status === 200 && appCnt && appCnt[0] === '0' && petRow && petRow[0] === 'available' && ev && ev[0] === '1',
      `del=${del.status} app=${appCnt && appCnt[0]} pet=${petRow && petRow[0]} ev=${ev && ev[0]}`);
  }
  {
    const delUsed = await c.http(BASE, 'DELETE', '/api/category/1', { token: admin.token });
    const delDisabled = await c.http(BASE, 'DELETE', '/api/category/' + catDisabled, { token: admin.token });
    const emptyCat = await c.http(BASE, 'POST', '/api/category', { token: admin.token, body: { name: 'REG_空分类', status: 'active', sort: 100 } });
    const emptyId = emptyCat.json && emptyCat.json.data;
    const delEmpty = await c.http(BASE, 'DELETE', '/api/category/' + emptyId, { token: admin.token });
    check(C, '分类删除保护：有宠物 409、空分类可删除（Phase 1-C）',
      delUsed.status === 409 && delDisabled.status === 409 && emptyCat.status === 200 && delEmpty.status === 200,
      `used=${delUsed.status} disabled=${delDisabled.status} empty=${delEmpty.status}`);
  }
  {
    const noRecord = await c.http(BASE, 'POST', '/api/record/followup', { token: admin.token, body: {} });
    const blank = await c.http(BASE, 'POST', '/api/record/followup', { token: admin.token, body: { recordId: 1, content: '   ' } });
    const missing = await c.http(BASE, 'POST', '/api/record/followup', { token: admin.token, body: { recordId: 999999, content: 'REG_回访' } });
    const ok = await c.http(BASE, 'POST', '/api/record/followup', { token: admin.token, body: { recordId: 1, content: 'REG_回访内容' } });
    const statusRow = dbOne(`SELECT followup_status FROM adopt_record WHERE id=1`);
    const dup = await c.http(BASE, 'POST', '/api/record/followup', { token: admin.token, body: { recordId: 1, content: 'REG_重复回访' } });
    check(C, '回访校验：缺参数 400 / 空内容 400 / 记录不存在 404 / 30 天内重复 409',
      noRecord.status === 400 && blank.status === 400 && missing.status === 404 && ok.status === 200 && statusRow && statusRow[0] === 'done' && dup.status === 409,
      `noRecord=${noRecord.status} blank=${blank.status} missing=${missing.status} ok=${ok.status} status=${statusRow && statusRow[0]} dup=${dup.status}`);
  }
  {
    // 删除宠物级联
    const fav = await c.http(BASE, 'POST', '/api/favorite/' + petCascade, { token: user.token });
    const com = await c.http(BASE, 'POST', '/api/comment', { token: user.token, body: { petId: petCascade, content: 'REG_级联评论' } });
    const apply = await c.http(BASE, 'POST', '/api/adopt/apply', { token: user.token, body: { petId: petCascade } });
    const del = await c.http(BASE, 'DELETE', '/api/pet/' + petCascade, { token: admin.token });
    const left = dbOne(`SELECT (SELECT COUNT(*) FROM pet_comment WHERE pet_id=${petCascade}) + (SELECT COUNT(*) FROM pet_favorite WHERE pet_id=${petCascade}) + (SELECT COUNT(*) FROM adopt_application WHERE pet_id=${petCascade})`);
    check(C, '删除宠物级联清理评论/收藏/申请（R1-10 / Phase 1-C）',
      fav.status === 200 && com.status === 200 && apply.status === 200 && del.status === 200 && left && left[0] === '0',
      `fav=${fav.status} com=${com.status} apply=${apply.status} del=${del.status} left=${left && left[0]}`);
  }
  {
    // 删除用户级联 + 释放待审核申请的宠物
    const reg = await register('reg_user_c', 'UserC1234');
    const cLogin = await c.login(BASE, 'reg_user_c', 'UserC1234');
    const tok = cLogin.token;
    const userId = cLogin.user.id;
    const petC = await createPet(admin.token, 'REG_PET_USERC');
    await c.http(BASE, 'POST', '/api/comment', { token: tok, body: { petId: 1, content: 'REG_用户级联评论' } });
    await c.http(BASE, 'POST', '/api/favorite/' + petC, { token: tok });
    const apply = await c.http(BASE, 'POST', '/api/adopt/apply', { token: tok, body: { petId: petC } });
    const del = await c.http(BASE, 'POST', '/api/users/delete', { token: admin.token, body: { userId } });
    const left = dbOne(`SELECT (SELECT COUNT(*) FROM pet_comment WHERE user_id=${userId}) + (SELECT COUNT(*) FROM pet_favorite WHERE user_id=${userId}) + (SELECT COUNT(*) FROM adopt_application WHERE user_id=${userId}) + (SELECT COUNT(*) FROM users WHERE id=${userId} AND deleted=0)`);
    const softDel = dbOne(`SELECT deleted FROM users WHERE id=${userId}`);
    const petRow = dbOne(`SELECT status FROM pet_info WHERE id=${petC}`);
    check(C, '删除用户级联清理评论/收藏/申请并释放宠物（Phase 1-C）',
      reg.status === 200 && apply.status === 200 && del.status === 200 && left && left[0] === '0' && softDel && softDel[0] === '1' && petRow && petRow[0] === 'available',
      `reg=${reg.status} apply=${apply.status} del=${del.status} left=${left && left[0]} deleted=${softDel && softDel[0]} pet=${petRow && petRow[0]}`);
  }
  {
    // 上传格式校验（登录后非法扩展名返回业务码 400）
    const form = new FormData();
    form.append('file', new Blob(['REG not an image'], { type: 'text/plain' }), 'reg.txt');
    const r = await c.http(BASE, 'POST', '/api/upload/avatar', { token: user.token, rawBody: form });
    check(C, '上传非法格式被拒绝（业务码 400）', r.status === 200 && r.json && r.json.code === 400 && /不支持的文件格式/.test(r.json.message || ''), `HTTP ${r.status} ${r.text.slice(0, 160)}`);
  }

  // ---------- 汇总 ----------
  const passed = results.filter((r) => r.pass).length;
  const failed = results.length - passed;
  const summary = {
    time: new Date().toISOString(),
    base: BASE,
    db: DB,
    total: results.length,
    passed,
    failed,
    results,
  };
  fs.writeFileSync(path.join(RESULTS_DIR, 'regression-results.json'), JSON.stringify(summary, null, 2), 'utf8');
  console.log(`\nSUMMARY total=${results.length} passed=${passed} failed=${failed}`);
  process.exit(failed === 0 ? 0 : 1);
})().catch((e) => {
  console.error('REGRESSION_CRASH', e);
  process.exit(2);
});
