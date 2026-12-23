#!/usr/bin/env bash
set -euo pipefail

# Lab 8: Benchmark hiệu năng Redis Cache (CACHE_ENABLED=false vs CACHE_ENABLED=true)
# và kiểm chứng Cache Eviction khi cập nhật giá món (owner)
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
MYSQL_ROOT_PASSWORD="${MYSQL_ROOT_PASSWORD:-rootpassword}"

mkdir -p docs/evidence
EVIDENCE_FILE="docs/evidence/lab8-cache-benchmark.txt"

redis_cmd() {
  if [[ -n "${REDIS_PASSWORD}" ]]; then
    docker compose exec -T redis redis-cli --no-auth-warning -a "${REDIS_PASSWORD}" "$@"
  else
    docker compose exec -T redis redis-cli "$@"
  fi
}

mysql_com_select() {
  docker compose exec -T mysql mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" -N -B \
    -e "SHOW GLOBAL STATUS LIKE 'Com_select';" 2>/dev/null | awk '{print $2}'
}

wait_product_services_healthy() {
  echo "   Đang chờ product-service-1 và product-service-2 healthy + sẵn sàng qua Gateway..."
  for _ in $(seq 1 60); do
    local s1 s2 gw_code
    s1=$(docker compose ps product-service-1 2>/dev/null | grep -c "(healthy)" || true)
    s2=$(docker compose ps product-service-2 2>/dev/null | grep -c "(healthy)" || true)
    gw_code=$(curl -s -o /dev/null -w "%{http_code}" "${BASE_URL}/api/products?size=1" || echo "000")
    if [[ "${s1}" -ge 1 && "${s2}" -ge 1 && "${gw_code}" == "200" ]]; then
      sleep 2
      return 0
    fi
    sleep 2
  done
  echo "[WARN] Hết thời gian chờ healthcheck product-service, tiếp tục kiểm tra..."
}

