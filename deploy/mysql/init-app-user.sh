#!/bin/sh
# ============================================================
# MySQL 首次初始化：创建最小权限应用账号（仅授权当前业务库）
# 由 mysql:8.0 官方镜像在数据卷为空时自动执行。
# 环境变量：MYSQL_ROOT_PASSWORD / MYSQL_DATABASE / MYSQL_APP_USER / MYSQL_APP_PASSWORD
# ============================================================
set -eu

: "${MYSQL_DATABASE:?MYSQL_DATABASE is required}"
: "${MYSQL_APP_USER:?MYSQL_APP_USER is required}"
: "${MYSQL_APP_PASSWORD:?MYSQL_APP_PASSWORD is required}"

mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" <<SQL
CREATE USER IF NOT EXISTS '${MYSQL_APP_USER}'@'%' IDENTIFIED BY '${MYSQL_APP_PASSWORD}';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP, REFERENCES, CREATE TEMPORARY TABLES, LOCK TABLES
  ON \`${MYSQL_DATABASE}\`.* TO '${MYSQL_APP_USER}'@'%';
FLUSH PRIVILEGES;
SQL

echo "[init-app-user] 已创建应用账号 ${MYSQL_APP_USER}（仅授权 ${MYSQL_DATABASE}.*）"
