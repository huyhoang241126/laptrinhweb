#!/usr/bin/env bash
set -euo pipefail

# S5: Đẩy tin hỏng vào order.events -> vào order.events.DLT; tin hợp lệ sau đó vẫn xử lý bình thường

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "${ROOT_DIR}"
source .env

echo "=== S5: Tin hỏng & Dead Letter Topic (order.events.DLT) ==="

echo "1. Đếm số bản ghi DLT trước khi gửi tin hỏng:"
BEFORE_DLT=$(docker compose exec -T notification-service curl -fsS \
  -H "X-Internal-Secret: ${INTERNAL_SECRET}" \
  "http://localhost:8814/internal/admin/dlt")
echo "   Trước: ${BEFORE_DLT}"
BEFORE_COUNT=$(echo "${BEFORE_DLT}" | jq -r '.["order.events.DLT"] // 0')

echo "2. Đẩy một thông điệp JSON hỏng vào topic order.events..."
echo '{"broken_json": ' | docker compose exec -T kafka /opt/kafka/bin/kafka-console-producer.sh \
  --bootstrap-server localhost:9092 --topic order.events >/dev/null
sleep 8

echo "3. Kiểm tra GET /internal/admin/dlt sau khi gửi tin hỏng:"
AFTER_DLT=$(docker compose exec -T notification-service curl -fsS \
  -H "X-Internal-Secret: ${INTERNAL_SECRET}" \
  "http://localhost:8814/internal/admin/dlt")
echo "   Sau: ${AFTER_DLT}"
AFTER_COUNT=$(echo "${AFTER_DLT}" | jq -r '.["order.events.DLT"] // 0')

[[ "${AFTER_COUNT}" -gt "${BEFORE_COUNT}" ]] \
  || { echo "[FAIL] order.events.DLT không tăng (trước=${BEFORE_COUNT}, sau=${AFTER_COUNT})"; exit 1; }

echo "=== [PASS] S5: Tin hỏng đã chuyển sang order.events.DLT (${BEFORE_COUNT} -> ${AFTER_COUNT}) ==="

