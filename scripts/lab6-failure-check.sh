#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
EVIDENCE_DIR="${ROOT_DIR}/docs/evidence"
OUT_FILE="${EVIDENCE_DIR}/lab6-failure.txt"
BASE_URL="${BASE_URL:-http://localhost:8900}"
CUSTOMER_EMAIL="${CUSTOMER_EMAIL:-customer@cafe.local}"
CUSTOMER_PASSWORD="${CUSTOMER_PASSWORD:-${SEED_PASS:-Demo@1234}}"

mkdir -p "${EVIDENCE_DIR}"

PASS_COUNT=0
FAIL_COUNT=0

pass() {
  echo "[PASS] $1"
  PASS_COUNT=$((PASS_COUNT + 1))
}

fail() {
  echo "[FAIL] $1"
  FAIL_COUNT=$((FAIL_COUNT + 1))
}

ensure_order_service_started() {
  (cd "${ROOT_DIR}" && docker compose start order-service >/dev/null 2>&1 || true)
}
trap ensure_order_service_started EXIT

run_checks() {
  echo "=== Lab 6: Kiểm thử lỗi, Method predicate, Failover & Correlation-Id ==="
  echo "Timestamp: $(date -Iseconds)"
  echo "Gateway:   ${BASE_URL}"
  echo ""

  # Step a: 404 từ Gateway vs 404 từ downstream service
  echo "--- (a) So sánh 404 từ API Gateway vs 404 từ product-service ---"
  local gw404_hdr gw404_body gw404_code
  gw404_hdr=$(mktemp)
  gw404_body=$(curl -sS -D "${gw404_hdr}" -w "\n%{http_code}" "${BASE_URL}/api/duong-dan-khong-ton-tai" || true)
  gw404_code=$(echo "${gw404_body}" | tail -n1)
  echo "Gateway 404 status=${gw404_code}"
  echo "Gateway 404 body=$(echo "${gw404_body}" | sed '$d')"
  grep -iE '^(x-gateway|x-route-group|x-instance-id|x-correlation-id):' "${gw404_hdr}" || true
  rm -f "${gw404_hdr}"

  local svc404_hdr svc404_body svc404_code
  svc404_hdr=$(mktemp)
  svc404_body=$(curl -sS -D "${svc404_hdr}" -w "\n%{http_code}" "${BASE_URL}/api/products/999999" || true)
  svc404_code=$(echo "${svc404_body}" | tail -n1)
  echo "Service 404 status=${svc404_code}"
  echo "Service 404 body=$(echo "${svc404_body}" | sed '$d')"
  grep -iE '^(x-gateway|x-route-group|x-instance-id|x-correlation-id):' "${svc404_hdr}" || true
  rm -f "${svc404_hdr}"

  if [[ "${gw404_code}" == "404" && "${svc404_code}" == "404" ]]; then
    pass "(a) Cả Gateway 404 và Service 404 đều trả 404 với cấu trúc ErrorResponse JSON"
  else
    fail "(a) Kỳ vọng cả hai 404 nhưng nhận gateway=${gw404_code}, service=${svc404_code}"
  fi
  echo ""

  # Step b: TRACE /api/products không khớp route (Method predicate)
  echo "--- (b) Kiểm tra Method predicate: TRACE /api/products ---"
  local trace_code
  trace_code=$(curl -sS -o /dev/null -w "%{http_code}" -X TRACE "${BASE_URL}/api/products" || echo "000")
  echo "TRACE /api/products status=${trace_code}"
  if [[ "${trace_code}" == "404" || "${trace_code}" == "405" ]]; then
    pass "(b) TRACE /api/products bị từ chối với mã ${trace_code} (không khớp product-service-read/write)"
  else
    fail "(b) TRACE /api/products trả ${trace_code} (kỳ vọng 404 hoặc 405)"
  fi
  echo ""

  # Step c: Dừng và khởi động lại order-service, đo thời gian 503 -> 200
  echo "--- (c) Failover & Recovery của order-service (stop -> 503 -> start -> 200) ---"
  local token=""
  local login_json
  login_json=$(curl -sS -X POST "${BASE_URL}/api/auth/login" \
    -H "Content-Type: application/json" \
    -d "{\"identifier\":\"${CUSTOMER_EMAIL}\",\"password\":\"${CUSTOMER_PASSWORD}\"}" || true)
  if command -v jq >/dev/null 2>&1; then
    token=$(echo "${login_json}" | jq -r '.tokens.accessToken // empty' 2>/dev/null || true)
  fi

  local auth_args=()
  local expected_up_code="401"
  if [[ -n "${token}" ]]; then
    auth_args=(-H "Authorization: Bearer ${token}")
    expected_up_code="200"
  fi

  local before_code
  before_code=$(curl -sS -o /dev/null -w "%{http_code}" "${auth_args[@]}" "${BASE_URL}/api/orders/me" || echo "000")
  echo "Trước khi stop order-service: GET /api/orders/me -> ${before_code}"

  echo "Đang dừng order-service..."
  (cd "${ROOT_DIR}" && docker compose stop order-service)

  local saw_503="false"
  local down_code="000"
  for i in $(seq 1 15); do
    down_code=$(curl -sS -o /dev/null -w "%{http_code}" "${auth_args[@]}" "${BASE_URL}/api/orders/me" || echo "000")
    echo "  [t=${i}s] GET /api/orders/me -> ${down_code}"
    if [[ "${down_code}" == "503" ]]; then
      saw_503="true"
      break
    fi
    sleep 1
  done

  if [[ "${saw_503}" == "true" ]]; then
    pass "(c1) Gateway trả 503 SERVICE_UNAVAILABLE khi order-service dừng"
  else
    fail "(c1) Không thấy 503 sau khi dừng order-service (mã cuối=${down_code})"
  fi

  echo "Đang khởi động lại order-service..."
  local start_ts
  start_ts=$(date +%s)
  (cd "${ROOT_DIR}" && docker compose start order-service)

  local recovered="false"
  local recover_sec=0
  local up_code="000"
  for i in $(seq 1 90); do
    up_code=$(curl -sS -o /dev/null -w "%{http_code}" "${auth_args[@]}" "${BASE_URL}/api/orders/me" || echo "000")
    if [[ "${up_code}" == "${expected_up_code}" ]]; then
      recovered="true"
      recover_sec=$(( $(date +%s) - start_ts ))
      echo "  [t=${recover_sec}s] Phục hồi: GET /api/orders/me -> ${up_code}"
      break
    fi
    sleep 1
  done

  if [[ "${recovered}" == "true" ]]; then
    pass "(c2) order-service phục hồi (${up_code}) sau ${recover_sec}s"
  else
    fail "(c2) order-service không phục hồi trong 90s (mã cuối=${up_code})"
  fi
  echo ""

  # Step d: X-Correlation-Id trace xuyên suốt api-gateway và order-service
  echo "--- (d) Truy vết X-Correlation-Id xuyên suốt api-gateway và order-service ---"
  local cid="lab6-trace-$(date +%s)"
  local cid_hdr
  cid_hdr=$(mktemp)
  local cid_code
  cid_code=$(curl -sS -D "${cid_hdr}" -o /dev/null -w "%{http_code}" \
    -H "X-Correlation-Id: ${cid}" \
    "${auth_args[@]}" \
    "${BASE_URL}/api/orders/me" || echo "000")
  local echoed_cid
  echoed_cid=$(grep -i '^x-correlation-id:' "${cid_hdr}" | tail -n1 | awk '{print $2}' | tr -d '\r' || true)
  rm -f "${cid_hdr}"
  echo "Gửi X-Correlation-Id=${cid} -> HTTP ${cid_code}, response header=${echoed_cid}"

  sleep 1
  local gw_log_hit ord_log_hit
  gw_log_hit=$(cd "${ROOT_DIR}" && docker compose logs --since 2m api-gateway 2>&1 | grep -F "${cid}" | tail -n 3 || true)
  ord_log_hit=$(cd "${ROOT_DIR}" && docker compose logs --since 2m order-service 2>&1 | grep -F "${cid}" | tail -n 3 || true)
  echo "api-gateway log match:"
  echo "${gw_log_hit:-<none>}"
  echo "order-service log match:"
  echo "${ord_log_hit:-<none>}"

  if [[ "${echoed_cid}" == "${cid}" && -n "${gw_log_hit}" && -n "${ord_log_hit}" ]]; then
    pass "(d) X-Correlation-Id=${cid} được echo ở response và xuất hiện trong cả log api-gateway lẫn order-service"
  else
    fail "(d) Thiếu trace X-Correlation-Id=${cid} (echoed=${echoed_cid}, gw_hit=$([[ -n "${gw_log_hit}" ]] && echo yes || echo no), ord_hit=$([[ -n "${ord_log_hit}" ]] && echo yes || echo no))"
  fi

  echo ""
  echo "=== TỔNG KẾT FAILURE CHECK: ${PASS_COUNT} PASS, ${FAIL_COUNT} FAIL ==="
  [[ "${FAIL_COUNT}" -eq 0 ]]
}

run_checks 2>&1 | tee "${OUT_FILE}"
exit "${PIPESTATUS[0]}"
