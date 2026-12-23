#!/usr/bin/env bash
# Lab 7 — Database per Service: End-to-End Snapshot & Service Independence Scenario
# Các bước (1) -> (6) qua API Gateway (mặc định http://localhost:8900):
#   (1) Đăng nhập CUSTOMER & OWNER từ biến môi trường (không hardcode mật khẩu thật).
#   (2) Lấy sản phẩm X (ghi nhận basePrice gốc).
#   (3) CUSTOMER tạo đơn A (ghi nhận orderId, unitPrice, total).
#   (4) OWNER tăng giá sản phẩm X (+5000 VND); GET /api/products/{X} kiểm tra giá mới ngay lập tức (FAIL nếu cache cũ).
#   (5) GET /api/orders/{A} xác nhận unitPrice & total KHÔNG đổi; tạo đơn B xác nhận giá mới.
#   (6) Dừng product-service-1 & product-service-2:
#       - GET /api/orders/{A} và GET /api/orders/me vẫn trả HTTP 200 với đủ tên món & đơn giá.
#       - Thử tạo đơn mới và ghi nhận mã HTTP thực tế.
#       - Khởi động lại cả 2 instance, chờ healthy, khôi phục giá gốc của sản phẩm X.
# Lưu kết quả vào docs/evidence/lab7-scenario.txt.

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BASE_URL="${BASE_URL:-http://localhost:8900}"
CUSTOMER_ID="${CUSTOMER_ID:-customer@cafe.local}"
CUSTOMER_PASS="${CUSTOMER_PASS:-${SEED_PASS:-Demo@1234}}"
OWNER_ID="${OWNER_ID:-admin@cafe.local}"
OWNER_PASS="${OWNER_PASS:-${SEED_PASS:-Demo@1234}}"
PRICE_DELTA="${PRICE_DELTA:-5000}"

EVIDENCE_DIR="${ROOT_DIR}/docs/evidence"
EVIDENCE_FILE="${EVIDENCE_DIR}/lab7-scenario.txt"
mkdir -p "${EVIDENCE_DIR}"

command -v curl >/dev/null || { echo "[FAIL] Thiếu curl" >&2; exit 1; }
command -v jq >/dev/null || { echo "[FAIL] Thiếu jq" >&2; exit 1; }

PRODUCT_STOPPED=0
PRICE_CHANGED=0
PRODUCT_ID=""
ORIG_PRODUCT_JSON=""
OWNER_TOKEN=""

