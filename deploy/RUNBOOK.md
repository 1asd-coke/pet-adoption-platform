# Claw Pet 生产运行手册（Runbook）

> 适用版本：`New-Capy`（Phase 2 生产化部署）
> 编排文件：`deploy/docker-compose.prod.yml`；环境变量模板：`deploy/.env.prod.example`
> 说明：本机开发环境未安装 Docker，编排/Nginx 配置已做静态校验与 CI 校验作业（见 `.github/workflows/ci.yml` 的 `deploy-config`）；首次上线请在目标服务器按第 2 节执行并逐项确认。

---

## 1. 架构与端口

```
Internet ──80/443──► nginx (TLS 终止 / 安全头 / 限流)
                       ├── /api/**      ──► backend:8081 (Spring Boot, prod profile)
                       ├── /ws          ──► backend:8081 (WebSocket)
                       ├── /profile/**  ──► backend:8081 (上传图片)
                       ├── /actuator/health ──► backend:8081 (外部探活)
                       └── /**          ──► frontend:80 (Vue 静态站点)
backend ──► mysql:3306 (TLS, 应用账号仅授权业务库)
backend ──► redis:6379 (requirepass + AOF)
Prometheus ──► backend:8081/actuator/prometheus、mysql-exporter、redis-exporter、node-exporter
Alertmanager ◄── Prometheus 告警；Grafana ◄── Prometheus 数据源
```

| 服务 | 对外暴露 | 说明 |
| --- | --- | --- |
| nginx | `0.0.0.0:80` / `0.0.0.0:443` | 唯一公网入口；80 跳转 443（保留 ACME 校验） |
| frontend | 否（仅内网） | Nginx 静态站点（hash 路由） |
| backend | 否（仅内网） | `SPRING_PROFILES_ACTIVE=prod`，Swagger 关闭，Flyway 自动迁移 |
| mysql | 否（仅内网） | 首次初始化创建最小权限应用账号 `DB_USERNAME`（仅 `DB_NAME.*`） |
| redis | 否（仅内网） | 密码认证 + AOF 持久化 |
| prometheus | `127.0.0.1:9090` | 指标抓取与告警规则评估（SSH 隧道访问） |
| alertmanager | `127.0.0.1:9093` | 告警去重/分组/通知 |
| grafana | `127.0.0.1:3000` | 预置 Prometheus 数据源与「Claw Pet 运行概览」仪表盘 |
| exporters | 否（仅内网） | node-exporter / mysqld-exporter / redis-exporter |

---

## 2. 首次部署

### 2.1 前置条件

- 服务器：Linux x86_64，2C4G 起（建议 4C8G），已安装 Docker Engine 24+ 与 Compose v2。
- 域名解析到服务器公网 IP；安全组/防火墙仅开放 `22`（限制来源 IP）、`80`、`443`。
- 安装 `openssl`、`curl`、`git`（或直接上传仓库目录）。

### 2.2 配置密钥

```bash
cd /opt/claw-pet   # 仓库根目录（包含 New-Capy 或直接在 New-Capy 目录部署）
cp deploy/.env.prod.example deploy/.env.prod
# 编辑 deploy/.env.prod：
#   DOMAIN / PUBLIC_ORIGIN 改为正式域名（https://...）
#   DB_PASSWORD / DB_ROOT_PASSWORD / REDIS_PASSWORD / JWT_SECRET / GRAFANA_ADMIN_PASSWORD 全部替换为强随机值
# 生成随机值：openssl rand -base64 24（密码）、openssl rand -base64 48（JWT_SECRET，≥32 字节）
chmod 600 deploy/.env.prod
```

> `deploy/.env.prod` 已被 `.gitignore` 忽略，切勿提交或粘贴到聊天/工单。

### 2.3 证书

- **正式证书（推荐）**：将 `fullchain.pem` 与 `privkey.pem` 放入 `deploy/nginx/certs/`（`privkey.pem` 权限 600）；可使用 Let's Encrypt（certbot）或云厂商证书。
- **内网/staging 自签名**：

```bash
bash deploy/nginx/generate-self-signed.sh deploy/nginx/certs clawpet.example.com
```