run_benchmark() {
  local label="$1"
  local cache_flag="$2"

  echo ""
  echo "------------------------------------------------------------"
  echo "Chế độ: ${label} (CACHE_ENABLED=${cache_flag})"
  echo "------------------------------------------------------------"

  CACHE_ENABLED="${cache_flag}" docker compose up -d --force-recreate --no-deps product-service-1 product-service-2 >/dev/null
  wait_product_services_healthy

  # Xoá sạch cache::menu cũ để đo công bằng
  redis_cmd --scan --pattern "cache::menu*" | while read -r k; do
    [[ -z "${k}" ]] && continue
    redis_cmd DEL "${k}" >/dev/null
  done

  local com_before com_after com_delta
  com_before=$(mysql_com_select)

  # 1 request warmup
  curl -sS -o /dev/null "${BASE_URL}/api/products?size=20"
  sleep 0.03

  local tmp_times
  tmp_times=$(mktemp)
  local non200=0

  for _ in $(seq 1 100); do
    local res code secs
    res=$(curl -sS -o /dev/null -w "%{http_code} %{time_total}" "${BASE_URL}/api/products?size=20")
    code=$(echo "${res}" | awk '{print $1}')
    secs=$(echo "${res}" | awk '{print $2}')
    if [[ "${code}" != "200" ]]; then
      non200=$((non200 + 1))
    fi
    echo "${secs}" >> "${tmp_times}"
    sleep 0.03
  done

  com_after=$(mysql_com_select)
  com_delta=$((com_after - com_before))

  local stats
  stats=$(sort -n "${tmp_times}" | awk '
    { a[NR] = $1 * 1000; sum += a[NR]; }
    END {
      avg = (NR > 0) ? sum / NR : 0;
      p50 = a[int(NR * 0.50 + 0.5)];
      p95 = a[int(NR * 0.95 + 0.5)];
      printf "avg=%.2fms p50=%.2fms p95=%.2fms", avg, p50, p95;
    }
  ')
  rm -f "${tmp_times}"

  echo "   Kết quả 100 req tuần tự GET /api/products?size=20 (delay 30ms):"
  echo "   Latency : ${stats}"
  echo "   Non-200 : ${non200}"
  echo "   MySQL Com_select delta: ${com_delta} (before=${com_before}, after=${com_after})"
}

ORIG_PRODUCT_JSON=""
OWNER_TOKEN=""
RESTORE_NEEDED=0

restore_price() {
  if [[ "${RESTORE_NEEDED}" -eq 1 && -n "${ORIG_PRODUCT_JSON}" && -n "${OWNER_TOKEN}" ]]; then
    echo "   Khôi phục giá gốc cho sản phẩm #1..."
    curl -sS -X PUT "${BASE_URL}/api/products/1" \
      -H "Authorization: Bearer ${OWNER_TOKEN}" \
      -H "Content-Type: application/json" \
      -d "${ORIG_PRODUCT_JSON}" >/dev/null || true
    RESTORE_NEEDED=0
  fi
}
trap restore_price EXIT
exec > >(tee "${EVIDENCE_FILE}") 2>&1

  echo "=== Lab 8: Benchmark Redis Cache & Kiểm chứng Cache Eviction ==="
  echo "Thời điểm: $(date -Iseconds)"

  run_benchmark "TẮT CACHE (NoOpCacheManager)" "false"
  run_benchmark "BẬT CACHE (RedisCacheManager)" "true"

  echo ""
  echo "------------------------------------------------------------"
  echo "Kiểm chứng Cache Eviction khi Owner cập nhật giá sản phẩm #1"
  echo "------------------------------------------------------------"

  OWNER_TOKEN=$(curl -fsS -X POST "${BASE_URL}/api/auth/login" \
    -H "Content-Type: application/json" \
    -d "{\"identifier\":\"admin@cafe.local\",\"password\":\"${SEED_PASS}\"}" | jq -r '.tokens.accessToken')

  CUST_TOKEN=$(curl -fsS -X POST "${BASE_URL}/api/auth/login" \
    -H "Content-Type: application/json" \
    -d "{\"identifier\":\"customer@cafe.local\",\"password\":\"${SEED_PASS}\"}" | jq -r '.tokens.accessToken')

  echo "1. Gọi GET /api/products/1 hai lần để nạp cache::product::1:"
  PROD_1=$(curl -fsS "${BASE_URL}/api/products/1")
  curl -fsS "${BASE_URL}/api/products/1" >/dev/null
  OLD_PRICE=$(echo "${PROD_1}" | jq -r '.basePrice')
  NEW_PRICE=$((OLD_PRICE + 1000))
  echo "   Giá ban đầu sản phẩm #1: ${OLD_PRICE}"

  echo "2. Kiểm tra khóa cache::product::1 và TTL trong Redis:"
  redis_cmd --scan --pattern "cache::product*" | while read -r k; do
    [[ -z "${k}" ]] && continue
    ttl=$(redis_cmd TTL "${k}")
    echo "   ${k} (TTL=${ttl}s)"
  done

  ORIG_PRODUCT_JSON=$(echo "${PROD_1}" | jq -c '{
    name, slug, shortDescription, description, imageUrl, categoryId,
    basePrice, dietaryTags, flavorTags, caffeineMg, prepSeconds, active,
    optionGroupIds: [.optionGroups[].id]
  }')
  UPDATED_PRODUCT_JSON=$(echo "${ORIG_PRODUCT_JSON}" | jq -c --argjson np "${NEW_PRICE}" '.basePrice = $np')

  echo "3. Owner cập nhật giá sản phẩm #1 -> ${NEW_PRICE} (PUT /api/products/1):"
  RESTORE_NEEDED=1
  curl -fsS -X PUT "${BASE_URL}/api/products/1" \
    -H "Authorization: Bearer ${OWNER_TOKEN}" \
    -H "Content-Type: application/json" \
    -d "${UPDATED_PRODUCT_JSON}" | jq -c '{id, name, basePrice}'

  EXISTS_AFTER_EVICT=$(redis_cmd EXISTS "cache::product::1" | tr -d '[:space:]')
  echo "   EXISTS cache::product::1 ngay sau PUT: ${EXISTS_AFTER_EVICT} (kỳ vọng 0)"

  PRICE_FROM_GET=$(curl -fsS "${BASE_URL}/api/products/1" | jq -r '.basePrice')
  echo "   GET /api/products/1 trả về basePrice=${PRICE_FROM_GET} (kỳ vọng ${NEW_PRICE})"
  [[ "${PRICE_FROM_GET}" == "${NEW_PRICE}" ]] || { echo "[FAIL] GET vẫn trả giá cũ"; exit 1; }

  echo "4. Kiểm tra giỏ hàng (PriceCheckService.resolve) nhận đúng giá mới ${NEW_PRICE}:"
  SELECTIONS_JSON=$(echo "${PROD_1}" | jq -c '[.optionGroups[] | select(.required == true) | {groupId: .id, optionIds: [(.options[] | select(.available == true and .isDefault == true) | .id) // (.options[] | select(.available == true) | .id)] | .[0:1]}]')
  CART_UNIT=""
  for _ in $(seq 1 10); do
    CART_RES=$(curl -sS -w "\n%{http_code}" -X POST "${BASE_URL}/api/cart/items" \
      -H "Authorization: Bearer ${CUST_TOKEN}" \
      -H "Content-Type: application/json" \
      -d "{\"productId\":1,\"quantity\":1,\"selections\":${SELECTIONS_JSON},\"note\":\"lab8-price-check\"}")
    CART_CODE=$(echo "${CART_RES}" | tail -n1)
    CART_BODY=$(echo "${CART_RES}" | sed '$d')
    if [[ "${CART_CODE}" == "200" || "${CART_CODE}" == "201" ]]; then
      CART_UNIT=$(echo "${CART_BODY}" | jq -r '.items[-1].unitPrice')
      break
    fi
    sleep 4
  done
  [[ -n "${CART_UNIT}" ]] || { echo "[FAIL] Không gọi được /api/cart/items sau khi đợi order-service đồng bộ Eureka (HTTP ${CART_CODE:-000})"; exit 1; }
  echo "   unitPrice từ luồng resolve/cart: ${CART_UNIT} (kỳ vọng ${NEW_PRICE})"
  [[ "${CART_UNIT}" == "${NEW_PRICE}" ]] || { echo "[FAIL] resolve không trả giá mới ${NEW_PRICE}"; exit 1; }

  restore_price
  echo "   Giá sau khi khôi phục: $(curl -fsS "${BASE_URL}/api/products/1" | jq -r '.basePrice')"
  echo "=== [PASS] Lab 8 Benchmark & Cache Eviction hoàn tất ==="

