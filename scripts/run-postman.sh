#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
EVIDENCE_DIR="${ROOT_DIR}/docs/evidence"
COLLECTION="${ROOT_DIR}/postman/cafe-gateway.postman_collection.json"
ENVIRONMENT="${ROOT_DIR}/postman/cafe-local.postman_environment.json"

BASE_URL="${BASE_URL:-http://localhost:8900}"
SEED_PASS="${SEED_PASS:-Demo@1234}"
CUSTOMER_EMAIL="${CUSTOMER_EMAIL:-customer@cafe.local}"
CUSTOMER_PASSWORD="${CUSTOMER_PASSWORD:-${SEED_PASS}}"
OWNER_EMAIL="${OWNER_EMAIL:-admin@cafe.local}"
OWNER_PASSWORD="${OWNER_PASSWORD:-${SEED_PASS}}"
STAFF_EMAIL="${STAFF_EMAIL:-cashier@cafe.local}"
STAFF_PASSWORD="${STAFF_PASSWORD:-${SEED_PASS}}"

mkdir -p "${EVIDENCE_DIR}"

ALL_LOG="${EVIDENCE_DIR}/lab6-newman-all.txt"
LB_JSON="${EVIDENCE_DIR}/lab6-newman-lb.json"

echo "=== Lab 6: Chạy toàn bộ Postman Collection qua Newman ==="
npx --yes newman run "${COLLECTION}" \
  -e "${ENVIRONMENT}" \
  --env-var "baseUrl=${BASE_URL}" \
  --env-var "customerEmail=${CUSTOMER_EMAIL}" \
  --env-var "customerPassword=${CUSTOMER_PASSWORD}" \
  --env-var "ownerEmail=${OWNER_EMAIL}" \
  --env-var "ownerPassword=${OWNER_PASSWORD}" \
  --env-var "staffEmail=${STAFF_EMAIL}" \
  --env-var "staffPassword=${STAFF_PASSWORD}" \
  --color off \
  2>&1 | tee "${ALL_LOG}"
ALL_STATUS="${PIPESTATUS[0]}"

echo ""
echo "=== Lab 6: Chạy benchmark Cân bằng tải (Lab 5) — 100 lượt, delay 40ms ==="
npx --yes newman run "${COLLECTION}" \
  -e "${ENVIRONMENT}" \
  --folder "Cân bằng tải (Lab 5)" \
  -n 100 \
  --delay-request 40 \
  --env-var "baseUrl=${BASE_URL}" \
  --reporters cli,json \
  --reporter-json-export "${LB_JSON}" \
  --color off
LB_STATUS=$?

echo ""
echo "Đã lưu kết quả tại:"
echo "  - ${ALL_LOG}"
echo "  - ${LB_JSON}"

if [[ "${ALL_STATUS}" -ne 0 || "${LB_STATUS}" -ne 0 ]]; then
  echo "[FAIL] Newman kết thúc với mã lỗi (all=${ALL_STATUS}, lb=${LB_STATUS})" >&2
  exit 1
fi
echo "[PASS] Toàn bộ Newman suite & cân bằng tải đều đạt"
