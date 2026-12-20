#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8900}"
SEED_PASS="${SEED_PASS:-Demo@1234}"

echo "=== Fault Tolerance & Recovery Test (S3): Stop & Restart payment-service ==="

CASHIER_TOKEN=$(curl -fsS -X POST "${BASE_URL}/api/auth/login" \
  -H "Content-Type: application/json" \
  -d "{\"identifier\":\"cashier@cafe.local\",\"password\":\"${SEED_PASS}\"}" | jq -r '.tokens.accessToken')

PRODUCT_ID=$(curl -fsS "${BASE_URL}/api/products?size=1" | jq -r '.content[0].id')
SELECTIONS_JSON=$(curl -fsS "${BASE_URL}/api/products/${PRODUCT_ID}" | jq -c '[.optionGroups[] | select(.required == true) | {groupId: .id, optionIds: [(.options[] | select(.available == true and .isDefault == true) | .id) // (.options[] | select(.available == true) | .id)] | .[0:1]}]')

echo "1. Tạo đơn POS trước khi dừng payment-service..."
ORDER_RES=$(curl -fsS -X POST "${BASE_URL}/api/staff/orders" \
  -H "Authorization: Bearer ${CASHIER_TOKEN}" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: killtest-order-$(date +%s)" \
  -d "{\"channel\":\"POS\",\"serviceType\":\"TAKE_AWAY\",\"tableToken\":null,\"tableId\":null,\"pickupSlotStart\":null,\"delivery\":null,\"items\":[{\"productId\":${PRODUCT_ID},\"quantity\":1,\"selections\":${SELECTIONS_JSON},\"note\":\"kill-test\"}],\"voucherCode\":null,\"usePoints\":0,\"paymentMethod\":\"CASH\",\"customerPhone\":null,\"customerName\":\"Kill Test\",\"note\":null}")
ORDER_ID=$(echo "${ORDER_RES}" | jq -r '.id')
ORDER_TOTAL=$(echo "${ORDER_RES}" | jq -r '.total')
echo "   Đã tạo đơn #${ORDER_ID}, tổng ${ORDER_TOTAL} VND"

echo "2. Dừng payment-service và chờ 18 giây cho Eureka cập nhật..."
docker compose stop payment-service
sleep 18

echo "3. Thử thanh toán khi payment-service đang tắt (kỳ vọng 503 SERVICE_UNAVAILABLE)..."
ERR_BODY=$(mktemp)
HTTP_CODE=$(curl -sS -o "${ERR_BODY}" -w "%{http_code}" -X POST "${BASE_URL}/api/payments/orders/${ORDER_ID}/pay" \
  -H "Authorization: Bearer ${CASHIER_TOKEN}" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: killtest-pay-fail-$(date +%s)" \
  -d "{\"method\":\"CASH\",\"billId\":null,\"tendered\":${ORDER_TOTAL},\"reference\":null}")
echo "   HTTP=${HTTP_CODE}, body=$(cat "${ERR_BODY}")"
[[ "${HTTP_CODE}" == "503" ]] || { echo "[FAIL] Kỳ vọng 503, nhận ${HTTP_CODE}"; rm -f "${ERR_BODY}"; exit 1; }
rm -f "${ERR_BODY}"

echo "4. Bật lại payment-service và chờ healthy + Eureka UP..."
docker compose start payment-service
for i in $(seq 1 40); do
  if docker compose ps payment-service | grep -q "(healthy)" \
     && curl -fsS "${BASE_URL}/api/system/features" | jq -e '.services["payment-service"] == "UP"' >/dev/null 2>&1; then
    break
  fi
  sleep 3
done
sleep 5

echo "5. Thử thanh toán lại sau khi payment-service hồi phục..."
PAY_RES=$(curl -fsS -X POST "${BASE_URL}/api/payments/orders/${ORDER_ID}/pay" \
  -H "Authorization: Bearer ${CASHIER_TOKEN}" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: killtest-pay-ok-$(date +%s)" \
  -d "{\"method\":\"CASH\",\"billId\":null,\"tendered\":${ORDER_TOTAL},\"reference\":null}")
echo "   Thanh toán thành công: status=$(echo "${PAY_RES}" | jq -r '.status'), invoice=$(echo "${PAY_RES}" | jq -r '.invoiceNumber')"
echo "=== [PASS] Kill-test S3 đạt ==="

