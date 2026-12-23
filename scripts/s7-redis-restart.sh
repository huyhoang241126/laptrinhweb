#!/usr/bin/env bash
set -euo pipefail

# S7: Redis khởi động lại (AOF giữ giỏ + fail-open khi Redis tắt)

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "${ROOT_DIR}"

BASE_URL="${BASE_URL:-http://localhost:8900}"
SEED_PASS="${SEED_PASS:-Demo@1234}"

echo "=== S7: Redis restart (AOF persistence & fail-open) ==="

CUST_TOKEN=$(curl -fsS -X POST "${BASE_URL}/api/auth/login" \
  -H "Content-Type: application/json" \
  -d "{\"identifier\":\"customer@cafe.local\",\"password\":\"${SEED_PASS}\"}" | jq -r '.tokens.accessToken')

PRODUCT_ID=$(curl -fsS "${BASE_URL}/api/products?size=1" | jq -r '.content[0].id')
SELECTIONS_JSON=$(curl -fsS "${BASE_URL}/api/products/${PRODUCT_ID}" | jq -c '[.optionGroups[] | select(.required == true) | {groupId: .id, optionIds: [(.options[] | select(.available == true and .isDefault == true) | .id) // (.options[] | select(.available == true) | .id)] | .[0:1]}]')

echo "1. Thêm món vào giỏ hàng của khách..."
curl -fsS -X POST "${BASE_URL}/api/cart/items" \
  -H "Authorization: Bearer ${CUST_TOKEN}" \
  -H "Content-Type: application/json" \
  -d "{\"productId\":${PRODUCT_ID},\"quantity\":2,\"selections\":${SELECTIONS_JSON},\"note\":\"s7-aof\"}" >/dev/null
COUNT_BEFORE=$(curl -fsS "${BASE_URL}/api/cart" -H "Authorization: Bearer ${CUST_TOKEN}" | jq -r '.itemCount')
echo "   Số món trong giỏ trước restart: ${COUNT_BEFORE}"

echo "2. Dừng Redis: kiểm tra đọc thực đơn vẫn 200, tạo đơn ra 503, gateway ghi WARN gateway_redis_failopen..."
docker compose stop redis
sleep 2
MENU_CODE=$(curl -sS -o /dev/null -w "%{http_code}" "${BASE_URL}/api/products?size=2")
ORDER_CODE=$(curl -sS -o /dev/null -w "%{http_code}" -X POST "${BASE_URL}/api/orders" \
  -H "Authorization: Bearer ${CUST_TOKEN}" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: s7-down-$(date +%s)" \
  -d '{"channel":"PICKUP","pickupSlotStart":"2026-12-21T15:00:00+07:00","usePoints":0}')
echo "   Khi Redis tắt: GET /api/products=${MENU_CODE} (kỳ vọng 200), POST /api/orders=${ORDER_CODE} (kỳ vọng 503)"
[[ "${MENU_CODE}" == "200" ]] || { docker compose start redis; echo "[FAIL] Menu hỏng khi Redis tắt"; exit 1; }
[[ "${ORDER_CODE}" == "503" ]] || { docker compose start redis; echo "[FAIL] Tạo đơn không trả 503 khi Redis tắt"; exit 1; }

echo "3. Bật lại Redis và kiểm tra giỏ hàng vẫn còn nhờ AOF..."
docker compose start redis
for i in $(seq 1 20); do
  if docker compose ps redis | grep -q "(healthy)"; then break; fi
  sleep 2
done
sleep 3
COUNT_AFTER=$(curl -fsS "${BASE_URL}/api/cart" -H "Authorization: Bearer ${CUST_TOKEN}" | jq -r '.itemCount')
echo "   Số món trong giỏ sau restart: ${COUNT_AFTER}"
[[ "${COUNT_AFTER}" == "${COUNT_BEFORE}" ]] || { echo "[FAIL] Mất giỏ sau restart Redis"; exit 1; }

echo "4. Kiểm tra log WARN fail-open ở api-gateway:"
docker compose logs --since 60s api-gateway | grep -i "fail-open" | tail -3 || true
echo "=== [PASS] S7: Redis AOF & fail-open đạt ==="