- 证书续期后执行：`docker compose --env-file deploy/.env.prod -f deploy/docker-compose.prod.yml exec nginx nginx -s reload`。

### 2.4 启动

```bash
docker compose --env-file deploy/.env.prod -f deploy/docker-compose.prod.yml config -q   # 校验编排
docker compose --env-file deploy/.env.prod -f deploy/docker-compose.prod.yml up -d --build
docker compose --env-file deploy/.env.prod -f deploy/docker-compose.prod.yml ps
```

首次启动流程：
1. MySQL 初始化数据卷，执行 `deploy/mysql/init-app-user.sh` 创建应用账号（仅授权 `DB_NAME.*`）。
2. backend 启动时 Flyway 在空库执行 `V1__init_schema.sql`（16 表+约束索引）与 `V2__seed_demo_data.sql`（默认账号 admin/user 密码 `admin123`、5 分类、15 只演示宠物、收容所、须知、小常识）。
3. 进入系统后**立即修改 admin/user 默认密码**（个人中心 → 修改密码），并删除/替换演示账号（如不需要）。

### 2.5 上线验收

```bash
curl -fsS https://<域名>/actuator/health            # {"status":"UP",...}
curl -sI https://<域名>/ | grep -iE 'strict-transport|x-frame|x-content-type|content-security|referrer-policy'
curl -s -o /dev/null -w '%{http_code}\n' http://<域名>/   # 301 → https
curl -s -o /dev/null -w '%{http_code}\n' https://<域名>/swagger-ui/index.html   # 404（生产关闭）
bash deploy/scripts/healthcheck.sh HEALTH_URL=https://<域名>/actuator/health   # 若本地无 TLS 信任加 INSECURE_TLS=1
```

- 浏览器打开 `https://<域名>`：首页、宠物列表、登录（验证码）、申请领养、后台管理可用；浏览器控制台无 CSP 报错。
- 通过 SSH 隧道查看监控：`ssh -L 9090:127.0.0.1:9090 -L 9093:127.0.0.1:9093 -L 3000:127.0.0.1:3000 user@server`，本地访问 Grafana `http://127.0.0.1:3000`（账号见 `.env.prod`）。

---

## 3. 日常运维

### 3.1 常用命令

```bash
COMPOSE="docker compose --env-file deploy/.env.prod -f deploy/docker-compose.prod.yml"
$COMPOSE ps
$COMPOSE logs -f --tail=200 backend
$COMPOSE logs -f --tail=100 nginx
$COMPOSE restart backend
$COMPOSE up -d --build backend frontend   # 升级发布
```

- 后端 `prod` profile 输出 JSON 结构化日志（`app`、`requestId`、`level`、`logger_name` 等字段），Nginx access log 含 `request_id`，排障时用响应头 `X-Request-Id` 关联前后端日志。
- 日志轮转由 Compose `json-file` 限制（单文件 20MB × 5）。

### 3.2 升级与回滚

1. 升级前先备份（见第 4 节）。
2. 拉取/更新代码后执行 `$COMPOSE up -d --build backend frontend`；Flyway 会自动执行新增迁移（`V3+`），只读校验失败会阻止启动，需先处理。
3. 观察 `/actuator/health`、Grafana 5xx/P95、后端日志 5 分钟。
4. 回滚：`git checkout <上一版本>` 后重新构建启动；若新版本包含不可逆迁移，先用备份恢复到新库再切换（`ALLOW_OVERWRITE=yes`）。

### 3.3 用户上传目录

- 持久化卷：`claw-pet-prod-upload-data`（容器内 `/app/upload`），备份脚本默认归档 `claw-pet-server/upload` 本地目录；容器部署时请用 `docker run --rm -v claw-pet-prod-upload-data:/data -v $PWD/deploy/backups:/backup alpine tar czf /backup/uploads_$(date +%Y%m%d-%H%M%S).tar.gz -C /data .` 归档卷数据。

---

## 4. 备份与恢复

### 4.1 备份脚本

