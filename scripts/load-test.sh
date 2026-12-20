#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8900}"
echo "=== Load Balancing Test (S2 / Lab 5): 100 requests to GET /api/products ==="

count_instances() {
  local n="$1"
  local tmp=$(mktemp)
  local errors=0
  for i in $(seq 1 "${n}"); do
    hdr=$(curl -sS -D - -o /dev/null "${BASE_URL}/api/products?size=1" 2>/dev/null || true)
    code=$(echo "${hdr}" | head -1 | awk '{print $2}')
    inst=$(echo "${hdr}" | grep -i '^x-instance-id:' | tail -1 | awk '{print $2}' | tr -d '\r')
    if [[ "${code}" == "200" && -n "${inst}" ]]; then
      echo "${inst}" >> "${tmp}"
    else
      errors=$((errors + 1))
    fi
  done
  sort "${tmp}" | uniq -c
  echo "Errors: ${errors}/${n}"
  rm -f "${tmp}"
}

echo "--- Bước 1: Cả product-service-1 và product-service-2 đều chạy (100 req) ---"
count_instances 100

echo ""
echo "--- Bước 2: Dừng product-service-2, chờ 22 giây cho Eureka & LoadBalancer cập nhật ---"
docker compose stop product-service-2
sleep 22
echo "Chạy 40 request khi chỉ còn product-service-1:"
count_instances 40

echo ""
echo "--- Bước 3: Bật lại product-service-2, chờ healthy và kiểm tra lại (40 req) ---"
docker compose start product-service-2
for i in $(seq 1 30); do
  if docker compose ps product-service-2 | grep -q "(healthy)"; then
    break
  fi
  sleep 3
done
sleep 10
count_instances 40

