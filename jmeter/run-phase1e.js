'use strict';

/**
 * Phase 1-E：JMeter 8 组并发实验编排脚本（数据准备 → JMeter 执行 → JTL 统计 → DB 一致性断言）。
 *
 * 运行前提：
 *   - 新版本后端运行在 8081，连接 claw_pet_perf（从演示库备份克隆），
 *     JWT_SECRET 与 ~/.capy/work/phase1e/jwt-secret.txt 一致，
 *     ADOPT_TIMEOUT_DAYS=1、ADOPT_TIMEOUT_CRON=0/5 * * * * ?（用于场景 7 超时释放）。
 *   - 旧基线（old\petproject 的 jar）运行在 8082，连接 claw_pet_before（同一 JWT_SECRET）。
 *   - Redis 127.0.0.1:6379 已启动。
 *   - 演示库备份文件 ~/.capy/work/claw_pet-before-phase1e.sql 存在。
 *
 * 用法：node jmeter/run-phase1e.js
 * 输出：~/.capy/work/phase1e/results/phase1e-summary.json、各场景 JTL、JMeter 日志
 */

const fs = require('fs');
const path = require('path');
const { spawnSync } = require('child_process');
const c = require('./lib/common');

const NEW_DB = 'claw_pet_perf';
const OLD_DB = 'claw_pet_before';
const DEMO_DB = 'claw_pet';
const NEW_PORT = 8081;
const OLD_PORT = 8082;
const BACKUP = path.join(c.WORK_ROOT, '..', 'claw_pet-before-phase1e.sql');
const DATA_DIR = path.join(c.WORK_ROOT, 'data');
const RESULTS_DIR = path.join(c.WORK_ROOT, 'results');
const PLANS_DIR = path.join(__dirname, 'plans');

const checks = [];
const scenarios = {};

function addCheck(scenario, name, pass, detail) {
  checks.push({ scenario, name, pass: !!pass, detail: detail || '' });
  console.log(`${pass ? 'PASS' : 'FAIL'} [${scenario}] ${name}${pass ? '' : ' :: ' + detail}`);
}

function resetDb(db, sqlFile) {
  c.mysql('mysql', `DROP DATABASE IF EXISTS ${db}; CREATE DATABASE ${db} CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;`);
  c.mysql(db, 'source ' + sqlFile.replace(/\\/g, '/'));
}

function stripPhase1bc(db) {
  const q = (sql) => c.mysql(db, sql);
  const count = (sql) => Number(q(sql)[0][0]);
  if (count(`SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema='${db}' AND table_name='adopt_application' AND index_name='uk_active_pet'`) > 0) {
    q('ALTER TABLE adopt_application DROP INDEX uk_active_pet');
  }
  if (count(`SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='${db}' AND table_name='adopt_application' AND column_name='active_pet_id'`) > 0) {
    q('ALTER TABLE adopt_application DROP COLUMN active_pet_id');
  }
  if (count(`SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema='${db}' AND table_name='adopt_record' AND index_name='uk_record_application'`) > 0) {
    q('ALTER TABLE adopt_record DROP INDEX uk_record_application');
  }
  q('DROP TABLE IF EXISTS adopt_event');
}

function flushRedis() {
  spawnSync(c.REDIS_CLI, ['-h', '127.0.0.1', '-p', '6379', 'FLUSHALL'], { encoding: 'utf8' });
}

function insertUsers(db, prefix, count) {
  const values = [];
  for (let i = 1; i <= count; i++) {
    const username = `${prefix}${String(i).padStart(4, '0')}`;
    values.push(`('${username}','perf','${username}','user','unauth')`);
  }
  for (let i = 0; i < values.length; i += 200) {
    c.mysql(db, `INSERT INTO users (username, password, nickname, role, auth_status) VALUES ${values.slice(i, i + 200).join(',')}`);
  }
  const rows = c.mysql(db, `SELECT id, username FROM users WHERE username LIKE '${prefix}%' ORDER BY username`);
  return rows.map((r) => ({ id: Number(r[0]), username: r[1] }));
}

function insertPet(db, name, status = 'available', categoryId = 1) {
  return Number(c.mysqlValue(db, `INSERT INTO pet_info (name, category_id, breed, age, gender, weight, health_status, vaccine_status, description, status) VALUES (${c.sqlStr(name)}, ${categoryId}, '中华田园猫', '1岁', 'male', '3kg', 'healthy', 'vaccinated', 'perf-test-pet', ${c.sqlStr(status)}); SELECT LAST_INSERT_ID();`));
}

