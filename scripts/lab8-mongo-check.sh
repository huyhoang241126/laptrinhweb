#!/usr/bin/env bash
set -euo pipefail

# Lab 8: Kiểm tra MongoDB (notification-service), Redis (cart + TTL + auth) và khả năng chịu lỗi khi MongoDB tắt
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "${ROOT_DIR}"

if [[ -f ".env" ]]; then
  set -a
  # shellcheck disable=SC1091
  source ".env"
  set +a
fi

BASE_URL="${BASE_URL:-http://localhost:8900}"
SEED_PASS="${SEED_PASS:-Demo@1234}"
REDIS_PASSWORD="${REDIS_PASSWORD:-}"
MONGO_NOTIFICATION_PASSWORD="${MONGO_NOTIFICATION_PASSWORD:-notification_mongo_dev_pass}"

mkdir -p docs/evidence
MONGO_EVIDENCE="docs/evidence/lab8-mongo.txt"
REDIS_EVIDENCE="docs/evidence/lab8-redis.txt"

redis_cmd() {
  if [[ -n "${REDIS_PASSWORD}" ]]; then
    docker compose exec -T redis redis-cli --no-auth-warning -a "${REDIS_PASSWORD}" "$@"
  else
    docker compose exec -T redis redis-cli "$@"
  fi
}

mongo_eval() {
  local js="$1"
  docker compose exec -T mongodb mongosh --quiet \
    -u "notification_app" \
    -p "${MONGO_NOTIFICATION_PASSWORD}" \
    --authenticationDatabase "notification_db" \
    "notification_db" \
    --eval "${js}"
}

ensure_mongo_started() {
  docker compose start mongodb >/dev/null 2>&1 || true
}
trap ensure_mongo_started EXIT

{
  echo "=== Lab 8: Kiểm tra Redis (Cart key + TTL với xác thực) ==="
  echo "Thời điểm: $(date -Iseconds)"

  CUST_TOKEN=$(curl -fsS -X POST "${BASE_URL}/api/auth/login" \
    -H "Content-Type: application/json" \
    -d "{\"identifier\":\"customer@cafe.local\",\"password\":\"${SEED_PASS}\"}" | jq -r '.tokens.accessToken')

  PRODUCT_ID=$(curl -fsS "${BASE_URL}/api/products?size=1" | jq -r '.content[0].id')
  SELECTIONS_JSON=$(curl -fsS "${BASE_URL}/api/products/${PRODUCT_ID}" | jq -c '[.optionGroups[] | select(.required == true) | {groupId: .id, optionIds: [(.options[] | select(.available == true and .isDefault == true) | .id) // (.options[] | select(.available == true) | .id)] | .[0:1]}]')

  echo "1. Thêm món #${PRODUCT_ID} vào giỏ hàng..."
  curl -fsS -X POST "${BASE_URL}/api/cart/items" \
    -H "Authorization: Bearer ${CUST_TOKEN}" \
    -H "Content-Type: application/json" \
    -d "{\"productId\":${PRODUCT_ID},\"quantity\":1,\"selections\":${SELECTIONS_JSON},\"note\":\"lab8-redis-check\"}" | jq -c '{itemCount, subtotal}'

  echo "2. Kiểm tra khóa cart:* trong Redis và TTL:"
  CART_KEYS=$(redis_cmd --scan --pattern "cart:*")
  echo "${CART_KEYS}" | while read -r k; do
    [[ -z "${k}" ]] && continue
    ttl=$(redis_cmd TTL "${k}")
    echo "   ${k} (TTL=${ttl}s)"
  done

  echo "3. Kiểm tra không có khóa cache::* nào thiếu TTL (TTL = -1):"
  NO_TTL=$(redis_cmd --scan --pattern "cache::*" | while read -r k; do
    [[ -z "${k}" ]] && continue
    ttl=$(redis_cmd TTL "${k}")
    [[ "${ttl}" == "-1" ]] && echo "${k}"
  done | wc -l)
  echo "   Số khóa cache::* thiếu TTL: ${NO_TTL}"
  [[ "${NO_TTL}" -eq 0 ]] || { echo "[FAIL] Có khóa cache thiếu TTL"; exit 1; }
  echo "=== [PASS] Redis cart & TTL ==="
} | tee "${REDIS_EVIDENCE}"

