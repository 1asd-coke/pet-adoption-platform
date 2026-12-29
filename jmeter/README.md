# Phase 1-E 运行时回归与 JMeter 并发实验

本目录是 Phase 1-E 的可复现实验脚本与 JMeter 测试计划（`.jmx`）。

## 文件

| 文件 | 作用 |
| --- | --- |
| `plans/apply-concurrency.jmx` | 并发申请：`POST /api/adopt/apply`（场景 1/2/3/4/8）；CSV 列 `userId,username,token,petId` |
| `plans/review-concurrency.jmx` | 并发审核：`PUT /api/adopt/review`（场景 5/8 附加）；CSV 列 `userId,token,appId,status,rejectReason` |
| `plans/cancel-vs-review.jmx` | 取消 vs 审核竞争（场景 6）；CSV 列 `userId,token,path,appId,status` |
| `lib/common.js` | Node 公共库：读 `.env`、调用 mysql/redis-cli、签发测试 JWT、HTTP 请求、调用 JMeter |
| `regression-api.js` | 运行时接口回归（P0/P1 + 权限矩阵 + IDOR + 状态机 + 约束，110 项断言） |
| `run-phase1e.js` | 8 组并发实验编排：重置测试库 → 准备夹具/CSV → 运行 JMeter → 解析 JTL → DB 一致性断言 → 输出 `phase1e-summary.json` |
| `reset-test-db.js` | 从 SQL 备份重置测试库（仅允许 `claw_pet_perf` / `claw_pet_before` / `claw_pet_regression`） |

> 三个 JMX 计划在正式采样前都会先发一次 `GET /api/stats/home` 预热（keep-alive 复用连接），
> 再用 `SyncTimer` 让所有线程同时发出被测请求；统计时只统计主请求标签。
> 这样做的原因：Windows 本机 Tomcat 监听队列在 500/1000 个**新建** TCP 连接同时到达时会溢出拒绝，
> 预热长连接可以把实验聚焦在业务层并发正确性上（详见 `Capy\reports\2026-12-30-Phase1-E-回归与并发实验.md`）。

## 运行前提（本机环境）

- JDK 21（`D:\JJT`）、Node 24、MySQL 8.0（3306）、Redis 7.4（6379）
- JMeter 5.6.3 解压在 `~/.capy/work/phase1e/jmeter/apache-jmeter-5.6.3`（可用 `JMETER_HOME` 覆盖）
- 演示库备份：`~/.capy/work/claw_pet-before-phase1e.sql`
- 测试 JWT 密钥：`~/.capy/work/phase1e/jwt-secret.txt`
- 新版本后端：`SERVER_PORT=8081`，`DB_URL` 指向 `claw_pet_perf`，`JWT_SECRET` 同上，
  `ADOPT_TIMEOUT_DAYS=1`、`ADOPT_TIMEOUT_CRON=0/5 * * * * ?`，
  建议 `--server.tomcat.accept-count=2000 --server.tomcat.max-connections=10000`
- 旧基线后端：`old\petproject\claw-pet-server\target\claw-pet-1.0.0.jar`，`SERVER_PORT=8082`，`DB_URL` 指向 `claw_pet_before`
  （`claw_pet_before` 由 `run-phase1e.js` 重置为演示数据并移除 Phase 1-B/C 新增的 `uk_active_pet` / `active_pet_id` /
  `uk_record_application` / `adopt_event`，用于复现修复前行为）

## 复现命令

```powershell
# 1) 运行时回归（需新版本后端 + Redis 已启动）
node jmeter/regression-api.js

# 2) 8 组并发实验（需新/旧两个后端 + Redis 已启动）
node jmeter/run-phase1e.js
```

结果默认写入 `~/.capy/work/phase1e/results/`；正式报告与原始数据在 `Capy\reports\phase1e\`。

## 说明

- 脚本只在测试库 `claw_pet_perf` / `claw_pet_before` 中写入，演示库 `claw_pet` 全程只读；
  运行前后核对演示库保持 4 用户 / 15 宠物 / 7 申请 / 4 记录。
- 生成的 CSV 含测试 JWT（一次性测试密钥签发），只写到 `~/.capy/work/phase1e/data/`，不进入仓库。
- 旧基线只读：仅运行其已构建好的 jar，不在 `old\petproject\` 下写入任何文件。
