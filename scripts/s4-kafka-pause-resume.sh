#!/usr/bin/env bash
set -euo pipefail

# S4 (Lab 3): Tạm dừng và nối lại Kafka consumer của notification-service
# Yêu cầu: Docker Compose Tầng 1 đang chạy với DEMO_ENDPOINTS=true

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "${ROOT_DIR}"
source .env

BASE_URL="${BASE_URL:-http://localhost:8900}"
SEED_PASS="${SEED_PASS:-Demo@1234}"
LISTENER_ID="notification-order-consumer"

echo "=== S4 (Lab 3): Tạm dừng & nối lại Kafka consumer (${LISTENER_ID}) ==="

CASHIER_TOKEN=$(curl -fsS -X POST "${BASE_URL}/api/auth/login" \
  -H "Content-Type: application/json" \
  -d "{\"identifier\":\"cashier@cafe.local\",\"password\":\"${SEED_PASS}\"}" | jq -r '.tokens.accessToken')

PRODUCT_ID=$(curl -fsS "${BASE_URL}/api/products?size=1" | jq -r '.content[0].id')
SELECTIONS_JSON=$(curl -fsS "${BASE_URL}/api/products/${PRODUCT_ID}" | jq -c '[.optionGroups[] | select(.required == true) | {groupId: .id, optionIds: [(.options[] | select(.available == true and .isDefault == true) | .id) // (.options[] | select(.available == true) | .id)] | .[0:1]}]')

echo "1. Tạm dừng consumer ${LISTENER_ID} trong notification-service..."
docker compose exec -T notification-service curl -fsS -X POST \
  -H "X-Internal-Secret: ${INTERNAL_SECRET}" \
  "http://localhost:8814/internal/admin/consumers/${LISTENER_ID}/pause"
echo ""

echo "2. Tạo 5 đơn hàng khách (PICKUP hoặc POS) trong lúc consumer tạm dừng..."
for i in $(seq 1 5); do
  curl -fsS -X POST "${BASE_URL}/api/staff/orders" \
    -H "Authorization: Bearer ${CASHIER_TOKEN}" \
    -H "Content-Type: application/json" \
    -H "Idempotency-Key: s4-order-$(date +%s)-${i}" \
    -d "{\"channel\":\"POS\",\"serviceType\":\"TAKE_AWAY\",\"tableToken\":null,\"tableId\":null,\"pickupSlotStart\":null,\"delivery\":null,\"items\":[{\"productId\":${PRODUCT_ID},\"quantity\":1,\"selections\":${SELECTIONS_JSON},\"note\":\"s4-${i}\"}],\"voucherCode\":null,\"usePoints\":0,\"paymentMethod\":\"CASH\",\"customerPhone\":null,\"customerName\":\"S4 Test ${i}\",\"note\":null}" >/dev/null
done
sleep 3

echo "3. Kiểm tra lag bằng kafka-consumer-groups.sh --describe (kỳ vọng LAG >= 5):"
LAG_BEFORE=$(docker compose exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh \
  --bootstrap-server localhost:9092 --describe --group notification-service)
echo "${LAG_BEFORE}"
TOTAL_LAG=$(echo "${LAG_BEFORE}" | awk '$2 == "order.events" && $6 ~ /^[0-9]+$/ {s+=$6} END {print s+0}')
echo "Tổng lag trên order.events khi tạm dừng: ${TOTAL_LAG}"
[[ "${TOTAL_LAG}" -ge 5 ]] || { echo "[FAIL] Lag chưa đạt >= 5 (thực tế: ${TOTAL_LAG})"; exit 1; }

echo "4. Mở SSE và nối lại consumer ${LISTENER_ID}..."
SSE_OUT=$(mktemp)
timeout 10 curl -sS -N "${BASE_URL}/api/realtime/stream" \
  -H "Authorization: Bearer ${CASHIER_TOKEN}" \
  -H "Accept: text/event-stream" > "${SSE_OUT}" 2>/dev/null &
SSE_PID=$!
sleep 1

docker compose exec -T notification-service curl -fsS -X POST \
  -H "X-Internal-Secret: ${INTERNAL_SECRET}" \
  "http://localhost:8814/internal/admin/consumers/${LISTENER_ID}/resume"
echo ""
sleep 5

echo "5. Kiểm tra lag sau khi nối lại (kỳ vọng 0):"
LAG_AFTER=$(docker compose exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh \
  --bootstrap-server localhost:9092 --describe --group notification-service)
echo "${LAG_AFTER}"
TOTAL_LAG_AFTER=$(echo "${LAG_AFTER}" | awk '$2 == "order.events" && $6 ~ /^[0-9]+$/ {s+=$6} END {print s+0}')
wait "${SSE_PID}" 2>/dev/null || true
rm -f "${SSE_OUT}"

[[ "${TOTAL_LAG_AFTER}" -eq 0 ]] || { echo "[FAIL] Lag sau khi resume chưa về 0 (${TOTAL_LAG_AFTER})"; exit 1; }
echo "=== [PASS] S4 (Lab 3): Pause/Resume consumer thành công (lag ${TOTAL_LAG} -> 0) ==="