{
  echo "=== Lab 8: Kiểm tra MongoDB notification-service & Resilience ==="
  echo "Thời điểm: $(date -Iseconds)"

  CUST_TOKEN=$(curl -fsS -X POST "${BASE_URL}/api/auth/login" \
    -H "Content-Type: application/json" \
    -d "{\"identifier\":\"customer@cafe.local\",\"password\":\"${SEED_PASS}\"}" | jq -r '.tokens.accessToken')

  OWNER_TOKEN=$(curl -fsS -X POST "${BASE_URL}/api/auth/login" \
    -H "Content-Type: application/json" \
    -d "{\"identifier\":\"admin@cafe.local\",\"password\":\"${SEED_PASS}\"}" | jq -r '.tokens.accessToken')

  SLOT_ISO=$(date -u -d "+1 hour" +"%Y-%m-%dT%H:00:00+07:00" 2>/dev/null || echo "2026-12-23T15:00:00+07:00")
  IDEM_1="lab8-order-$(date +%s)-1"

  echo "1. Tạo đơn hàng qua API Gateway (POST /api/orders)..."
  ORDER_RES=$(curl -fsS -X POST "${BASE_URL}/api/orders" \
    -H "Authorization: Bearer ${CUST_TOKEN}" \
    -H "Content-Type: application/json" \
    -H "Idempotency-Key: ${IDEM_1}" \
    -d "{\"channel\":\"PICKUP\",\"pickupSlotStart\":\"${SLOT_ISO}\",\"usePoints\":0}")
  ORDER_ID=$(echo "${ORDER_RES}" | jq -r '.id')
  ORDER_CODE=$(echo "${ORDER_RES}" | jq -r '.code')
  echo "   Đã tạo đơn id=${ORDER_ID}, code=${ORDER_CODE}"

  echo "   Chờ Kafka consumer xử lý sự kiện ORDER_CREATED (3s)..."
  sleep 3

  echo "2. Kiểm tra GET /api/notifications & /unread-count (tài khoản owner nhận ORDER_NEW):"
  UNREAD_BEFORE=$(curl -fsS "${BASE_URL}/api/notifications/unread-count" \
    -H "Authorization: Bearer ${OWNER_TOKEN}" | jq -r '.count')
  NOTIF_PAGE=$(curl -fsS "${BASE_URL}/api/notifications?page=0&size=5" \
    -H "Authorization: Bearer ${OWNER_TOKEN}")
  FIRST_NOTIF_ID=$(echo "${NOTIF_PAGE}" | jq -r '.content[0].id')
  echo "   unreadCount=${UNREAD_BEFORE}, newestNotificationId=${FIRST_NOTIF_ID}"
  echo "${NOTIF_PAGE}" | jq '.content[0]'

  if [[ -n "${FIRST_NOTIF_ID}" && "${FIRST_NOTIF_ID}" != "null" ]]; then
    echo "3. Đánh dấu đã đọc thông báo id=${FIRST_NOTIF_ID}:"
    curl -fsS -X POST "${BASE_URL}/api/notifications/${FIRST_NOTIF_ID}/read" \
      -H "Authorization: Bearer ${OWNER_TOKEN}" | jq '{id, type, read}'
  fi

  echo "4. Truy vấn trực tiếp MongoDB (mongosh, mật khẩu đã ẩn):"
  echo "   --- Document mẫu mới nhất trong collection notifications ---"
  mongo_eval 'printjson(db.notifications.find().sort({_id: -1}).limit(1).toArray())'
  echo "   --- Collection counters ---"
  mongo_eval 'printjson(db.counters.find().toArray())'
  echo "   --- Danh sách index trên notifications (getIndexes) ---"
  mongo_eval 'printjson(db.notifications.getIndexes())'

  echo "5. Kiểm tra chịu lỗi (Resilience): dừng MongoDB trong 20 giây..."
  COUNT_BEFORE_STOP=$(mongo_eval 'db.notifications.countDocuments()' | tr -d '[:space:]')
  echo "   Số document trước khi dừng MongoDB: ${COUNT_BEFORE_STOP}"

  docker compose stop mongodb
  sleep 3

  echo "   5a. Kiểm tra GET /api/notifications khi MongoDB tắt (kỳ vọng 503 SERVICE_UNAVAILABLE):"
  NOTIF_DOWN_BODY=$(mktemp)
  NOTIF_DOWN_CODE=$(curl -sS -o "${NOTIF_DOWN_BODY}" -w "%{http_code}" \
    "${BASE_URL}/api/notifications?page=0&size=5" \
    -H "Authorization: Bearer ${OWNER_TOKEN}")
  echo "   HTTP=${NOTIF_DOWN_CODE}, body=$(cat "${NOTIF_DOWN_BODY}")"
  rm -f "${NOTIF_DOWN_BODY}"
  [[ "${NOTIF_DOWN_CODE}" == "503" ]] || { echo "[FAIL] Kỳ vọng HTTP 503 khi MongoDB tắt, nhận ${NOTIF_DOWN_CODE}"; exit 1; }

  echo "   5b. Thêm món lại vào giỏ và tạo đơn mới khi MongoDB tắt (kỳ vọng 201):"
  PRODUCT_ID=$(curl -fsS "${BASE_URL}/api/products?size=1" | jq -r '.content[0].id')
  SELECTIONS_JSON=$(curl -fsS "${BASE_URL}/api/products/${PRODUCT_ID}" | jq -c '[.optionGroups[] | select(.required == true) | {groupId: .id, optionIds: [(.options[] | select(.available == true and .isDefault == true) | .id) // (.options[] | select(.available == true) | .id)] | .[0:1]}]')
  curl -fsS -X POST "${BASE_URL}/api/cart/items" \
    -H "Authorization: Bearer ${CUST_TOKEN}" \
    -H "Content-Type: application/json" \
    -d "{\"productId\":${PRODUCT_ID},\"quantity\":1,\"selections\":${SELECTIONS_JSON},\"note\":\"lab8-mongo-down\"}" >/dev/null

  IDEM_2="lab8-order-$(date +%s)-2"
  ORDER_DOWN_BODY=$(mktemp)
  ORDER_DOWN_CODE=$(curl -sS -o "${ORDER_DOWN_BODY}" -w "%{http_code}" \
    -X POST "${BASE_URL}/api/orders" \
    -H "Authorization: Bearer ${CUST_TOKEN}" \
    -H "Content-Type: application/json" \
    -H "Idempotency-Key: ${IDEM_2}" \
    -d "{\"channel\":\"PICKUP\",\"pickupSlotStart\":\"${SLOT_ISO}\",\"usePoints\":0}")
  echo "   POST /api/orders khi MongoDB tắt -> HTTP=${ORDER_DOWN_CODE}"
  rm -f "${ORDER_DOWN_BODY}"
  [[ "${ORDER_DOWN_CODE}" == "201" ]] || { echo "[FAIL] Tạo đơn phải vẫn trả 201 khi MongoDB tắt, nhận ${ORDER_DOWN_CODE}"; exit 1; }

  echo "   Giữ MongoDB tắt thêm 15s..."
  sleep 15

  echo "   5c. Khởi động lại MongoDB và chờ healthy + Kafka consumer xử lý bù:"
  docker compose start mongodb
  for _ in $(seq 1 25); do
    if docker compose ps mongodb | grep -q "(healthy)"; then break; fi
    sleep 2
  done
  sleep 5

  NOTIF_UP_CODE=$(curl -sS -o /dev/null -w "%{http_code}" \
    "${BASE_URL}/api/notifications?page=0&size=5" \
    -H "Authorization: Bearer ${OWNER_TOKEN}")
  COUNT_AFTER_START=$(mongo_eval 'db.notifications.countDocuments()' | tr -d '[:space:]')
  echo "   Sau khi bật lại MongoDB: GET /api/notifications HTTP=${NOTIF_UP_CODE}, count=${COUNT_AFTER_START} (trước đó: ${COUNT_BEFORE_STOP})"
  [[ "${NOTIF_UP_CODE}" == "200" ]] || { echo "[FAIL] GET /api/notifications không phục hồi 200"; exit 1; }

  echo "=== [PASS] Lab 8 MongoDB & Resilience đạt ==="
} | tee "${MONGO_EVIDENCE}"