`deploy/scripts/backup-db.sh`：`mysqldump --single-transaction --quick --no-tablespaces --routines --triggers --events` → gzip → SHA-256；可选归档上传目录；按 `RETENTION_DAYS`（默认 14 天）清理旧备份。密码通过临时 `--defaults-extra-file`（chmod 600）传递，不进入命令行参数与日志。

```bash
DB_PASSWORD='***' DB_USER=root DB_NAME=claw_pet BACKUP_DIR=/var/backups/claw-pet \
  bash deploy/scripts/backup-db.sh
```

定时任务参考 `deploy/scripts/backup.cron.example`（建议每天 02:30；备份目录挂独立磁盘并异地同步）。

### 4.2 恢复脚本

`deploy/scripts/restore-db.sh <backup.sql.gz> <target_db>`：
- 自动校验 gzip 与同名 `.sha256`；
- 默认拒绝恢复到 `DB_NAME`（`claw_pet`），必须显式 `ALLOW_OVERWRITE=yes` 才允许覆盖源库；
- `RECREATE=yes` 先 DROP 再 CREATE 目标库（仅演练/重建使用）；
- 恢复后输出 `tables/users/pets/applications/records` 计数供核对。

```bash
# 恢复到独立库做校验（不动生产库）
DB_PASSWORD='***' bash deploy/scripts/restore-db.sh /var/backups/claw-pet/claw_pet_20261230-023000.sql.gz claw_pet_restore_check
```

### 4.3 恢复演练（上线前/每季度）

1. 用备份脚本生成新备份，确认 `.sql.gz` 与 `.sha256` 存在且 `gzip -t` 通过。
2. 用 `restore-db.sh` 恢复到独立临时库（例如 `claw_pet_restore_drill`）。
3. 核对计数与源库一致（演示库基准：4 用户 / 15 宠物 / 7 申请 / 4 记录；空库 Flyway 基准：2 用户 / 15 宠物 / 0 申请 / 0 记录）。
4. 可选：临时将后端 `DB_URL` 指向恢复库，验证登录/宠物列表/申请列表可用。
5. 记录演练时间、备份文件名、SHA-256、恢复耗时与核对结果；删除临时库。

> 本次 Phase 2 已在本机用演示库完成一次真实演练（见 `Capy\reports\2026-12-30-Phase2-C-生产化部署.md`）：备份 → 恢复到 `claw_pet_restore_drill` → 计数 4/15/7/4 一致 → 删除临时库，演示库全程未写。

---

## 5. 监控与告警

### 5.1 访问方式

- Prometheus：`http://127.0.0.1:9090`（服务器本机或 SSH 隧道）；Targets 页面确认 `claw-pet-backend`、`mysql-exporter`、`redis-exporter`、`node-exporter` 均为 UP。
- Grafana：`http://127.0.0.1:3000`，预置数据源 Prometheus 与仪表盘「Claw Pet 运行概览」（后端/MySQL/Redis 存活、请求速率、5xx 比例、P95、JVM 堆、根分区使用率）。
- Alertmanager：`http://127.0.0.1:9093`；通知渠道在 `deploy/monitoring/alertmanager.yml` 的 `default-webhook` 中配置（替换 `https://alerts.example.com/claw-pet/webhook` 为实际 Webhook/网关地址；邮件示例见注释）。

### 5.2 告警规则（`deploy/monitoring/alerts.yml`）

