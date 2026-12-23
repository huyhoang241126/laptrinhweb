#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8900}"

echo "=== Phần A: Kiểm thử Rate Limit ở API Gateway (Token Bucket + chống giả X-Forwarded-For) ==="
echo "Gửi 25 yêu cầu nhanh tới POST /api/auth/login (mỗi lần 1 identifier khác nhau + X-Forwarded-For ngẫu nhiên)..."

GW_429=0
FIRST_RETRY=""
PREV_REMAINING=""
LAST_REMAINING=""
RUN_ID="$(date +%s)"

for i in $(seq 1 25); do
  HDR=$(mktemp)
  BODY=$(mktemp)
  SPOOF_IP="198.51.100.$(( (i * 7) % 250 + 1 ))"
  CODE=$(curl -sS -D "${HDR}" -o "${BODY}" -w "%{http_code}" -X POST "${BASE_URL}/api/auth/login" \
    -H "Content-Type: application/json" \
    -H "X-Forwarded-For: ${SPOOF_IP}" \
    -d "{\"identifier\":\"gw-rl-${RUN_ID}-${i}@cafe.local\",\"password\":\"WrongPass1\"}")
  REM=$(grep -i '^x-ratelimit-remaining:' "${HDR}" | tail -1 | awk '{print $2}' | tr -d '\r' || true)
  if [[ "${CODE}" == "429" ]]; then
    GW_429=$((GW_429 + 1))
    if [[ -z "${FIRST_RETRY}" ]]; then
      FIRST_RETRY=$(grep -i '^retry-after:' "${HDR}" | tail -1 | awk '{print $2}' | tr -d '\r' || true)
      PREV_REMAINING="${LAST_REMAINING}"
      echo "  Lần #${i} (X-Forwarded-For: ${SPOOF_IP}): HTTP 429 | Retry-After=${FIRST_RETRY} | X-RateLimit-Remaining trước đó=${PREV_REMAINING}"
      echo "  Body: $(cat "${BODY}")"
    fi
  else
    LAST_REMAINING="${REM}"
  fi
  rm -f "${HDR}" "${BODY}"
done

echo "Tổng số phản hồi 429 từ API Gateway: ${GW_429}/25"
[[ "${GW_429}" -gt 0 ]] || { echo "[FAIL] Gateway không trả 429 RATE_LIMITED"; exit 1; }

WAIT_SEC="${FIRST_RETRY:-2}"
[[ "${WAIT_SEC}" -gt 5 ]] && WAIT_SEC=5
echo "Chờ ${WAIT_SEC} giây cho token bucket nạp lại rồi gọi lại..."
sleep "$((WAIT_SEC + 1))"
AFTER_CODE=$(curl -sS -o /dev/null -w "%{http_code}" -X POST "${BASE_URL}/api/auth/login" \
  -H "Content-Type: application/json" \
  -d "{\"identifier\":\"gw-rl-${RUN_ID}-after@cafe.local\",\"password\":\"WrongPass1\"}")
echo "Sau khi chờ: HTTP ${AFTER_CODE} (kỳ vọng khác 429)"
[[ "${AFTER_CODE}" != "429" ]] || { echo "[FAIL] Vẫn bị 429 sau khi chờ Retry-After"; exit 1; }
echo "[PASS] Phần A — Gateway token bucket hoạt động & không bị qua mặt bởi X-Forwarded-For"

echo ""
echo "=== Phần B: Kiểm thử Khoá đăng nhập sai ở user-service (5 lần cùng identifier) ==="
LOCK_ID="lockout-${RUN_ID}@cafe.local"
LOCK_429=0
for i in $(seq 1 7); do
  sleep 1
  HDR=$(mktemp)
  BODY=$(mktemp)
  CODE=$(curl -sS -D "${HDR}" -o "${BODY}" -w "%{http_code}" -X POST "${BASE_URL}/api/auth/login" \
    -H "Content-Type: application/json" \
    -d "{\"identifier\":\"${LOCK_ID}\",\"password\":\"WrongPass1\"}")
  if [[ "${CODE}" == "429" ]]; then
    LOCK_429=$((LOCK_429 + 1))
    if [[ "${LOCK_429}" -eq 1 ]]; then
      RETRY=$(grep -i '^retry-after:' "${HDR}" | tail -1 | awk '{print $2}' | tr -d '\r' || true)
      echo "  Lần #${i}: HTTP 429 | Retry-After=${RETRY} | Body: $(cat "${BODY}")"
    fi
  fi
  rm -f "${HDR}" "${BODY}"
done
echo "Tổng số phản hồi 429 từ khoá tài khoản: ${LOCK_429}/7"
[[ "${LOCK_429}" -gt 0 ]] || { echo "[FAIL] Không thấy khoá đăng nhập sau 5 lần sai"; exit 1; }
echo "[PASS] Phần B — Khoá đăng nhập sai 5 lần hoạt động"
echo "=== [PASS] Rate-limit test S6 (cả Phần A & Phần B) đạt ==="