function insertPendingApp(db, petId, userId, opts = {}) {
  const createdExpr = opts.createdExpr || 'NOW()';
  const appId = Number(c.mysqlValue(db, `INSERT INTO adopt_application (pet_id, user_id, status, reason, contact_phone, contact_address, created_at, updated_at) VALUES (${petId}, ${userId}, 'pending', 'perf', '13800138000', 'perf-address', ${createdExpr}, ${createdExpr}); SELECT LAST_INSERT_ID();`));
  if (opts.withEvent) {
    c.mysql(db, `INSERT INTO adopt_event (application_id, pet_id, user_id, event_type, from_status, to_status, operator_id, note) VALUES (${appId}, ${petId}, ${userId}, 'APPLIED', 'available', 'adopting', ${userId}, 'perf-prepare')`);
  }
  return appId;
}

function writeCsv(name, header, rows) {
  fs.mkdirSync(DATA_DIR, { recursive: true });
  const file = path.join(DATA_DIR, name);
  fs.writeFileSync(file, [header, ...rows].join('\n') + '\n', 'utf8');
  return file;
}

function parseCsvRecords(text) {
  const records = [];
  let field = '';
  let record = [];
  let inQ = false;
  for (let i = 0; i < text.length; i++) {
    const ch = text[i];
    if (inQ) {
      if (ch === '"') {
        if (text[i + 1] === '"') { field += '"'; i++; } else { inQ = false; }
      } else {
        field += ch;
      }
    } else if (ch === '"') {
      inQ = true;
    } else if (ch === ',') {
      record.push(field);
      field = '';
    } else if (ch === '\r') {
      // ignore CR
    } else if (ch === '\n') {
      record.push(field);
      records.push(record);
      record = [];
      field = '';
    } else {
      field += ch;
    }
  }
  if (field.length > 0 || record.length > 0) {
    record.push(field);
    records.push(record);
  }
  return records.filter((r) => r.length > 1 || (r[0] && r[0].trim().length > 0));
}

function readJtl(jtlFile) {
  const text = fs.readFileSync(jtlFile, 'utf8');
  const records = parseCsvRecords(text);
  const header = records[0].map((h) => h.replace(/^"|"$/g, '').trim());
  const rows = records.slice(1).map((cols) => {
    const obj = {};
    header.forEach((h, i) => { obj[h] = cols[i] === undefined ? '' : cols[i]; });
    return obj;
  });
  return { header, rows };
}

function percentile(sorted, p) {
  if (sorted.length === 0) return 0;
  const idx = Math.min(sorted.length - 1, Math.max(0, Math.ceil((p / 100) * sorted.length) - 1));
  return sorted[idx];
}

function round1(n) {
  return Math.round(n * 10) / 10;
}

function analyzeJtl(jtlFile, mainLabel) {
  const parsed = readJtl(jtlFile);
  const header = parsed.header;
  const rows = mainLabel ? parsed.rows.filter((r) => r.label === mainLabel) : parsed.rows;
  const warmupSamples = parsed.rows.length - rows.length;
  const byCode = {};
  const elapsed = [];
  let tsMin = Infinity;
  let tsMax = -Infinity;
  const winners = [];
  const sampleCols = header.filter((h) => !['timeStamp', 'elapsed', 'label', 'responseCode', 'responseMessage', 'threadName', 'dataType', 'success', 'failureMessage', 'bytes', 'sentBytes', 'grpThreads', 'allThreads', 'URL', 'Latency', 'IdleTime', 'Connect'].includes(h));
  for (const row of rows) {
    const code = row.responseCode || 'unknown';
    byCode[code] = (byCode[code] || 0) + 1;
    const el = Number(row.elapsed) || 0;
    elapsed.push(el);
    const ts = Number(row.timeStamp) || 0;
    if (ts < tsMin) tsMin = ts;
    if (ts + el > tsMax) tsMax = ts + el;
    if (code === '200') {
      const extra = {};
      for (const col of sampleCols) extra[col] = row[col];
      winners.push(extra);
    }
  }
  const sorted = elapsed.slice().sort((a, b) => a - b);
  const durationMs = Math.max(1, tsMax - tsMin);
  const sum = elapsed.reduce((a, b) => a + b, 0);
  return {
    samples: rows.length,
    warmupSamples,
    byCode,
    successTrue: rows.filter((r) => r.success === 'true').length,
    assertionFailures: rows.filter((r) => r.success !== 'true').length,
    elapsedMs: {
      min: sorted[0] || 0,
      avg: round1(sum / Math.max(1, elapsed.length)),
      p50: percentile(sorted, 50),
      p90: percentile(sorted, 90),
      p95: percentile(sorted, 95),
      p99: percentile(sorted, 99),
      max: sorted[sorted.length - 1] || 0,
    },
    durationMs,
    throughput: round1(rows.length / (durationMs / 1000)),
    winners,
    sampleColumns: sampleCols,
  };
}

