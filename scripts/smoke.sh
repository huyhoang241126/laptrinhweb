#!/usr/bin/env bash
set -euo pipefail

TIER="${1:-1}"
BASE_URL="${BASE_URL:-http://localhost:8900}"
SEED_PASS="${SEED_PASS:-Demo@1234}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

PASS_COUNT=0
FAIL_COUNT=0

pass() {
  echo "[PASS] $1"
  PASS_COUNT=$((PASS_COUNT + 1))
}

fail() {
  echo "[FAIL] $1" >&2
  FAIL_COUNT=$((FAIL_COUNT + 1))
  exit 1
}

command -v curl >/dev/null || fail "Thiếu curl"
command -v jq >/dev/null || fail "Thiếu jq"

echo "=== Mộc Coffee Smoke Test (Tier ${TIER}, Gateway=${BASE_URL}) ==="

# 0. Verify Frontend Nginx serves real React app (id="root") & /healthz
FRONTEND_URL="${FRONTEND_URL:-http://localhost:8080}"
FE_HTML=$(curl -fsS "${FRONTEND_URL}/") || fail "0. Frontend ${FRONTEND_URL} không phản hồi"
echo "${FE_HTML}" | grep -q 'id="root"' || fail "0. Frontend ${FRONTEND_URL} không có id=\"root\" (đang dùng trang tạm?)"
curl -fsS "${FRONTEND_URL}/healthz" | grep -q "ok" || fail "0. Frontend /healthz thất bại"
pass "0. Frontend Nginx (${FRONTEND_URL}) phục vụ React app thật (có id=\"root\" và /healthz)"

# 1. Wait for /api/system/features and verify tier flags
FEATURES_JSON=""
for i in $(seq 1 30); do
  if FEATURES_JSON=$(curl -fsS "${BASE_URL}/api/system/features" 2>/dev/null); then
    break
  fi
  sleep 2
done
[[ -n "${FEATURES_JSON}" ]] || fail "1. GET /api/system/features không phản hồi"

KDS_ON=$(echo "${FEATURES_JSON}" | jq -r '.features.kds')
PAY_ON=$(echo "${FEATURES_JSON}" | jq -r '.features.payments')
REP_ON=$(echo "${FEATURES_JSON}" | jq -r '.features.reports')
[[ "${KDS_ON}" == "true" && "${PAY_ON}" == "true" && "${REP_ON}" == "true" ]] \
  || fail "1. Tính năng tầng 1 chưa bật đủ: ${FEATURES_JSON}"

if [[ "${TIER}" == "1" ]]; then
  INV_ON=$(echo "${FEATURES_JSON}" | jq -r '.features.inventory')
  HR_ON=$(echo "${FEATURES_JSON}" | jq -r '.features.hr')
  [[ "${INV_ON}" == "false" && "${HR_ON}" == "false" ]] \
    || fail "1. Tier 1 không được bật inventory/hr: ${FEATURES_JSON}"
fi
pass "1. GET /api/system/features khớp Tier ${TIER}"

# 2. Login demo accounts and verify perms
login() {
  local id="$1"
  curl -fsS -X POST "${BASE_URL}/api/auth/login" \
    -H "Content-Type: application/json" \
    -d "{\"identifier\":\"${id}\",\"password\":\"${SEED_PASS}\"}"
}

OWNER_RES=$(login "admin@cafe.local") || fail "2. Đăng nhập OWNER thất bại"
OWNER_TOKEN=$(echo "${OWNER_RES}" | jq -r '.tokens.accessToken')
echo "${OWNER_RES}" | jq -e '.user.perms | index("REPORT_VIEW") != null' >/dev/null || fail "2. OWNER thiếu REPORT_VIEW"

CASHIER_RES=$(login "cashier@cafe.local") || fail "2. Đăng nhập CASHIER thất bại"
CASHIER_TOKEN=$(echo "${CASHIER_RES}" | jq -r '.tokens.accessToken')
echo "${CASHIER_RES}" | jq -e '.user.perms | index("PAYMENT_TAKE") != null' >/dev/null || fail "2. CASHIER thiếu PAYMENT_TAKE"

BARISTA_RES=$(login "barista@cafe.local") || fail "2. Đăng nhập BARISTA thất bại"
BARISTA_TOKEN=$(echo "${BARISTA_RES}" | jq -r '.tokens.accessToken')
echo "${BARISTA_RES}" | jq -e '.user.perms | index("ORDER_KDS") != null' >/dev/null || fail "2. BARISTA thiếu ORDER_KDS"

