#!/usr/bin/env bash
# ============================================================
# Claw Pet 恢复脚本：把 gzip 备份恢复到一个指定数据库（默认拒绝覆盖源库）
#
# 用法：
#   DB_PASSWORD='***' bash deploy/scripts/restore-db.sh <backup.sql.gz> <target_db>
#
# 示例（恢复演练，不碰演示库）：
#   DB_PASSWORD='***' bash deploy/scripts/restore-db.sh deploy/backups/claw_pet_xxx.sql.gz claw_pet_restore_drill
#
# 安全阀：
#   - 目标库与 DB_NAME（默认 claw_pet）同名时必须显式设置 ALLOW_OVERWRITE=yes
#   - 设置 RECREATE=yes 时先 DROP 再 CREATE 目标库（仅用于演练/重建）
# 可选环境变量：DB_HOST DB_PORT DB_USER DB_PASSWORD(必填) DB_NAME
# ============================================================
set -euo pipefail

if [ "$#" -lt 2 ]; then
  echo "用法: DB_PASSWORD='***' bash $0 <backup.sql.gz> <target_db>" >&2
  exit 2
fi

BACKUP_FILE="$1"
TARGET_DB="$2"

DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-3306}"
DB_USER="${DB_USER:-root}"
DB_NAME="${DB_NAME:-claw_pet}"
: "${DB_PASSWORD:?请通过环境变量 DB_PASSWORD 提供数据库密码}"

[ -f "$BACKUP_FILE" ] || { echo "[restore] 备份文件不存在: $BACKUP_FILE" >&2; exit 1; }
gzip -t "$BACKUP_FILE" || { echo "[restore] 备份文件 gzip 校验失败: $BACKUP_FILE" >&2; exit 1; }
[[ "$TARGET_DB" =~ ^[A-Za-z0-9_]+$ ]] || { echo "[restore] 目标库名只允许字母数字下划线: $TARGET_DB" >&2; exit 1; }

if [ "$TARGET_DB" = "$DB_NAME" ] && [ "${ALLOW_OVERWRITE:-no}" != "yes" ]; then
  echo "[restore] 拒绝直接恢复到源库 ${DB_NAME}；如确认要覆盖请设置 ALLOW_OVERWRITE=yes（建议先备份）。" >&2
  exit 1
fi

if [ -f "${BACKUP_FILE}.sha256" ]; then
  EXPECTED="$(awk '{print $1}' "${BACKUP_FILE}.sha256")"
  if command -v sha256sum >/dev/null 2>&1; then
    ACTUAL="$(sha256sum "$BACKUP_FILE" | awk '{print $1}')"
  elif command -v shasum >/dev/null 2>&1; then
    ACTUAL="$(shasum -a 256 "$BACKUP_FILE" | awk '{print $1}')"
  else
    ACTUAL="$(openssl dgst -sha256 "$BACKUP_FILE" | awk '{print $NF}')"
  fi
  if [ "$EXPECTED" != "$ACTUAL" ]; then
    echo "[restore] SHA-256 校验失败：期望 $EXPECTED，实际 $ACTUAL" >&2
    exit 1
  fi
  echo "[restore] SHA-256 校验通过"
fi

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
if command -v cygpath >/dev/null 2>&1; then
  CNF="$(cygpath -m "$CNF")"
fi

if [ "${RECREATE:-no}" = "yes" ]; then
  echo "[restore] 重建目标库 ${TARGET_DB} ..."
  mysql --defaults-extra-file="$CNF" -e "DROP DATABASE IF EXISTS \`${TARGET_DB}\`; CREATE DATABASE \`${TARGET_DB}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
else
  mysql --defaults-extra-file="$CNF" -e "CREATE DATABASE IF NOT EXISTS \`${TARGET_DB}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
fi

echo "[restore] 开始恢复 $(basename "$BACKUP_FILE") -> ${TARGET_DB} ..."
gzip -dc "$BACKUP_FILE" | mysql --defaults-extra-file="$CNF" "$TARGET_DB"

echo "[restore] 恢复完成，核对表数量与关键数据："
mysql --defaults-extra-file="$CNF" -N "$TARGET_DB" -e "
  SELECT CONCAT('tables=', COUNT(*)) FROM information_schema.tables WHERE table_schema = DATABASE();
  SELECT CONCAT('users=', COUNT(*)) FROM users;
  SELECT CONCAT('pets=', COUNT(*)) FROM pet_info;
  SELECT CONCAT('applications=', COUNT(*)) FROM adopt_application;
  SELECT CONCAT('records=', COUNT(*)) FROM adopt_record;
"
echo "[restore] 完成。"