| 告警 | 条件 | 级别 | 处置 |
| --- | --- | --- | --- |
| `ClawPetBackendDown` | `up{job="claw-pet-backend"} == 0` 持续 1m | critical | 查看 `docker compose ps` / `logs backend`；确认 MySQL/Redis 健康；检查 `/actuator/health` 与内存是否 OOM |
| `ClawPetMysqlDown` | `mysql_up == 0` 持续 1m | critical | 检查 mysql 容器、数据卷空间、应用账号密码是否与 `.env.prod` 一致 |
| `ClawPetRedisDown` | `redis_up == 0` 持续 1m | critical | 检查 redis 容器、密码、AOF 磁盘；Redis 故障会导致验证码/登录限流/WS 票据不可用 |
| `ClawPetHigh5xxRate` | 5xx 占比 > 5% 持续 5m | warning | 用 `request_id` 查 backend JSON 日志与 Nginx access log；检查最近发布与 DB 慢查询 |
| `ClawPetHighP95Latency` | P95 > 2s 持续 5m | warning | 检查慢 SQL、热点宠物行锁、JVM GC、MySQL 连接数 |
| `ClawPetRateLimitedSpike` | 429 速率 > 1 r/s 持续 5m | warning | 检查 Nginx 日志来源 IP，判断是否暴力登录/爬虫，必要时封禁或调整 `limit_req` |
| `ClawPetJvmHeapHigh` | 堆使用率 > 90% 持续 10m | warning | 检查内存泄漏/大查询；必要时调大 `JAVA_OPTS -Xmx` 并重启 |
| `ClawPetJvmGcPauseHigh` | 平均 GC 暂停 > 500ms 持续 10m | warning | 检查堆大小与分配速率，分析 GC 日志 |
| `ClawPetHostDiskSpaceLow` | 根分区可用 < 15% 持续 10m | warning | 清理日志/旧备份（`RETENTION_DAYS`）、扩容磁盘 |
| `ClawPetHostMemoryHigh` | 主机内存使用率 > 90% 持续 10m | warning | 检查容器内存限制与泄漏进程，防止 OOM Kill |

### 5.3 告警响应流程

1. Alertmanager 收到告警 → Webhook/群通知（critical 1 小时重复，warning 4 小时重复）。
2. 先看 Grafana「Claw Pet 运行概览」定位是可用性、错误率、延迟还是资源问题。
3. 再看 `docker compose ps` 与 `logs --tail=200`；用 `X-Request-Id`/`request_id` 串联 Nginx 与后端日志。
4. 处理后在 Alertmanager 确认 resolved；如为误报，调整 `alerts.yml` 阈值并提交评审。
5. 影响用户的故障需在事后记录时间线、根因、修复与改进项。

---

## 6. 常见故障排查

| 现象 | 排查步骤 |
| --- | --- |
| 502 Bad Gateway | `backend`/`frontend` 容器是否运行；`docker compose logs backend`；`/actuator/health` 是否 UP；MySQL/Redis 是否健康 |
| 后端启动失败（Flyway） | 查看日志中 `FlywayException`/校验失败；确认 `DB_URL` 库名与账号权限；必要时用备份恢复到新库 |
| 登录 429 / 限流 | 检查 Nginx `auth_limit`（10 r/min）与后端登录失败 10 次/15 分钟限制；确认不是攻击；等待窗口或清理 Redis `login:fail:*`（谨慎） |
| 图片 404 / 上传后打不开 | 确认 `upload-data` 卷挂载与备份；`/profile/` 由 Nginx 转发到 backend；检查 `upload.path` |
| WebSocket 连接失败 | Nginx `/ws` 的 Upgrade/Connection 头；`/api/auth/ws-ticket` 是否 200；票据 60 秒一次性 |
| 证书过期/浏览器告警 | 检查 `openssl x509 -in deploy/nginx/certs/fullchain.pem -noout -dates`；续期后 `nginx -s reload` |
| 磁盘满 | `docker system df`、日志大小（json-file 限制）、备份目录保留天数、MySQL binlog（默认 7 天过期） |
| Grafana 无数据 | Prometheus Targets 是否 UP；`backend:8081/actuator/prometheus` 内网是否可达；Alertmanager 配置是否加载 |

---

## 7. 安全清单（上线前逐项确认）

- [ ] `.env.prod` 权限 600，未提交 git；`DB_PASSWORD`、`DB_ROOT_PASSWORD`、`REDIS_PASSWORD`、`JWT_SECRET`、`GRAFANA_ADMIN_PASSWORD` 均为强随机值。
- [ ] 防火墙仅开放 22/80/443；9090/9093/3000 仅绑定 127.0.0.1（SSH 隧道访问）。
- [ ] 正式 TLS 证书已部署并启用自动续期；HSTS/CSP/X-Frame-Options 等安全头在 `curl -I` 中可见。
- [ ] `prod` profile 下 `/swagger-ui/**`、`/v3/api-docs` 返回 404（应用 + Nginx 双层关闭）。
- [ ] 默认账号 `admin`/`user` 密码已修改或账号已按需删除；演示数据按需清理。
- [ ] MySQL 应用账号仅授权 `DB_NAME.*`（由 `deploy/mysql/init-app-user.sh` 创建）；root 仅容器内运维使用。
- [ ] 备份定时任务已配置并完成一次恢复演练；备份文件异地/异盘保存。
- [ ] Prometheus 所有 target 为 UP；Alertmanager Webhook 已替换为真实地址并测试一条告警（可用 `amtool` 或临时降低阈值验证）。
- [ ] 日志无敏感信息（不打印密码/JWT/PII）；`X-Request-Id` 在响应头与日志中可见。