CUST_RES=$(login "customer@cafe.local") || fail "2. Đăng nhập CUSTOMER thất bại"
CUST_TOKEN=$(echo "${CUST_RES}" | jq -r '.tokens.accessToken')
[[ -n "${CUST_TOKEN}" && "${CUST_TOKEN}" != "null" ]] || fail "2. CUSTOMER không nhận được accessToken"
pass "2. Đăng nhập đủ 4 vai trò mẫu và kiểm tra perms"

# 3. GET /api/products & verify X-Instance-Id
HDR_FILE=$(mktemp)
PROD_JSON=$(curl -fsS -D "${HDR_FILE}" "${BASE_URL}/api/products?size=5") || fail "3. GET /api/products thất bại"
INSTANCE_ID=$(grep -i '^x-instance-id:' "${HDR_FILE}" | tail -1 | awk '{print $2}' | tr -d '\r')
rm -f "${HDR_FILE}"
[[ -n "${INSTANCE_ID}" ]] || fail "3. Thiếu header X-Instance-Id trên GET /api/products"
PRODUCT_ID=$(echo "${PROD_JSON}" | jq -r '.content[0].id')
[[ -n "${PRODUCT_ID}" && "${PRODUCT_ID}" != "null" ]] || fail "3. Thực đơn rỗng"
PRODUCT_DETAIL=$(curl -fsS "${BASE_URL}/api/products/${PRODUCT_ID}")
# Build valid selections for required option groups
SELECTIONS_JSON=$(echo "${PRODUCT_DETAIL}" | jq -c '[.optionGroups[] | select(.required == true) | {groupId: .id, optionIds: [(.options[] | select(.available == true and .isDefault == true) | .id) // (.options[] | select(.available == true) | .id)] | .[0:1]}]')
pass "3. GET /api/products trả món #${PRODUCT_ID} từ instance ${INSTANCE_ID}"

# Record baseline owner revenue before creating order
TODAY=$(TZ=Asia/Ho_Chi_Minh date +%Y-%m-%d)
REV_BEFORE=$(curl -fsS "${BASE_URL}/api/reports/overview?from=${TODAY}&to=${TODAY}" \
  -H "Authorization: Bearer ${OWNER_TOKEN}" | jq -r '.revenue // 0')

# 4. Guest QR login + cart + create order + Idempotency replay
TABLE_ID=$(curl -fsS "${BASE_URL}/api/store/tables" \
  -H "Authorization: Bearer ${OWNER_TOKEN}" | jq -r 'map(select(.status == "EMPTY" and .mergedIntoId == null)) | .[0].id')
[[ -n "${TABLE_ID}" && "${TABLE_ID}" != "null" ]] || fail "4. Không còn bàn EMPTY để thử QR"

QR_TOKEN=$(curl -fsS "${BASE_URL}/api/store/tables/${TABLE_ID}/qr" \
  -H "Authorization: Bearer ${OWNER_TOKEN}" | jq -r '.qrToken')
[[ -n "${QR_TOKEN}" && "${QR_TOKEN}" != "null" ]] || fail "4. Không lấy được qrToken cho bàn #${TABLE_ID}"

GUEST_RES=$(curl -fsS -X POST "${BASE_URL}/api/auth/guest" \
  -H "Content-Type: application/json" \
  -d "{\"tableToken\":\"${QR_TOKEN}\"}") || fail "4. POST /api/auth/guest thất bại"
GUEST_TOKEN=$(echo "${GUEST_RES}" | jq -r '.tokens.accessToken')

curl -fsS -X POST "${BASE_URL}/api/cart/items" \
  -H "Authorization: Bearer ${GUEST_TOKEN}" \
  -H "Content-Type: application/json" \
  -d "{\"productId\":${PRODUCT_ID},\"quantity\":1,\"selections\":${SELECTIONS_JSON},\"note\":\"smoke test\"}" >/dev/null \
  || fail "4. Thêm món vào giỏ GUEST thất bại"

# 5. Start SSE listener for cashier BEFORE creating order
SSE_OUT=$(mktemp)
timeout 8 curl -sS -N "${BASE_URL}/api/realtime/stream" \
  -H "Authorization: Bearer ${CASHIER_TOKEN}" \
  -H "Accept: text/event-stream" > "${SSE_OUT}" 2>/dev/null &
SSE_PID=$!
sleep 1

IDEM_KEY="smoke-$(date +%s)-$RANDOM"
ORDER_BODY="{\"channel\":\"QR_TABLE\",\"serviceType\":null,\"tableToken\":\"${QR_TOKEN}\",\"tableId\":null,\"pickupSlotStart\":null,\"delivery\":null,\"items\":null,\"voucherCode\":null,\"usePoints\":0,\"paymentMethod\":\"CASH\",\"customerPhone\":null,\"customerName\":null,\"note\":\"smoke\"}"

