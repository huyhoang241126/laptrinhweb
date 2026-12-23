#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "${ROOT_DIR}"

TIER="${1:-1}"
REQUIRED_MODULES=()

case "${TIER}" in
  1)
    export APP_TIER=1
    export COMPOSE_PROFILES=""
    STOP_SERVICES=(inventory-service marketing-service hr-service)
    ;;
  2)
    export APP_TIER=2
    export COMPOSE_PROFILES="extended"
    REQUIRED_MODULES=(inventory-service marketing-service)
    STOP_SERVICES=(hr-service)
    ;;
  3)
    export APP_TIER=3
    export COMPOSE_PROFILES="full"
    REQUIRED_MODULES=(inventory-service marketing-service hr-service)
    STOP_SERVICES=()
    ;;
  *)
    echo "Cách dùng: $0 [1|2|3]" >&2
    exit 1
    ;;
esac

if [[ ! -f .env ]]; then
  echo "Chưa có .env. Hãy chạy ./scripts/init-env.sh trước." >&2
  exit 1
fi

# Kiểm tra các module của tầng 2/3 đã tồn tại trong backend/pom.xml chưa
MISSING_MODULES=()
for mod in "${REQUIRED_MODULES[@]}"; do
  if ! grep -q "<module>${mod}</module>" "${ROOT_DIR}/backend/pom.xml" || [[ ! -d "${ROOT_DIR}/backend/${mod}" ]]; then
    MISSING_MODULES+=("${mod}")
  fi
done
if [[ ${#MISSING_MODULES[@]} -gt 0 ]]; then
  echo "[up.sh] LỖI: Tầng ${TIER} chưa được triển khai — thiếu module trong backend/pom.xml: ${MISSING_MODULES[*]}" >&2
  echo "[up.sh] Hiện tại hệ thống chỉ hỗ trợ chạy Tầng 1: ./scripts/up.sh 1" >&2
  exit 1
fi

if [[ ${#STOP_SERVICES[@]} -gt 0 ]]; then
  echo "[up.sh] Dừng các service thuộc tầng cao hơn tầng ${TIER} (nếu đang chạy)..."
  docker compose --profile '*' stop "${STOP_SERVICES[@]}" 2>/dev/null || true
  docker compose --profile '*' rm -f "${STOP_SERVICES[@]}" 2>/dev/null || true
fi

echo "[up.sh] Khởi chạy Mộc Coffee Tầng ${TIER} (APP_TIER=${APP_TIER}, COMPOSE_PROFILES='${COMPOSE_PROFILES}')..."
docker compose up -d --build --remove-orphans --wait

echo ""
echo "=== Địa chỉ truy cập ==="
echo "- Frontend:     http://localhost:8080"
echo "- API Gateway:  http://localhost:8900"
echo "- Eureka:       http://localhost:8761"
echo ""
echo "=== GET /api/system/features ==="
curl -fsS http://localhost:8900/api/system/features || echo "(gateway chưa phản hồi)"
echo ""
