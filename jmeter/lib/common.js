'use strict';

const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { execFileSync, spawnSync } = require('child_process');

const REPO_ROOT = path.resolve(__dirname, '..', '..');
const WORK_ROOT = process.env.PHASE1E_WORK || 'C:\\Users\\32326\\.capy\\work\\phase1e';
const MYSQL = 'C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysql.exe';
const MYSQLDUMP = 'C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysqldump.exe';
const REDIS_CLI = 'D:\\JJT\\Redis-7.4.0-Windows-x64-msys2\\redis-cli.exe';
const JMETER_HOME = process.env.JMETER_HOME || path.join(WORK_ROOT, 'jmeter', 'apache-jmeter-5.6.3');

function loadDotEnv() {
  const envPath = path.join(REPO_ROOT, '.env');
  const out = {};
  if (fs.existsSync(envPath)) {
    for (const line of fs.readFileSync(envPath, 'utf8').split(/\r?\n/)) {
      const t = line.trim();
      if (!t || t.startsWith('#')) continue;
      const i = t.indexOf('=');
      if (i > 0) out[t.slice(0, i).trim()] = t.slice(i + 1).trim();
    }
  }
  return out;
}

let cachedPwd = null;
function dbPassword() {
  if (cachedPwd !== null) return cachedPwd;
  const env = loadDotEnv();
  if (env.DB_PASSWORD) {
    cachedPwd = env.DB_PASSWORD;
    return cachedPwd;
  }
  cachedPwd = execFileSync('powershell', ['-NoProfile', '-Command',
    "[Environment]::GetEnvironmentVariable('DB_PASSWORD','Machine')"], { encoding: 'utf8' }).trim();
  return cachedPwd;
}

function mysql(db, sql) {
  const args = ['-h', '127.0.0.1', '-u', 'root', '-N', '-B', '--default-character-set=utf8mb4', db, '-e', sql];
  const out = execFileSync(MYSQL, args, {
    encoding: 'utf8',
    env: { ...process.env, MYSQL_PWD: dbPassword() },
    maxBuffer: 128 * 1024 * 1024,
  });
  return out.split(/\r?\n/).filter((l) => l.length > 0).map((l) => l.split('\t'));
}

function mysqlValue(db, sql) {
  const rows = mysql(db, sql);
  return rows.length > 0 ? rows[0][0] : null;
}

function sqlStr(v) {
  if (v === null || v === undefined) return 'NULL';
  return "'" + String(v).replace(/\\/g, '\\\\').replace(/'/g, "\\'") + "'";
}

function redisGet(key) {
  const out = spawnSync(REDIS_CLI, ['-h', '127.0.0.1', '-p', '6379', 'GET', key], { encoding: 'utf8' });
  if (out.status !== 0) throw new Error('redis-cli failed: ' + out.stderr);
  return out.stdout.replace(/\r?\n$/, '');
}

function redisDel(pattern) {
  const keys = spawnSync(REDIS_CLI, ['-h', '127.0.0.1', '-p', '6379', '--scan', '--pattern', pattern], { encoding: 'utf8' });
  const list = keys.stdout.split(/\r?\n/).filter(Boolean);
  if (list.length > 0) {
    spawnSync(REDIS_CLI, ['-h', '127.0.0.1', '-p', '6379', 'DEL', ...list], { encoding: 'utf8' });
  }
  return list.length;
}

function b64url(input) {
  return Buffer.from(input).toString('base64url');
}

function jwtAlg(secret) {
  const len = Buffer.byteLength(secret, 'utf8');
  if (len >= 64) return 'HS512';
  if (len >= 48) return 'HS384';
  return 'HS256';
}

function signJwt(payload, secret) {
  const alg = jwtAlg(secret);
  const header = b64url(JSON.stringify({ alg }));
  const body = b64url(JSON.stringify(payload));
  const digest = 'sha' + alg.slice(2);
  const sig = crypto.createHmac(digest, secret).update(header + '.' + body).digest('base64url');
  return header + '.' + body + '.' + sig;
}

function mintAccessToken(secret, userId, username, role, ttlSeconds = 86400) {
  const now = Math.floor(Date.now() / 1000);
  return signJwt({
    sub: String(userId),
    username,
    typ: 'access',
    role,
    iat: now,
    exp: now + ttlSeconds,
  }, secret);
}

function readJwtSecret() {
  return fs.readFileSync(path.join(WORK_ROOT, 'jwt-secret.txt'), 'utf8').trim();
}

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

async function http(base, method, urlPath, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (options.token) headers.Authorization = 'Bearer ' + options.token;
  let body;
  if (options.rawBody !== undefined) {
    body = options.rawBody;
  } else if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(options.body);
  }
  const res = await fetch(base + urlPath, { method, headers, body, redirect: 'manual' });
  const text = await res.text();
  let json = null;
  try { json = text ? JSON.parse(text) : null; } catch (e) { /* non-json */ }
  return { status: res.status, json, text, headers: res.headers };
}

async function getCaptcha(base) {
  const r = await http(base, 'GET', '/api/auth/captcha');
  if (!r.json || r.json.code !== 200) throw new Error('captcha failed: ' + r.text);
  const key = r.json.data.captchaKey;
  const answer = redisGet('captcha:' + key);
  return { key, answer };
}

async function login(base, username, password) {
  const cap = await getCaptcha(base);
  const r = await http(base, 'POST', '/api/auth/login', {
    body: { username, password, captchaKey: cap.key, captchaCode: cap.answer },
  });
  if (!r.json || r.json.code !== 200) {
    throw new Error(`login ${username} failed: HTTP ${r.status} ${r.text.slice(0, 200)}`);
  }
  return { token: r.json.data.token, user: r.json.data.user, status: r.status };
}

function runJmeter(args, opts = {}) {
  const bat = path.join(JMETER_HOME, 'bin', 'jmeter.bat');
  const res = spawnSync('cmd.exe', ['/c', bat, ...args], {
    encoding: 'utf8',
    cwd: path.join(JMETER_HOME, 'bin'),
    env: { ...process.env, JAVA_HOME: 'D:\\JJT', HEAP: opts.heap || '-Xms1g -Xmx2g' },
    maxBuffer: 64 * 1024 * 1024,
    timeout: opts.timeout || 300000,
  });
  return res;
}

module.exports = {
  REPO_ROOT,
  WORK_ROOT,
  MYSQL,
  MYSQLDUMP,
  REDIS_CLI,
  JMETER_HOME,
  loadDotEnv,
  dbPassword,
  mysql,
  mysqlValue,
  sqlStr,
  redisGet,
  redisDel,
  signJwt,
  mintAccessToken,
  readJwtSecret,
  sleep,
  http,
  getCaptcha,
  login,
  runJmeter,
};