function runScenario(name, { plan, threads, sync, csv, port = NEW_PORT, expectedCodes = '200,409', sampleVars = 'userId,petId', heap, ramp = 0, mainLabel }) {
  const jtl = path.join(RESULTS_DIR, `${name}.jtl`);
  const log = path.join(RESULTS_DIR, `${name}.jmeter.log`);
  fs.mkdirSync(RESULTS_DIR, { recursive: true });
  fs.rmSync(jtl, { force: true });
  const args = [
    '-n', '-t', path.join(PLANS_DIR, plan), '-l', jtl, '-j', log,
    '-Jhost=127.0.0.1', `-Jport=${port}`, `-Jthreads=${threads}`, `-Jsync=${sync}`, `-Jramp=${ramp}`,
    `-Jcsv=${csv}`, `-JexpectedCodes=${expectedCodes}`, `-Jsample_variables=${sampleVars}`,
  ];
  const startedAt = Date.now();
  const res = c.runJmeter(args, {
    heap: heap || (threads >= 500 ? '-Xms1g -Xmx3g' : '-Xms512m -Xmx1g'),
    timeout: 180000,
  });
  const wallMs = Date.now() - startedAt;
  if (!fs.existsSync(jtl)) {
    const err = (res.stderr || '') + (res.stdout || '');
    throw new Error(`JMeter failed for ${name}: exit=${res.status} ${err.slice(-800)}`);
  }
  const stats = analyzeJtl(jtl, mainLabel);
  const summary = { name, plan, threads, sync, ramp, port, expectedCodes, wallMs, jtl, ...stats };
  scenarios[name] = summary;
  const lines = (res.stdout || '').split(/\r?\n/).filter((l) => /^summary =|Err:/.test(l));
  console.log(`  JMeter ${name}: threads=${threads} samples=${stats.samples} codes=${JSON.stringify(stats.byCode)} avg=${stats.elapsedMs.avg}ms p95=${stats.elapsedMs.p95}ms p99=${stats.elapsedMs.p99}ms tps=${stats.throughput} wall=${(wallMs / 1000).toFixed(1)}s`);
  if (lines.length) console.log('  ' + lines[lines.length - 1].trim());
  return summary;
}

function dbOne(db, sql) {
  const rows = c.mysql(db, sql);
  return rows.length ? rows[0] : null;
}

function dbVal(db, sql) {
  const r = dbOne(db, sql);
  return r ? r[0] : null;
}

async function waitForPort(port, timeoutMs) {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    try {
      const r = await c.http(`http://127.0.0.1:${port}`, 'GET', '/api/pet/list?page=1&size=1');
      if (r.status === 200) return true;
    } catch (e) { /* not ready */ }
    await c.sleep(500);
  }
  return false;
}

