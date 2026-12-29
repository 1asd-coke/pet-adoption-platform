#!/usr/bin/env bash
# ============================================================
# Claw Pet 备份脚本：MySQL 逻辑备份（gzip）+ 上传目录归档 + SHA-256 + 过期清理
#
# 用法（Git Bash / Linux 均可）：
#   DB_PASSWORD='***' DB_USER=root DB_NAME=claw_pet \
#     bash deploy/scripts/backup-db.sh
#
# 可选环境变量：
#   DB_HOST=127.0.0.1  DB_PORT=3306  DB_USER=root  DB_PASSWORD(必填)  DB_NAME=claw_pet
#   BACKUP_DIR=deploy/backups  RETENTION_DAYS=14
#   UPLOAD_DIR=claw-pet-server/upload  BACKUP_UPLOADS=true
#
# 说明：密码写入临时 defaults 文件（chmod 600），不出现在进程参数与日志中。
# ============================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"

DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-3306}"
DB_USER="${DB_USER:-root}"
DB_NAME="${DB_NAME:-claw_pet}"
: "${DB_PASSWORD:?请通过环境变量 DB_PASSWORD 提供数据库密码}"
BACKUP_DIR="${BACKUP_DIR:-$REPO_ROOT/deploy/backups}"
RETENTION_DAYS="${RETENTION_DAYS:-14}"
UPLOAD_DIR="${UPLOAD_DIR:-$REPO_ROOT/claw-pet-server/upload}"
BACKUP_UPLOADS="${BACKUP_UPLOADS:-true}"

mkdir -p "$BACKUP_DIR"
STAMP="$(date +%Y%m%d-%H%M%S)"
DB_FILE="$BACKUP_DIR/${DB_NAME}_${STAMP}.sql.gz"
UPLOAD_FILE="$BACKUP_DIR/uploads_${STAMP}.tar.gz"

CNF="$(mktemp)"
cleanup() { rm -f "$CNF"; }
trap cleanup EXIT
umask 077
cat > "$CNF" <<EOF
[client]
host=${DB_HOST}
port=${DB_PORT}
user=${DB_USER}
password=${DB_PASSWORD}
default-character-set=utf8mb4
EOF
# Git Bash 下 Windows 版 mysql 客户端不识别 /tmp 这类 MSYS 路径
if command -v cygpath >/dev/null 2>&1; then
  CNF="$(cygpath -m "$CNF")"
fi

sha256_of() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | awk '{print $1}'
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$1" | awk '{print $1}'
  else
    openssl dgst -sha256 "$1" | awk '{print $NF}'
  fi
}

echo "[backup] 开始备份数据库 ${DB_NAME} @ ${DB_HOST}:${DB_PORT} ..."
mysqldump --defaults-extra-file="$CNF" \
  --single-transaction --quick --no-tablespaces \
  --routines --triggers --events --set-gtid-purged=OFF \
  "$DB_NAME" | gzip -c > "${DB_FILE}.tmp"
mv "${DB_FILE}.tmp" "$DB_FILE"
gzip -t "$DB_FILE"
DB_SHA="$(sha256_of "$DB_FILE")"
printf '%s  %s\n' "$DB_SHA" "$(basename "$DB_FILE")" > "${DB_FILE}.sha256"
echo "[backup] 数据库备份完成：$(basename "$DB_FILE")（$(du -h "$DB_FILE" | awk '{print $1}')，sha256=${DB_SHA}）"

if [ "$BACKUP_UPLOADS" = "true" ] && [ -d "$UPLOAD_DIR" ]; then
  echo "[backup] 开始归档上传目录 ${UPLOAD_DIR} ..."
  tar -czf "${UPLOAD_FILE}.tmp" -C "$(dirname "$UPLOAD_DIR")" "$(basename "$UPLOAD_DIR")"
  mv "${UPLOAD_FILE}.tmp" "$UPLOAD_FILE"
  UP_SHA="$(sha256_of "$UPLOAD_FILE")"
  printf '%s  %s\n' "$UP_SHA" "$(basename "$UPLOAD_FILE")" > "${UPLOAD_FILE}.sha256"
  echo "[backup] 上传目录归档完成：$(basename "$UPLOAD_FILE")（$(du -h "$UPLOAD_FILE" | awk '{print $1}')，sha256=${UP_SHA}）"
else
  echo "[backup] 跳过上传目录归档（目录不存在或 BACKUP_UPLOADS=false）"
fi

if [ "$RETENTION_DAYS" -gt 0 ] 2>/dev/null; then
  echo "[backup] 清理超过 ${RETENTION_DAYS} 天的旧备份 ..."
  find "$BACKUP_DIR" -maxdepth 1 -type f \( -name '*.sql.gz' -o -name '*.tar.gz' -o -name '*.sha256' \) \
    -mtime +"$RETENTION_DAYS" -print -delete || true
fi

echo "[backup] 完成。备份目录：$BACKUP_DIR"
