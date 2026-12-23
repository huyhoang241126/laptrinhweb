#!/usr/bin/env bash
set -euo pipefail

# S8: MySQL mất rồi có lại — health DOWN & ghi trả 503, bật lại tự hồi phục không cần restart service

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "${ROOT_DIR}"

BASE_URL="${BASE_URL:-http://localhost:8900}"

echo "=== S8: MySQL stop & auto-recovery ==="

echo "1. Dừng MySQL..."
docker compose stop mysql
sleep 5

echo "2. Kiểm tra readiness health của product-service (kỳ vọng DOWN / HTTP 503):"
HEALTH_CODE=$(docker compose exec -T product-service-1 curl -sS -o /dev/null -w "%{http_code}" http://localhost:8810/actuator/health/readiness || true)
echo "   product-service-1 /actuator/health/readiness -> HTTP ${HEALTH_CODE}"
[[ "${HEALTH_CODE}" == "503" ]] || { docker compose start mysql; echo "[FAIL] Kỳ vọng health 503 khi MySQL tắt"; exit 1; }

echo "3. Bật lại MySQL và chờ service tự hồi phục (không restart service)..."
docker compose start mysql
for i in $(seq 1 30); do
  if docker compose ps mysql | grep -q "(healthy)"; then break; fi
  sleep 2
done

RECOVERED=0
for i in $(seq 1 20); do
  CODE=$(docker compose exec -T product-service-1 curl -sS -o /dev/null -w "%{http_code}" http://localhost:8810/actuator/health/readiness || true)
  if [[ "${CODE}" == "200" ]]; then
    RECOVERED=1
    break
  fi
  sleep 2
done
[[ "${RECOVERED}" -eq 1 ]] || { echo "[FAIL] product-service-1 không tự hồi phục sau khi MySQL lên"; exit 1; }

MENU_CODE=$(curl -sS -o /dev/null -w "%{http_code}" "${BASE_URL}/api/products?size=1")
echo "   Sau khi MySQL lên: GET /api/products -> HTTP ${MENU_CODE}"
[[ "${MENU_CODE}" == "200" ]] || { echo "[FAIL] API vẫn lỗi sau khi MySQL hồi phục"; exit 1; }
echo "=== [PASS] S8: MySQL mất & tự hồi phục đạt ==="

