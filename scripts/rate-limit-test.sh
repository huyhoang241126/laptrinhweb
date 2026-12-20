#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8900}"
echo "=== Rate Limit Test (S6): 30 rapid login requests from same IP ==="

COUNT_429=0
FIRST_RETRY=""

for i in $(seq 1 30); do
  HDR=$(mktemp)
  BODY=$(mktemp)
  CODE=$(curl -sS -D "${HDR}" -o "${BODY}" -w "%{http_code}" -X POST "${BASE_URL}/api/auth/login" \
    -H "Content-Type: application/json" \
    -d '{"identifier":"ratelimit-probe@cafe.local","password":"WrongPassword1"}')
  if [[ "${CODE}" == "429" ]]; then
    COUNT_429=$((COUNT_429 + 1))
    if [[ -z "${FIRST_RETRY}" ]]; then
      FIRST_RETRY=$(grep -i '^retry-after:' "${HDR}" | awk '{print $2}' | tr -d '\r')
      echo "Lần #${i}: HTTP 429, Retry-After=${FIRST_RETRY}, body=$(cat "${BODY}")"
    fi
  fi
  rm -f "${HDR}" "${BODY}"
done

echo "Tổng số phản hồi 429: ${COUNT_429}/30"
[[ "${COUNT_429}" -gt 0 ]] || { echo "[FAIL] Không thấy 429 RATE_LIMITED"; exit 1; }
echo "=== [PASS] Rate-limit test S6 đạt ==="