ORDER_1=$(curl -fsS -X POST "${BASE_URL}/api/orders" \
  -H "Authorization: Bearer ${GUEST_TOKEN}" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: ${IDEM_KEY}" \
  -d "${ORDER_BODY}") || fail "4. Tạo đơn QR_TABLE thất bại"
ORDER_ID=$(echo "${ORDER_1}" | jq -r '.id')
ORDER_TOTAL=$(echo "${ORDER_1}" | jq -r '.total')

REPLAY_HDR=$(mktemp)
ORDER_2=$(curl -fsS -D "${REPLAY_HDR}" -X POST "${BASE_URL}/api/orders" \
  -H "Authorization: Bearer ${GUEST_TOKEN}" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: ${IDEM_KEY}" \
  -d "${ORDER_BODY}") || fail "4. Phát lại Idempotency-Key thất bại"
ORDER_2_ID=$(echo "${ORDER_2}" | jq -r '.id')
REPLAY_FLAG=$(grep -i '^idempotent-replay:' "${REPLAY_HDR}" | awk '{print $2}' | tr -d '\r')
rm -f "${REPLAY_HDR}"

[[ "${ORDER_ID}" == "${ORDER_2_ID}" && "${REPLAY_FLAG}" == "true" ]] \
  || fail "4. Idempotency replay sai (id1=${ORDER_ID}, id2=${ORDER_2_ID}, header=${REPLAY_FLAG})"
pass "4. Khách quét bàn #${TABLE_ID}, tạo đơn #${ORDER_ID} (${ORDER_TOTAL} VND) & replay idempotent khớp"

# Check SSE received order.new
wait "${SSE_PID}" 2>/dev/null || true
if grep -q "event:order.new\|event: order.new" "${SSE_OUT}"; then
  pass "5. Nhân viên nhận sự kiện SSE order.new"
else
  echo "SSE log:" && head -20 "${SSE_OUT}"
  rm -f "${SSE_OUT}"
  fail "5. Không nhận được sự kiện SSE order.new trong 5 giây"
fi
rm -f "${SSE_OUT}"

# 6. Confirm -> KDS bump -> Pay CASH -> Complete -> Invoice
curl -fsS -X POST "${BASE_URL}/api/staff/orders/${ORDER_ID}/confirm" \
  -H "Authorization: Bearer ${CASHIER_TOKEN}" \
  -H "Content-Type: application/json" \
  -d '{"etaMinutes":5}' >/dev/null || fail "6. Confirm đơn thất bại"

curl -fsS -X POST "${BASE_URL}/api/kds/orders/${ORDER_ID}/bump" \
  -H "Authorization: Bearer ${BARISTA_TOKEN}" >/dev/null || fail "6. KDS bump thất bại"

PAY_IDEM="pay-${ORDER_ID}-$RANDOM"
PAY_RES=$(curl -fsS -X POST "${BASE_URL}/api/payments/orders/${ORDER_ID}/pay" \
  -H "Authorization: Bearer ${CASHIER_TOKEN}" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: ${PAY_IDEM}" \
  -d "{\"method\":\"CASH\",\"billId\":null,\"tendered\":${ORDER_TOTAL},\"reference\":null}") \
  || fail "6. Thu tiền mặt thất bại"

INVOICE_NO=$(echo "${PAY_RES}" | jq -r '.invoiceNumber')
[[ "${INVOICE_NO}" == HD-* ]] || fail "6. Số hoá đơn không hợp lệ: ${INVOICE_NO}"

DONE_RES=$(curl -fsS -X POST "${BASE_URL}/api/staff/orders/${ORDER_ID}/status" \
  -H "Authorization: Bearer ${CASHIER_TOKEN}" \
  -H "Content-Type: application/json" \
  -d '{"to":"COMPLETED"}') || fail "6. Hoàn tất đơn thất bại"
[[ "$(echo "${DONE_RES}" | jq -r '.status')" == "COMPLETED" ]] || fail "6. Trạng thái cuối không phải COMPLETED"

# Release table so smoke.sh can run repeatedly
curl -fsS -X POST "${BASE_URL}/api/store/tables/${TABLE_ID}/release" \
  -H "Authorization: Bearer ${CASHIER_TOKEN}" >/dev/null || true
pass "6. KDS → READY → Thu tiền (${INVOICE_NO}) → COMPLETED"

# 7. Owner report overview reflects new revenue (allow Kafka consumer a few seconds)
REV_AFTER=0
EXPECTED_REV=$((REV_BEFORE + ORDER_TOTAL))
for i in $(seq 1 15); do
  REV_AFTER=$(curl -fsS "${BASE_URL}/api/reports/overview?from=${TODAY}&to=${TODAY}" \
    -H "Authorization: Bearer ${OWNER_TOKEN}" | jq -r '.revenue // 0')
  if [[ "${REV_AFTER}" -ge "${EXPECTED_REV}" ]]; then
    break
  fi
  sleep 2
done
[[ "${REV_AFTER}" -ge "${EXPECTED_REV}" ]] \
  || fail "7. Báo cáo doanh thu chưa cập nhật (trước=${REV_BEFORE}, sau=${REV_AFTER}, kỳ vọng>=${EXPECTED_REV})"
pass "7. Báo cáo tổng quan tăng doanh thu (${REV_BEFORE} -> ${REV_AFTER} VND)"

# 8. Tier 1/2/3 feature checks
if [[ "${TIER}" == "1" ]]; then
  HTTP_T2=$(curl -sS -o /dev/null -w "%{http_code}" "${BASE_URL}/api/inventory/ingredients" \
    -H "Authorization: Bearer ${OWNER_TOKEN}")
  [[ "${HTTP_T2}" == "503" ]] || fail "8. Tier 1 gọi /api/inventory phải trả 503, thực tế=${HTTP_T2}"
  pass "8. Gating tầng 2 trả 503 FEATURE_UNAVAILABLE khi APP_TIER=1"
fi

if [[ "${TIER}" -ge 2 ]]; then
  curl -fsS "${BASE_URL}/api/inventory/ingredients" -H "Authorization: Bearer ${OWNER_TOKEN}" >/dev/null \
    || fail "8a. Tier 2 GET /api/inventory/ingredients thất bại"
  curl -fsS "${BASE_URL}/api/vouchers/mine" -H "Authorization: Bearer ${CUST_TOKEN}" >/dev/null \
    || fail "8b. Tier 2 GET /api/vouchers/mine thất bại"
  curl -fsS "${BASE_URL}/api/shifts" -H "Authorization: Bearer ${OWNER_TOKEN}" >/dev/null \
    || fail "8c. Tier 2 GET /api/shifts thất bại"
  pass "8. Các API Tầng 2 (inventory, vouchers, shifts) phản hồi OK"
fi

if [[ "${TIER}" -ge 3 ]]; then
  GROUP_RES=$(curl -fsS -X POST "${BASE_URL}/api/group-orders" \
    -H "Authorization: Bearer ${CUST_TOKEN}" \
    -H "Content-Type: application/json" \
    -d '{"channel":"PICKUP","tableToken":null}') || fail "8d. Tier 3 POST /api/group-orders thất bại"
  GROUP_CODE=$(echo "${GROUP_RES}" | jq -r '.code')
  curl -fsS "${BASE_URL}/api/group-orders/${GROUP_CODE}" >/dev/null || fail "8e. Tier 3 GET group-order thất bại"
  curl -fsS "${BASE_URL}/api/store/reservations/availability?date=${TODAY}&partySize=2" >/dev/null \
    || fail "8f. Tier 3 GET reservations/availability thất bại"
  curl -fsS "${BASE_URL}/api/hr/staff" -H "Authorization: Bearer ${OWNER_TOKEN}" >/dev/null \
    || fail "8g. Tier 3 GET /api/hr/staff thất bại"
  curl -fsS "${BASE_URL}/api/quiz" >/dev/null || fail "8h. Tier 3 GET /api/quiz thất bại"
  pass "8. Các API Tầng 3 (group-orders, reservations, hr, quiz) phản hồi OK"
fi

# 9. Compare Kafka topics with Topics.java
if docker compose ps -q kafka >/dev/null 2>&1 && [[ -n "$(docker compose ps -q kafka)" ]]; then
  BROKER_TOPICS=$(docker compose exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list 2>/dev/null | sort)
  EXPECTED_TOPICS=$(grep -oE '"[a-z]+\.events"' "${ROOT_DIR}/backend/cafe-events/src/main/java/com/cafe/events/Topics.java" | tr -d '"' | sort)
  for t in ${EXPECTED_TOPICS}; do
    echo "${BROKER_TOPICS}" | grep -qx "${t}" || fail "9. Thiếu topic Kafka: ${t}"
    echo "${BROKER_TOPICS}" | grep -qx "${t}.DLT" || fail "9. Thiếu topic Kafka DLT: ${t}.DLT"
  done
  pass "9. Đủ 10 topic nghiệp vụ và 10 topic .DLT khớp cafe-events/Topics.java"
else
  echo "[SKIP] 9. Không tìm thấy container kafka đang chạy"
fi

echo ""
echo "=== SMOKE TEST TIER ${TIER} HOÀN TẤT: ${PASS_COUNT} PASS, ${FAIL_COUNT} FAIL ==="

