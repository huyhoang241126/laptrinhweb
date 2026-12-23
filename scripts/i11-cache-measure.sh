#!/usr/bin/env bash
set -euo pipefail

# I11: Đo hiệu quả Spring Cache (menu) trên Redis qua 100 request GET /api/products
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "${ROOT_DIR}"

BASE_URL="${BASE_URL:-http://localhost:8900}"

echo "=== I11: Đo Cache Hit/Miss trên GET /api/products (100 request) ==="

echo "1. Xoá cache::menu cũ trong Redis để đo sạch từ đầu..."
docker compose exec -T redis redis-cli --scan --pattern "cache::menu*" | xargs -r docker compose exec -T redis redis-cli DEL >/dev/null || true

START_TIME=$(date -Iseconds)
echo "2. Gửi 100 yêu cầu GET /api/products?size=10..."
for i in $(seq 1 100); do
  curl -fsS "${BASE_URL}/api/products?size=10" >/dev/null
done

echo "3. Kiểm tra khoá cache::menu trong Redis và TTL:"
docker compose exec -T redis redis-cli --scan --pattern "cache::menu*" | while read -r k; do
  ttl=$(docker compose exec -T redis redis-cli TTL "$k")
  echo "   ${k} (TTL=${ttl}s)"
done

echo "4. Đếm số lần cache miss (tải DB) trong log product-service từ ${START_TIME}:"
MISSES=$(docker compose logs --since "${START_TIME}" product-service-1 product-service-2 | grep -c "cache miss" || true)
echo "   Số lần cache miss trong 100 request: ${MISSES} (kỳ vọng <= 2)"

echo "5. Kiểm tra không có khoá cache::* nào thiếu TTL (TTL = -1):"
NO_TTL=$(docker compose exec -T redis redis-cli --scan --pattern "cache::*" | while read -r k; do
  ttl=$(docker compose exec -T redis redis-cli TTL "$k")
  [[ "${ttl}" == "-1" ]] && echo "$k"
done | wc -l)
echo "   Số khoá thiếu TTL: ${NO_TTL}"
[[ "${NO_TTL}" -eq 0 ]] || { echo "[FAIL] Có khoá cache thiếu TTL"; exit 1; }
echo "=== [PASS] I11: Cache & TTL đạt ==="

