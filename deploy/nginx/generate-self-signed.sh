#!/usr/bin/env bash
# ============================================================
# 生成自签名证书（仅用于内网测试/staging/本地验证，生产请用正式证书）
# 用法：bash deploy/nginx/generate-self-signed.sh <输出目录> [域名]
# 产物：fullchain.pem（证书） + privkey.pem（私钥，chmod 600）
# ============================================================
set -euo pipefail

OUT_DIR="${1:-deploy/nginx/certs}"
DOMAIN="${2:-localhost}"

mkdir -p "$OUT_DIR"
chmod 700 "$OUT_DIR"

# Git Bash 下的 Windows 版 openssl 不识别 /tmp 这类 MSYS 路径，转成混合路径（C:/...）
if command -v cygpath >/dev/null 2>&1; then
  OUT_DIR_NATIVE="$(cygpath -m "$OUT_DIR")"
else
  OUT_DIR_NATIVE="$OUT_DIR"
fi

openssl req -x509 -nodes -newkey rsa:2048 -days 365 \
  -keyout "${OUT_DIR_NATIVE}/privkey.pem" \
  -out "${OUT_DIR_NATIVE}/fullchain.pem" \
  -subj "/C=CN/O=ClawPet/CN=${DOMAIN}" \
  -addext "subjectAltName=DNS:${DOMAIN},DNS:localhost,IP:127.0.0.1" >/dev/null 2>&1

chmod 600 "$OUT_DIR/privkey.pem"
chmod 644 "$OUT_DIR/fullchain.pem"

echo "[generate-self-signed] 已生成自签名证书：$OUT_DIR/fullchain.pem / privkey.pem（CN=${DOMAIN}，365 天）"
echo "[generate-self-signed] 提示：生产环境请使用 Let's Encrypt 或云厂商证书，替换这两个文件后 nginx -s reload。"