(async () => {
  fs.mkdirSync(DATA_DIR, { recursive: true });
  fs.mkdirSync(RESULTS_DIR, { recursive: true });
  const secret = c.readJwtSecret();

  console.log('== 0. 环境确认 ==');
  if (!fs.existsSync(BACKUP)) throw new Error('missing backup: ' + BACKUP);
  const newUp = await waitForPort(NEW_PORT, 5000);
  const oldUp = await waitForPort(OLD_PORT, 5000);
  addCheck('环境', '新版本后端 8081 可访问', newUp, 'not reachable');
  addCheck('环境', '旧基线后端 8082 可访问', oldUp, 'not reachable');
  if (!newUp || !oldUp) throw new Error('backend not ready');
  const demoBefore = {
    users: dbVal(DEMO_DB, 'SELECT COUNT(*) FROM users'),
    pets: dbVal(DEMO_DB, 'SELECT COUNT(*) FROM pet_info'),
    apps: dbVal(DEMO_DB, 'SELECT COUNT(*) FROM adopt_application'),
    records: dbVal(DEMO_DB, 'SELECT COUNT(*) FROM adopt_record'),
  };

  console.log('== 1. 准备测试库与数据 ==');
  flushRedis();
  resetDb(NEW_DB, BACKUP);
  resetDb(OLD_DB, BACKUP);
  stripPhase1bc(OLD_DB);

  const users = insertUsers(NEW_DB, 'perf_u', 1000);
  for (const u of users) u.token = c.mintAccessToken(secret, u.id, u.username, 'user');
  const adminRow = dbOne(NEW_DB, "SELECT id, username FROM users WHERE username='admin'");
  const admin = { id: Number(adminRow[0]), username: adminRow[1], token: c.mintAccessToken(secret, Number(adminRow[0]), adminRow[1], 'admin') };
  {
    const r = await c.http(`http://127.0.0.1:${NEW_PORT}`, 'GET', '/api/users/list', { token: admin.token });
    addCheck('环境', '管理员令牌可访问 /api/users/list', r.status === 200 && r.json && r.json.code === 200, `HTTP ${r.status} ${r.text.slice(0, 120)}`);
  }

  // 场景 1：同一宠物 100 并发
  const petS1 = insertPet(NEW_DB, 'PERF_PET_S1');
  const csvS1 = writeCsv('s1.csv', 'userId,username,token,petId', users.slice(0, 100).map((u) => [u.id, u.username, u.token, petS1].join(',')));

  // 场景 2：同一宠物 500 并发
  const petS2 = insertPet(NEW_DB, 'PERF_PET_S2');
  const csvS2 = writeCsv('s2.csv', 'userId,username,token,petId', users.slice(0, 500).map((u) => [u.id, u.username, u.token, petS2].join(',')));

  // 场景 3：10 只宠物 × 100 人 = 1000 并发
  const petsS3 = [];
  for (let i = 1; i <= 10; i++) petsS3.push(insertPet(NEW_DB, `PERF_PET_S3_${String(i).padStart(2, '0')}`));
  const csvS3 = writeCsv('s3.csv', 'userId,username,token,petId', users.slice(0, 1000).map((u, i) => [u.id, u.username, u.token, petsS3[i % 10]].join(',')));

  // 场景 4：同一用户重复提交 10 次
  const petS4 = insertPet(NEW_DB, 'PERF_PET_S4');
  const csvS4 = writeCsv('s4.csv', 'userId,username,token,petId', Array.from({ length: 10 }, () => [users[0].id, users[0].username, users[0].token, petS4].join(',')));

  // 场景 5：管理员并发审核（50 通过 + 50 拒绝）
  const petS5 = insertPet(NEW_DB, 'PERF_PET_S5', 'adopting');
  const appS5 = insertPendingApp(NEW_DB, petS5, users[0].id, { withEvent: true });
  const csvS5 = writeCsv('s5.csv', 'userId,token,appId,status,rejectReason', Array.from({ length: 100 }, (_, i) => {
    const status = i % 2 === 0 ? 'approved' : 'rejected';
    return [admin.id, admin.token, appS5, status, status === 'rejected' ? 'rejected-by-concurrency-test' : 'n/a'].join(',');
  }));

  // 场景 6：取消 vs 审核并发（3 轮，每轮 25 取消 + 25 审核通过）
  const races = [];
  for (let r = 1; r <= 3; r++) {
    const pet = insertPet(NEW_DB, `PERF_PET_S6_${r}`, 'adopting');
    const owner = users[r - 1];
    const appId = insertPendingApp(NEW_DB, pet, owner.id, { withEvent: true });
    const rows = [];
    for (let i = 0; i < 25; i++) {
      rows.push([owner.id, owner.token, `/api/adopt/cancel/${appId}`, appId, 'approved'].join(','));
      rows.push([admin.id, admin.token, '/api/adopt/review', appId, 'approved'].join(','));
    }
    const csv = writeCsv(`s6_r${r}.csv`, 'userId,token,path,appId,status', rows);
    races.push({ round: r, petId: pet, ownerId: owner.id, appId, csv });
  }

  // 场景 8：修复前（旧基线 + 旧结构库）
  const oldUsers = insertUsers(OLD_DB, 'old_u', 100);
  for (const u of oldUsers) u.token = c.mintAccessToken(secret, u.id, u.username, 'user');
  const oldAdminRow = dbOne(OLD_DB, "SELECT id, username FROM users WHERE username='admin'");
  const oldAdmin = { id: Number(oldAdminRow[0]), username: oldAdminRow[1], token: c.mintAccessToken(secret, Number(oldAdminRow[0]), oldAdminRow[1], 'admin') };
  const oldPetS8 = insertPet(OLD_DB, 'OLD_PET_S8');
  const csvS8Before = writeCsv('s8_before.csv', 'userId,username,token,petId', oldUsers.map((u) => [u.id, u.username, u.token, oldPetS8].join(',')));
  const oldPetS8R = insertPet(OLD_DB, 'OLD_PET_S8R', 'adopting');
  const oldAppS8R = insertPendingApp(OLD_DB, oldPetS8R, oldUsers[0].id);
  const csvS8ReviewBefore = writeCsv('s8_review_before.csv', 'userId,token,appId,status,rejectReason', Array.from({ length: 100 }, (_, i) => {
    const status = i % 2 === 0 ? 'approved' : 'rejected';
    return [oldAdmin.id, oldAdmin.token, oldAppS8R, status, status === 'rejected' ? 'rejected-by-concurrency-test' : 'n/a'].join(',');
  }));

  console.log('== 2. 场景 1：同一宠物 100 并发申请 ==');
  runScenario('s1_apply_100', { plan: 'apply-concurrency.jmx', threads: 100, sync: 100, csv: csvS1, sampleVars: 'userId,petId', mainLabel: 'POST /api/adopt/apply' });
  {
    const total = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_application WHERE pet_id=${petS1}`));
    const pending = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_application WHERE pet_id=${petS1} AND status='pending'`));
    const petStatus = dbVal(NEW_DB, `SELECT status FROM pet_info WHERE id=${petS1}`);
    const events = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_event WHERE pet_id=${petS1} AND event_type='APPLIED'`));
    const s = scenarios.s1_apply_100;
    addCheck('S1', 'HTTP 200 恰好 1 个、409 恰好 99 个', s.byCode['200'] === 1 && s.byCode['409'] === 99, JSON.stringify(s.byCode));
    addCheck('S1', 'DB 仅 1 条 pending 申请', total === 1 && pending === 1, `total=${total} pending=${pending}`);
    addCheck('S1', '宠物状态 adopting', petStatus === 'adopting', `status=${petStatus}`);
    addCheck('S1', 'adopt_event APPLIED 恰好 1 条', events === 1, `events=${events}`);
    addCheck('S1', 'JMeter 断言无意外错误（Err=0）', s.assertionFailures === 0, `failures=${s.assertionFailures}`);
  }

  console.log('== 3. 场景 2：同一宠物 500 并发申请 ==');
  runScenario('s2_apply_500', { plan: 'apply-concurrency.jmx', threads: 500, sync: 500, csv: csvS2, sampleVars: 'userId,petId', heap: '-Xms1g -Xmx3g', ramp: 2, mainLabel: 'POST /api/adopt/apply' });
  {
    const total = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_application WHERE pet_id=${petS2}`));
    const pending = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_application WHERE pet_id=${petS2} AND status='pending'`));
    const petStatus = dbVal(NEW_DB, `SELECT status FROM pet_info WHERE id=${petS2}`);
    const events = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_event WHERE pet_id=${petS2} AND event_type='APPLIED'`));
    const s = scenarios.s2_apply_500;
    addCheck('S2', 'HTTP 200 恰好 1 个、409 恰好 499 个', s.byCode['200'] === 1 && s.byCode['409'] === 499, JSON.stringify(s.byCode));
    addCheck('S2', 'DB 仅 1 条 pending 申请', total === 1 && pending === 1, `total=${total} pending=${pending}`);
    addCheck('S2', '宠物状态 adopting', petStatus === 'adopting', `status=${petStatus}`);
    addCheck('S2', 'adopt_event APPLIED 恰好 1 条', events === 1, `events=${events}`);
    addCheck('S2', 'JMeter 断言无意外错误（Err=0）', s.assertionFailures === 0, `failures=${s.assertionFailures}`);
  }

  console.log('== 4. 场景 3：10 只宠物 × 100 人 = 1000 并发 ==');
  runScenario('s3_apply_10x100', { plan: 'apply-concurrency.jmx', threads: 1000, sync: 1000, csv: csvS3, sampleVars: 'userId,petId', heap: '-Xms1g -Xmx3g', ramp: 4, mainLabel: 'POST /api/adopt/apply' });
  {
    const s = scenarios.s3_apply_10x100;
    let perPetOk = true;
    let totalPending = 0;
    const distinctWinners = new Set();
    const details = [];
    for (const petId of petsS3) {
      const total = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_application WHERE pet_id=${petId}`));
      const pending = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_application WHERE pet_id=${petId} AND status='pending'`));
      const petStatus = dbVal(NEW_DB, `SELECT status FROM pet_info WHERE id=${petId}`);
      const events = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_event WHERE pet_id=${petId} AND event_type='APPLIED'`));
      const user = dbVal(NEW_DB, `SELECT user_id FROM adopt_application WHERE pet_id=${petId}`);
      if (user) distinctWinners.add(user);
      totalPending += pending;
      if (!(total === 1 && pending === 1 && petStatus === 'adopting' && events === 1)) perPetOk = false;
      details.push(`pet${petId}:app=${total},st=${petStatus},ev=${events}`);
    }
    addCheck('S3', 'HTTP 200 恰好 10 个、409 恰好 990 个', s.byCode['200'] === 10 && s.byCode['409'] === 990, JSON.stringify(s.byCode));
    addCheck('S3', '10 只宠物各 1 条 pending / adopting / 1 条事件', perPetOk && totalPending === 10, details.join(' '));
    addCheck('S3', '10 个成功申请来自 10 个不同用户（无超卖）', distinctWinners.size === 10, `distinct=${distinctWinners.size}`);
    addCheck('S3', 'JMeter 断言无意外错误（Err=0）', s.assertionFailures === 0, `failures=${s.assertionFailures}`);
  }

  console.log('== 5. 场景 4：同一用户重复提交 10 次 ==');
  runScenario('s4_same_user_10', { plan: 'apply-concurrency.jmx', threads: 10, sync: 10, csv: csvS4, sampleVars: 'userId,petId', mainLabel: 'POST /api/adopt/apply' });
  {
    const total = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_application WHERE pet_id=${petS4}`));
    const pending = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_application WHERE pet_id=${petS4} AND status='pending'`));
    const petStatus = dbVal(NEW_DB, `SELECT status FROM pet_info WHERE id=${petS4}`);
    const s = scenarios.s4_same_user_10;
    addCheck('S4', 'HTTP 200 恰好 1 个、409 恰好 9 个', s.byCode['200'] === 1 && s.byCode['409'] === 9, JSON.stringify(s.byCode));
    addCheck('S4', 'DB 仅 1 条 pending 申请且宠物 adopting', total === 1 && pending === 1 && petStatus === 'adopting', `total=${total} pending=${pending} pet=${petStatus}`);
    addCheck('S4', 'JMeter 断言无意外错误（Err=0）', s.assertionFailures === 0, `failures=${s.assertionFailures}`);
  }

  console.log('== 6. 场景 5：管理员并发审核（50 通过 + 50 拒绝） ==');
  runScenario('s5_review_100', { plan: 'review-concurrency.jmx', threads: 100, sync: 100, csv: csvS5, sampleVars: 'status,appId', mainLabel: 'PUT /api/adopt/review' });
  {
    const appRow = dbOne(NEW_DB, `SELECT status, reject_reason FROM adopt_application WHERE id=${appS5}`);
    const appStatus = appRow ? appRow[0] : null;
    const petStatus = dbVal(NEW_DB, `SELECT status FROM pet_info WHERE id=${petS5}`);
    const records = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_record WHERE application_id=${appS5}`));
    const evApproved = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_event WHERE application_id=${appS5} AND event_type='APPROVED'`));
    const evRejected = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_event WHERE application_id=${appS5} AND event_type='REJECTED'`));
    const s = scenarios.s5_review_100;
    const winnerStatus = s.winners.length ? s.winners[0].status : null;
    addCheck('S5', 'HTTP 200 恰好 1 个、409 恰好 99 个', s.byCode['200'] === 1 && s.byCode['409'] === 99, JSON.stringify(s.byCode));
    const consistent = (appStatus === 'approved' && petStatus === 'adopted' && records === 1 && evApproved === 1 && evRejected === 0)
      || (appStatus === 'rejected' && petStatus === 'available' && records === 0 && evApproved === 0 && evRejected === 1);
    addCheck('S5', '最终状态与事件一致（approved→adopted+1记录 / rejected→available+0记录）', consistent, `app=${appStatus} pet=${petStatus} rec=${records} evA=${evApproved} evR=${evRejected}`);
    addCheck('S5', 'JTL 唯一 200 的审核结果与最终申请状态一致', winnerStatus === null || winnerStatus === appStatus, `winner=${winnerStatus} final=${appStatus}`);
    addCheck('S5', 'JMeter 断言无意外错误（Err=0）', s.assertionFailures === 0, `failures=${s.assertionFailures}`);
    scenarios.s5_review_100.final = { appStatus, petStatus, records, evApproved, evRejected };
  }

  console.log('== 7. 场景 6：取消 vs 审核并发（3 轮 × 50 并发） ==');
  for (const race of races) {
    const name = `s6_race_r${race.round}`;
    runScenario(name, { plan: 'cancel-vs-review.jmx', threads: 50, sync: 50, csv: race.csv, sampleVars: 'userId,status', mainLabel: 'PUT cancel-or-review' });
    const appRow = dbOne(NEW_DB, `SELECT status FROM adopt_application WHERE id=${race.appId}`);
    const appStatus = appRow ? appRow[0] : null;
    const petStatus = dbVal(NEW_DB, `SELECT status FROM pet_info WHERE id=${race.petId}`);
    const records = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_record WHERE application_id=${race.appId}`));
    const evCancel = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_event WHERE application_id=${race.appId} AND event_type='CANCELLED'`));
    const evApprove = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_event WHERE application_id=${race.appId} AND event_type='APPROVED'`));
    const s = scenarios[name];
    const consistent = (appStatus === 'cancelled' && petStatus === 'available' && records === 0 && evCancel === 1 && evApprove === 0)
      || (appStatus === 'approved' && petStatus === 'adopted' && records === 1 && evCancel === 0 && evApprove === 1);
    addCheck(`S6-R${race.round}`, 'HTTP 200 恰好 1 个、409 恰好 49 个', s.byCode['200'] === 1 && s.byCode['409'] === 49, JSON.stringify(s.byCode));
    addCheck(`S6-R${race.round}`, '最终状态一致且无卡 adopting/pending', consistent, `app=${appStatus} pet=${petStatus} rec=${records} evC=${evCancel} evA=${evApprove}`);
    addCheck(`S6-R${race.round}`, 'JMeter 断言无意外错误（Err=0）', s.assertionFailures === 0, `failures=${s.assertionFailures}`);
    s.final = { appStatus, petStatus, records, evCancel, evApprove };
  }

  console.log('== 8. 场景 7：超时释放（超时 1 天 + cron 每 5 秒，回填 created_at 2 天前） ==');
  {
    const petS7 = insertPet(NEW_DB, 'PERF_PET_S7', 'adopting');
    const owner = users[0];
    const t0 = Date.now();
    const appS7 = insertPendingApp(NEW_DB, petS7, owner.id, { createdExpr: 'NOW() - INTERVAL 2 DAY', withEvent: true });
    let appStatus = 'pending';
    let expiredAfterMs = null;
    for (let i = 0; i < 80; i++) {
      appStatus = dbVal(NEW_DB, `SELECT status FROM adopt_application WHERE id=${appS7}`);
      if (appStatus !== 'pending') { expiredAfterMs = Date.now() - t0; break; }
      await c.sleep(250);
    }
    const petStatus = dbVal(NEW_DB, `SELECT status FROM pet_info WHERE id=${petS7}`);
    const evExpired = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM adopt_event WHERE application_id=${appS7} AND event_type='EXPIRED'`));
    const notif = Number(dbVal(NEW_DB, `SELECT COUNT(*) FROM notification WHERE user_id=${owner.id} AND type='ADOPT_RESULT' AND related_id=${appS7} AND title LIKE '%过期%'`));
    scenarios.s7_timeout = { petId: petS7, appId: appS7, expiredAfterMs, appStatus, petStatus, evExpired, notif };
    addCheck('S7', '定时任务将超时 pending 置为 expired', appStatus === 'expired', `appStatus=${appStatus} after=${expiredAfterMs}ms`);
    addCheck('S7', '宠物恢复 available', petStatus === 'available', `pet=${petStatus}`);
    addCheck('S7', '写入 EXPIRED 事件并通知申请人', evExpired === 1 && notif >= 1, `ev=${evExpired} notif=${notif}`);
    addCheck('S7', '超时释放在 1 个 cron 周期左右完成（<15s）', expiredAfterMs !== null && expiredAfterMs < 15000, `after=${expiredAfterMs}ms`);
  }

  console.log('== 9. 场景 8：修复前（旧基线）vs 修复后（当前）对比 ==');
  flushRedis();
  runScenario('s8_before_apply_100', { plan: 'apply-concurrency.jmx', threads: 100, sync: 100, csv: csvS8Before, port: OLD_PORT, expectedCodes: '200,500', sampleVars: 'userId,petId', mainLabel: 'POST /api/adopt/apply' });
  {
    const total = Number(dbVal(OLD_DB, `SELECT COUNT(*) FROM adopt_application WHERE pet_id=${oldPetS8}`));
    const pending = Number(dbVal(OLD_DB, `SELECT COUNT(*) FROM adopt_application WHERE pet_id=${oldPetS8} AND status='pending'`));
    const distinctUsers = Number(dbVal(OLD_DB, `SELECT COUNT(DISTINCT user_id) FROM adopt_application WHERE pet_id=${oldPetS8}`));
    const petStatus = dbVal(OLD_DB, `SELECT status FROM pet_info WHERE id=${oldPetS8}`);
    const s = scenarios.s8_before_apply_100;
    scenarios.s8_before_apply_100.db = { total, pending, distinctUsers, petStatus };
    console.log(`  旧基线 DB: total=${total} pending=${pending} distinctUsers=${distinctUsers} pet=${petStatus}`);
    const after = scenarios.s1_apply_100;
    scenarios.s8_comparison = {
      before: { http200: s.byCode['200'] || 0, http500: s.byCode['500'] || 0, totalApps: total, pendingApps: pending, distinctUsers, petStatus, p95: s.elapsedMs.p95 },
      after: { http200: after.byCode['200'] || 0, http409: after.byCode['409'] || 0, totalApps: 1, pendingApps: 1, distinctUsers: 1, petStatus: 'adopting', p95: after.elapsedMs.p95 },
    };
    addCheck('S8', '修复前（旧基线）复现并发重复申请（>1 条 pending）', total > 1 && pending > 1, `total=${total} pending=${pending}`);
    addCheck('S8', '修复后（当前）仅 1 条 pending，与修复前形成对比', after.byCode['200'] === 1 && total > 1, `before=${total} after=1`);
  }
  // 附加：并发审核 修复前 vs 修复后
  flushRedis();
  runScenario('s8_before_review_100', { plan: 'review-concurrency.jmx', threads: 100, sync: 100, csv: csvS8ReviewBefore, port: OLD_PORT, expectedCodes: '200,500', sampleVars: 'status,appId', mainLabel: 'PUT /api/adopt/review' });
  {
    const oldAppRow = dbOne(OLD_DB, `SELECT status FROM adopt_application WHERE id=${oldAppS8R}`);
    const oldRecords = Number(dbVal(OLD_DB, `SELECT COUNT(*) FROM adopt_record WHERE application_id=${oldAppS8R}`));
    const oldPetStatus = dbVal(OLD_DB, `SELECT status FROM pet_info WHERE id=${oldPetS8R}`);
    const s = scenarios.s8_before_review_100;
    scenarios.s8_review_comparison = {
      before: { http200: s.byCode['200'] || 0, http500: s.byCode['500'] || 0, appStatus: oldAppRow ? oldAppRow[0] : null, records: oldRecords, petStatus: oldPetStatus },
      after: { http200: scenarios.s5_review_100.byCode['200'] || 0, http409: scenarios.s5_review_100.byCode['409'] || 0, ...scenarios.s5_review_100.final },
    };
    console.log(`  旧基线审核 DB: app=${oldAppRow && oldAppRow[0]} records=${oldRecords} pet=${oldPetStatus}; HTTP200=${s.byCode['200'] || 0}`);
    addCheck('S8-附加', '修复前（旧基线）并发审核可重复生效/生成多条记录', (s.byCode['200'] || 0) > 1 || oldRecords > 1, `http200=${s.byCode['200'] || 0} records=${oldRecords}`);
    addCheck('S8-附加', '修复后并发审核仅 1 次生效、1 条记录', scenarios.s5_review_100.byCode['200'] === 1 && scenarios.s5_review_100.final.records <= 1, JSON.stringify(scenarios.s5_review_100.final));
  }

  console.log('== 10. 演示库未被改动核对 ==');
  const demoAfter = {
    users: dbVal(DEMO_DB, 'SELECT COUNT(*) FROM users'),
    pets: dbVal(DEMO_DB, 'SELECT COUNT(*) FROM pet_info'),
    apps: dbVal(DEMO_DB, 'SELECT COUNT(*) FROM adopt_application'),
    records: dbVal(DEMO_DB, 'SELECT COUNT(*) FROM adopt_record'),
  };
  addCheck('数据', '演示库保持 4 用户/15 宠物/7 申请/4 记录（实验全程未写演示库）',
    demoBefore.users === '4' && demoBefore.pets === '15' && demoBefore.apps === '7' && demoBefore.records === '4'
    && JSON.stringify(demoBefore) === JSON.stringify(demoAfter),
    `before=${JSON.stringify(demoBefore)} after=${JSON.stringify(demoAfter)}`);

  const passed = checks.filter((x) => x.pass).length;
  const failed = checks.length - passed;
  const summary = {
    time: new Date().toISOString(),
    environment: {
      newBackend: `http://127.0.0.1:${NEW_PORT} (${NEW_DB})`,
      oldBackend: `http://127.0.0.1:${OLD_PORT} (${OLD_DB})`,
      jmeter: c.JMETER_HOME,
      newServerConfig: 'Tomcat 默认（max-threads=200, accept-count=100）; ADOPT_TIMEOUT_DAYS=1, ADOPT_TIMEOUT_CRON=0/5 * * * * ?',
      demoDb: { before: demoBefore, after: demoAfter },
    },
    scenarios,
    checks,
    totalChecks: checks.length,
    passed,
    failed,
  };
  fs.writeFileSync(path.join(RESULTS_DIR, 'phase1e-summary.json'), JSON.stringify(summary, null, 2), 'utf8');
  console.log(`\nSUMMARY checks=${checks.length} passed=${passed} failed=${failed}`);
  process.exit(failed === 0 ? 0 : 1);
})().catch((e) => {
  console.error('PHASE1E_CRASH', e);
  process.exit(2);
});
