#!/usr/bin/env bash
set -euo pipefail

# S10: Tắt êm (graceful shutdown) của order-service
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "${ROOT_DIR}"

BASE_URL="${BASE_URL:-http://localhost:8900}"
SEED_PASS="${SEED_PASS:-Demo@1234}"

echo "=== S10: Graceful Shutdown (order-service) ==="

CASHIER_TOKEN=$(curl -fsS -X POST "${BASE_URL}/api/auth/login" \
  -H "Content-Type: application/json" \
  -d "{\"identifier\":\"cashier@cafe.local\",\"password\":\"${SEED_PASS}\"}" | jq -r '.tokens.accessToken')

echo "1. Gửi đồng thời yêu cầu GET /api/staff/orders và lệnh docker compose stop order-service..."
REQ_OUT=$(mktemp)
curl -sS -o /dev/null -w "%{http_code}" "${BASE_URL}/api/staff/orders?size=5" \
  -H "Authorization: Bearer ${CASHIER_TOKEN}" > "${REQ_OUT}" &
REQ_PID=$!

docker compose stop order-service
wait "${REQ_PID}" || true
INFLIGHT_CODE=$(cat "${REQ_OUT}")
rm -f "${REQ_OUT}"
echo "   Yêu cầu đang chạy lúc stop: HTTP ${INFLIGHT_CODE}"

echo "2. Kiểm tra log tắt êm (Commencing graceful shutdown):"
docker compose logs --tail=30 order-service | grep -iE "graceful|shutdown" | tail -5 || true

echo "3. Gửi yêu cầu mới khi order-service đã dừng (kỳ vọng 503):"
sleep 16
DOWN_CODE=$(curl -sS -o /dev/null -w "%{http_code}" "${BASE_URL}/api/staff/orders?size=1" \
  -H "Authorization: Bearer ${CASHIER_TOKEN}")
echo "   Yêu cầu khi order-service dừng: HTTP ${DOWN_CODE}"

echo "4. Bật lại order-service..."
docker compose start order-service
for i in $(seq 1 30); do
  if docker compose ps order-service | grep -q "(healthy)"; then break; fi
  sleep 3
done

[[ "${INFLIGHT_CODE}" == "200" && "${DOWN_CODE}" == "503" ]] \
  || { echo "[FAIL] Kết quả không khớp (inflight=${INFLIGHT_CODE}, down=${DOWN_CODE})"; exit 1; }
echo "=== [PASS] S10: Graceful shutdown đạt ==="

