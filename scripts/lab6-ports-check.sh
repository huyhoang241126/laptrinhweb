#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
EVIDENCE_DIR="${ROOT_DIR}/docs/evidence"
OUT_FILE="${EVIDENCE_DIR}/lab6-ports.txt"
mkdir -p "${EVIDENCE_DIR}"

PASS_COUNT=0
FAIL_COUNT=0

log() {
  echo "$@"
}

pass() {
  echo "[PASS] $1"
  PASS_COUNT=$((PASS_COUNT + 1))
}

fail() {
  echo "[FAIL] $1"
  FAIL_COUNT=$((FAIL_COUNT + 1))
}

run_checks() {
  log "=== Lab 6: Kiểm tra ẩn cổng dịch vụ & mạng nội bộ cafe-net ==="
  log "Timestamp: $(date -Iseconds)"
  log ""

  log "--- 1. Danh sách container và cổng publish (docker compose ps) ---"
  (cd "${ROOT_DIR}" && docker compose ps --format "table {{.Name}}\t{{.Service}}\t{{.Status}}\t{{.Ports}}")
  log ""

  log "--- 2. Kiểm tra các cổng business service & hạ tầng bị từ chối từ localhost ---"
  local blocked_ports=(8810 8811 8812 8813 8814 8815 8816 8817 8818 8819 8820 3306 6379 9092 27017)
  for port in "${blocked_ports[@]}"; do
    local err_out=""
    if err_out=$(curl -sS --max-time 2 "http://127.0.0.1:${port}/" 2>&1); then
      fail "Cổng localhost:${port} KHÔNG nên truy cập được từ host nhưng vẫn phản hồi!"
    else
      if echo "${err_out}" | grep -qiE "Failed to connect|Connection refused|couldn't connect|Empty reply|reset"; then
        pass "localhost:${port} bị từ chối kết nối (đã ẩn khỏi host): ${err_out}"
      else
        pass "localhost:${port} không mở cho host: ${err_out}"
      fi
    fi
  done
  log ""

  log "--- 3. Kiểm tra cổng công khai API Gateway (8900) ---"
  local gw_code
  gw_code=$(curl -sS -o /dev/null -w "%{http_code}" --max-time 5 "http://127.0.0.1:8900/actuator/health" || echo "000")
  if [[ "${gw_code}" == "200" ]]; then
    pass "API Gateway localhost:8900/actuator/health trả 200 OK"
  else
    fail "API Gateway localhost:8900/actuator/health trả ${gw_code} (kỳ vọng 200)"
  fi
  log ""

  log "--- 4. Chứng minh giao tiếp nội bộ qua DNS trên mạng cafe-net (docker compose exec) ---"
  local internal_targets=(
    "http://product-service-1:8810/actuator/health"
    "http://order-service:8813/actuator/health"
    "http://store-service:8815/actuator/health"
    "http://eureka-server:8761/actuator/health"
  )
  for target in "${internal_targets[@]}"; do
    local body=""
    if body=$(cd "${ROOT_DIR}" && docker compose exec -T api-gateway curl -fsS --max-time 5 "${target}" 2>&1); then
      pass "Nội bộ cafe-net gọi ${target} thành công: ${body}"
    else
      fail "Nội bộ cafe-net gọi ${target} thất bại: ${body}"
    fi
  done

  log ""
  log "=== TỔNG KẾT PORTS CHECK: ${PASS_COUNT} PASS, ${FAIL_COUNT} FAIL ==="
  [[ "${FAIL_COUNT}" -eq 0 ]]
}

run_checks 2>&1 | tee "${OUT_FILE}"
exit "${PIPESTATUS[0]}"
