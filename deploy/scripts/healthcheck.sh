#!/usr/bin/env bash
# ============================================================
# Claw Pet 健康检查脚本（可接入 cron / 负载均衡 / 监控探针）
# 用法：
#   bash deploy/scripts/healthcheck.sh
#   HEALTH_URL=https://clawpet.example.com/actuator/health INSECURE_TLS=1 bash deploy/scripts/healthcheck.sh
# 退出码：0 健康；非 0 异常
# ============================================================
set -euo pipefail

HEALTH_URL="${HEALTH_URL:-http://127.0.0.1:8081/actuator/health}"
PROMETHEUS_URL="${PROMETHEUS_URL:-}"
CURL_OPTS=(-fsS --max-time 5)
if [ "${INSECURE_TLS:-0}" = "1" ]; then
  CURL_OPTS+=(-k)
fi

BODY="$(curl "${CURL_OPTS[@]}" "$HEALTH_URL" 2>&1)" || {
  echo "[healthcheck] FAIL: 无法访问 ${HEALTH_URL}: ${BODY}" >&2
  exit 1
}

if printf '%s' "$BODY" | grep -q '"status":"UP"'; then
  echo "[healthcheck] OK: ${HEALTH_URL} -> UP"
else
  echo "[healthcheck] FAIL: ${HEALTH_URL} 返回非 UP: ${BODY}" >&2
  exit 1
fi

if [ -n "$PROMETHEUS_URL" ]; then
  if curl "${CURL_OPTS[@]}" -o /dev/null "$PROMETHEUS_URL"; then
    echo "[healthcheck] OK: ${PROMETHEUS_URL} 可访问"
  else
    echo "[healthcheck] FAIL: ${PROMETHEUS_URL} 不可访问" >&2
    exit 1
  fi
fi