---

## 8. Phase 3/4/5 新增运维事项（2026-12-30）

### 8.1 数据库迁移与表清单

- 新库/升级均通过 Flyway 执行 `V1`–`V4`（`V3__trust_loop.sql` 7 张信任闭环表、`V4__visit_appointment.sql` 探访预约表）；升级前**必须先备份**。
- 迁移完成后应核对：**24 张业务表 + `flyway_schema_history` = 25 张表**，`agreement_template` 至少 1 条生效模板；`flyway_schema_history` 中 V1–V4 的 `success=1`。
- 历史库（无 flyway 历史）按 `baseline-on-migrate=true, baseline-version=2` 会从 V3 开始迁移；若库中已有同名表需先人工确认结构一致。
- 备份/恢复演练时除原有 16 表外，额外核对 `agreement_template`、`adoption_agreement`、`followup_plan`、`audit_log`、`login_log`、`blacklist`、`notification_outbox`、`visit_appointment` 8 张表行数。

### 8.2 协议 PDF 与上传目录

- 协议 PDF 生成在 `upload.path/agreement/agreement-{applicationId}-{uuid}.pdf`，通过 `/profile/agreement/...` 访问；`upload-data` 卷/目录必须纳入备份。
- Linux 容器需安装中文字体（Noto Sans CJK / WQY），否则协议 PDF 中文可能显示为方块；启动日志会提示字体探测结果。
- 上传限制：宠物图 ≤10MB、头像 ≤2MB；Nginx `client_max_body_size 12m` 与后端 multipart 12MB 保持一致。

### 8.3 信任管理运维

- 回访提醒：`TrustScheduledTask` 默认每日 09:00 执行回访提醒（`trust.followup-remind-cron`），Outbox 每分钟处理（`trust.outbox-cron`）；也可由管理员在信任管理页手动触发 `POST /api/admin/followup-plans/run-reminders`。
- Outbox：默认 `LoggingOutboxSender` 仅记录日志（dev-mode）；生产接入短信/邮件网关后替换 Sender 并配置密钥。失败任务最多重试 3 次（指数退避），可在信任管理页手动重试。
- 审计/登录日志：查看实名详情会写 `VIEW_PII` 审计；建议按机构留存策略定期归档/清理，清理前备份。
- CSV 导入：导入前备份数据库；单次 ≤500 行/2MB；导入失败行按页面提示修正后重试（逐行提交，成功行不会回滚）。
- 数据重置/清理：`/api/admin/cleanup/**` 写操作需当前管理员密码；`reload-demo` 仅允许白名单 SQL；清理缓存使用 Redis `SCAN`，避免 `KEYS` 阻塞。

### 8.4 探访预约与深色模式

- 探访预约：每时段容量 3，管理员审核/登记到访；如机构需要调整时段或容量，修改 `VisitAppointmentServiceImpl` 中 `SLOTS`/`SLOT_CAPACITY` 并重新发布。
- 深色模式：纯前端 `html.dark` + localStorage（键 `clawpet_dark`），不影响后端；用户浏览器清除 localStorage 即恢复浅色。

### 8.5 告警补充建议

- 关注 `notification_outbox` 中 `status='failed'` 持续增长（可加 SQL 巡检或后续指标）。
- 关注审计日志中 `LOGIN_FAIL`/登录失败突增与 `VIEW_PII` 频率；异常时按安全事件流程处理。
- 关注 `upload/agreement` 磁盘占用与备份恢复校验（PDF 文件数与 `adoption_agreement.pdf_url` 非空数一致）。