build_product_put_payload() {
  local prod_json="$1"
  local target_price="$2"
  echo "${prod_json}" | jq -c --argjson price "${target_price}" '{
    name: .name,
    slug: .slug,
    shortDescription: (.shortDescription // ""),
    description: (.description // ""),
    imageUrl: .imageUrl,
    categoryId: .categoryId,
    basePrice: $price,
    dietaryTags: (.dietaryTags // []),
    flavorTags: (.flavorTags // []),
    caffeineMg: .caffeineMg,
    prepSeconds: (.prepSeconds // 120),
    optionGroupIds: ([.optionGroups[]?.id] // []),
    active: (.active // true)
  }'
}

wait_product_healthy() {
  local tries=0
  while [[ "${tries}" -lt 45 ]]; do
    if curl -fsS "${BASE_URL}/api/products/${PRODUCT_ID}" >/dev/null 2>&1; then
      return 0
    fi
    tries=$((tries + 1))
    sleep 2
  done
  return 1
}

cleanup() {
  if [[ "${PRODUCT_STOPPED}" -eq 1 ]]; then
    echo "[CLEANUP] Đảm bảo khởi động lại product-service-1 và product-service-2..."
    docker compose -f "${ROOT_DIR}/docker-compose.yml" start product-service-1 product-service-2 >/dev/null 2>&1 || true
    wait_product_healthy || true
    PRODUCT_STOPPED=0
  fi
  if [[ "${PRICE_CHANGED}" -eq 1 && -n "${PRODUCT_ID}" && -n "${ORIG_PRODUCT_JSON}" && -n "${OWNER_TOKEN}" ]]; then
    local orig_price
    orig_price="$(echo "${ORIG_PRODUCT_JSON}" | jq -r '.basePrice')"
    local restore_payload
    restore_payload="$(build_product_put_payload "${ORIG_PRODUCT_JSON}" "${orig_price}")"
    echo "[CLEANUP] Khôi phục giá gốc của sản phẩm #${PRODUCT_ID} về ${orig_price}..."
    curl -fsS -X PUT "${BASE_URL}/api/products/${PRODUCT_ID}" \
      -H "Authorization: Bearer ${OWNER_TOKEN}" \
      -H "Content-Type: application/json" \
      -d "${restore_payload}" >/dev/null 2>&1 || true
    PRICE_CHANGED=0
  fi
}
trap cleanup EXIT

login() {
  local id="$1"
  local pass="$2"
  curl -fsS -X POST "${BASE_URL}/api/auth/login" \
    -H "Content-Type: application/json" \
    -d "{\"identifier\":\"${id}\",\"password\":\"${pass}\"}"
}

run_scenario() {
  echo "=================================================================="
  echo "Lab 7 — Order Snapshot & Service Independence Scenario"
  echo "Timestamp : $(date -Iseconds)"
  echo "Gateway   : ${BASE_URL}"
  echo "Accounts  : customer=${CUSTOMER_ID}, owner=${OWNER_ID} (passwords=***)"
  echo "=================================================================="
  echo ""

  # (1) Đăng nhập CUSTOMER & OWNER
  echo "--- [Bước 1] Đăng nhập CUSTOMER & OWNER ---"
  local cust_res owner_res cust_token
  cust_res="$(login "${CUSTOMER_ID}" "${CUSTOMER_PASS}")"
  cust_token="$(echo "${cust_res}" | jq -r '.tokens.accessToken')"
  [[ -n "${cust_token}" && "${cust_token}" != "null" ]] || { echo "[FAIL] Đăng nhập CUSTOMER thất bại"; return 1; }

  owner_res="$(login "${OWNER_ID}" "${OWNER_PASS}")"
  OWNER_TOKEN="$(echo "${owner_res}" | jq -r '.tokens.accessToken')"
  [[ -n "${OWNER_TOKEN}" && "${OWNER_TOKEN}" != "null" ]] || { echo "[FAIL] Đăng nhập OWNER thất bại"; return 1; }
  echo "[PASS] Đăng nhập thành công CUSTOMER & OWNER"
  echo ""

  # (2) Lấy sản phẩm X và chuẩn bị bàn QR_TABLE
  echo "--- [Bước 2] Lấy thông tin sản phẩm X ---"
  local list_json
  list_json="$(curl -fsS "${BASE_URL}/api/products?availableOnly=true&size=10")"
  PRODUCT_ID="$(echo "${list_json}" | jq -r '.content[0].id')"
  [[ -n "${PRODUCT_ID}" && "${PRODUCT_ID}" != "null" ]] || { echo "[FAIL] Không tìm thấy sản phẩm khả dụng"; return 1; }

  ORIG_PRODUCT_JSON="$(curl -fsS "${BASE_URL}/api/products/${PRODUCT_ID}")"
  local orig_name orig_price selections_json
  orig_name="$(echo "${ORIG_PRODUCT_JSON}" | jq -r '.name')"
  orig_price="$(echo "${ORIG_PRODUCT_JSON}" | jq -r '.basePrice')"
  selections_json="$(echo "${ORIG_PRODUCT_JSON}" | jq -c '[.optionGroups[] | select(.required == true) | {groupId: .id, optionIds: [(.options[] | select(.available == true and .isDefault == true) | .id) // (.options[] | select(.available == true) | .id)] | .[0:1]}]')"
  echo "[PASS] Sản phẩm X: id=${PRODUCT_ID}, name=\"${orig_name}\", basePrice=${orig_price}"

  local table_id qr_token
  table_id="$(curl -fsS "${BASE_URL}/api/store/tables" -H "Authorization: Bearer ${OWNER_TOKEN}" | jq -r 'map(select(.mergedIntoId == null)) | .[0].id')"
  qr_token="$(curl -fsS "${BASE_URL}/api/store/tables/${table_id}/qr" -H "Authorization: Bearer ${OWNER_TOKEN}" | jq -r '.qrToken')"
  [[ -n "${qr_token}" && "${qr_token}" != "null" ]] || { echo "[FAIL] Không lấy được qrToken cho bàn #${table_id}"; return 1; }
  echo ""

  # (3) Tạo đơn A ở giá gốc
  echo "--- [Bước 3] Tạo đơn A ở giá gốc ---"
  curl -fsS -X DELETE "${BASE_URL}/api/cart" -H "Authorization: Bearer ${cust_token}" >/dev/null 2>&1 || true
  curl -fsS -X POST "${BASE_URL}/api/cart/items" \
    -H "Authorization: Bearer ${cust_token}" \
    -H "Content-Type: application/json" \
    -d "{\"productId\":${PRODUCT_ID},\"quantity\":1,\"selections\":${selections_json},\"note\":\"lab7-order-A\"}" >/dev/null

  local order_a_json order_a_id order_a_unit order_a_total order_a_name
  order_a_json="$(curl -fsS -X POST "${BASE_URL}/api/orders" \
    -H "Authorization: Bearer ${cust_token}" \
    -H "Content-Type: application/json" \
    -H "Idempotency-Key: lab7-order-a-$(date +%s%N)" \
    -d "{\"channel\":\"QR_TABLE\",\"tableToken\":\"${qr_token}\",\"paymentMethod\":\"CASH\",\"note\":\"lab7-order-A\"}")"
  order_a_id="$(echo "${order_a_json}" | jq -r '.id')"
  order_a_name="$(echo "${order_a_json}" | jq -r '.items[0].productName')"
  order_a_unit="$(echo "${order_a_json}" | jq -r '.items[0].unitPrice')"
  order_a_total="$(echo "${order_a_json}" | jq -r '.total')"
  echo "[PASS] Đơn A đã tạo: orderId=${order_a_id}, productName=\"${order_a_name}\", unitPrice=${order_a_unit}, total=${order_a_total}"
  echo ""

  # (4) OWNER cập nhật giá sản phẩm X và kiểm tra cache invalidation ngay lập tức
  echo "--- [Bước 4] OWNER đổi giá sản phẩm X (+${PRICE_DELTA}) & kiểm tra GET ngay lập tức ---"
  local new_price=$((orig_price + PRICE_DELTA))
  local put_payload
  put_payload="$(build_product_put_payload "${ORIG_PRODUCT_JSON}" "${new_price}")"
  curl -fsS -X PUT "${BASE_URL}/api/products/${PRODUCT_ID}" \
    -H "Authorization: Bearer ${OWNER_TOKEN}" \
    -H "Content-Type: application/json" \
    -d "${put_payload}" >/dev/null
  PRICE_CHANGED=1

  local fetched_after_price
  fetched_after_price="$(curl -fsS "${BASE_URL}/api/products/${PRODUCT_ID}" | jq -r '.basePrice')"
  if [[ "${fetched_after_price}" != "${new_price}" ]]; then
    echo "[FAIL] Stale cache! GET /api/products/${PRODUCT_ID} trả basePrice=${fetched_after_price}, kỳ vọng ${new_price}"
    return 1
  fi
  echo "[PASS] GET /api/products/${PRODUCT_ID} trả ngay basePrice=${fetched_after_price} (không stale cache)"
  echo ""

  # (5) Kiểm tra đơn A không đổi giá & tạo đơn B theo giá mới
  echo "--- [Bước 5] Kiểm tra đơn A giữ nguyên snapshot & tạo đơn B theo giá mới ---"
  local check_a_json check_a_unit check_a_total
  check_a_json="$(curl -fsS "${BASE_URL}/api/orders/${order_a_id}" -H "Authorization: Bearer ${cust_token}")"
  check_a_unit="$(echo "${check_a_json}" | jq -r '.items[0].unitPrice')"
  check_a_total="$(echo "${check_a_json}" | jq -r '.total')"
  if [[ "${check_a_unit}" != "${order_a_unit}" || "${check_a_total}" != "${order_a_total}" ]]; then
    echo "[FAIL] Đơn A bị thay đổi sau khi đổi giá sản phẩm! unitPrice=${check_a_unit} (gốc ${order_a_unit}), total=${check_a_total} (gốc ${order_a_total})"
    return 1
  fi
  echo "[PASS] Đơn A #${order_a_id} giữ nguyên snapshot: unitPrice=${check_a_unit}, total=${check_a_total}"

  curl -fsS -X POST "${BASE_URL}/api/cart/items" \
    -H "Authorization: Bearer ${cust_token}" \
    -H "Content-Type: application/json" \
    -d "{\"productId\":${PRODUCT_ID},\"quantity\":1,\"selections\":${selections_json},\"note\":\"lab7-order-B\"}" >/dev/null

  local order_b_json order_b_id order_b_unit order_b_total
  order_b_json="$(curl -fsS -X POST "${BASE_URL}/api/orders" \
    -H "Authorization: Bearer ${cust_token}" \
    -H "Content-Type: application/json" \
    -H "Idempotency-Key: lab7-order-b-$(date +%s%N)" \
    -d "{\"channel\":\"QR_TABLE\",\"tableToken\":\"${qr_token}\",\"paymentMethod\":\"CASH\",\"note\":\"lab7-order-B\"}")"
  order_b_id="$(echo "${order_b_json}" | jq -r '.id')"
  order_b_unit="$(echo "${order_b_json}" | jq -r '.items[0].unitPrice')"
  order_b_total="$(echo "${order_b_json}" | jq -r '.total')"
  local expected_b_unit=$((order_a_unit + PRICE_DELTA))
  if [[ "${order_b_unit}" != "${expected_b_unit}" ]]; then
    echo "[FAIL] Đơn B không dùng giá mới! unitPrice=${order_b_unit}, kỳ vọng ${expected_b_unit}"
    return 1
  fi
  echo "[PASS] Đơn B #${order_b_id} dùng giá mới: unitPrice=${order_b_unit}, total=${order_b_total}"
  echo ""

  # (6) Dừng cả 2 instance product-service -> kiểm tra đọc đơn A & lịch sử vẫn 200, thử tạo đơn mới
  echo "--- [Bước 6] Dừng product-service-1 & product-service-2 ---"
  docker compose -f "${ROOT_DIR}/docker-compose.yml" stop product-service-1 product-service-2
  PRODUCT_STOPPED=1
  sleep 3

  local down_a_code down_a_body down_a_name down_a_unit
  down_a_body="$(mktemp)"
  down_a_code="$(curl -sS -o "${down_a_body}" -w '%{http_code}' \
    "${BASE_URL}/api/orders/${order_a_id}" \
    -H "Authorization: Bearer ${cust_token}")"
  if [[ "${down_a_code}" != "200" ]]; then
    echo "[FAIL] GET /api/orders/${order_a_id} khi product-service tắt trả HTTP ${down_a_code}"
    rm -f "${down_a_body}"
    return 1
  fi
  down_a_name="$(jq -r '.items[0].productName' "${down_a_body}")"
  down_a_unit="$(jq -r '.items[0].unitPrice' "${down_a_body}")"
  rm -f "${down_a_body}"
  echo "[PASS] GET /api/orders/${order_a_id} khi product-service tắt: HTTP ${down_a_code}, productName=\"${down_a_name}\", unitPrice=${down_a_unit}"

  local hist_body hist_code hist_has_a
  hist_body="$(mktemp)"
  hist_code="$(curl -sS -o "${hist_body}" -w '%{http_code}' \
    "${BASE_URL}/api/orders/me?page=0&size=20" \
    -H "Authorization: Bearer ${cust_token}")"
  if [[ "${hist_code}" != "200" ]]; then
    echo "[FAIL] GET /api/orders/me khi product-service tắt trả HTTP ${hist_code}"
    rm -f "${hist_body}"
    return 1
  fi
  hist_has_a="$(jq --argjson id "${order_a_id}" '[.content[] | select(.id == $id)] | length' "${hist_body}")"
  rm -f "${hist_body}"
  echo "[PASS] GET /api/orders/me khi product-service tắt: HTTP ${hist_code}, tìm thấy đơn A=${hist_has_a}"

  # Thử thêm món / tạo đơn mới khi product-service đang tắt
  local fail_body fail_code
  fail_body="$(mktemp)"
  fail_code="$(curl -sS -o "${fail_body}" -w '%{http_code}' -X POST "${BASE_URL}/api/cart/items" \
    -H "Authorization: Bearer ${cust_token}" \
    -H "Content-Type: application/json" \
    -d "{\"productId\":${PRODUCT_ID},\"quantity\":1,\"selections\":${selections_json},\"note\":\"lab7-while-down\"}")"
  echo "[INFO] Thử gọi POST /api/cart/items (resolve giá) khi product-service tắt -> HTTP ${fail_code}, body=$(cat "${fail_body}")"
  rm -f "${fail_body}"

  # Khởi động lại product-service-1 & product-service-2 và chờ healthy
  echo "--- Khởi động lại product-service-1 & product-service-2 ---"
  docker compose -f "${ROOT_DIR}/docker-compose.yml" start product-service-1 product-service-2
  PRODUCT_STOPPED=0
  if ! wait_product_healthy; then
    echo "[FAIL] product-service không sẵn sàng lại sau khi start"
    return 1
  fi
  echo "[PASS] product-service đã healthy trở lại"

  # Khôi phục giá gốc
  local restore_payload restored_price
  restore_payload="$(build_product_put_payload "${ORIG_PRODUCT_JSON}" "${orig_price}")"
  curl -fsS -X PUT "${BASE_URL}/api/products/${PRODUCT_ID}" \
    -H "Authorization: Bearer ${OWNER_TOKEN}" \
    -H "Content-Type: application/json" \
    -d "${restore_payload}" >/dev/null
  PRICE_CHANGED=0
  restored_price="$(curl -fsS "${BASE_URL}/api/products/${PRODUCT_ID}" | jq -r '.basePrice')"
  if [[ "${restored_price}" != "${orig_price}" ]]; then
    echo "[FAIL] Khôi phục giá gốc thất bại: ${restored_price} != ${orig_price}"
    return 1
  fi
  echo "[PASS] Đã khôi phục giá gốc sản phẩm #${PRODUCT_ID} về ${restored_price}"

  echo ""
  echo "=================================================================="
  echo "OVERALL: PASS — Snapshot & Service Independence verified end-to-end"
  echo "=================================================================="
}

run_scenario | tee "${EVIDENCE_FILE}"
exit "${PIPESTATUS[0]}"
