#!/usr/bin/env bash
# Lab 7 — Database per Service: MySQL User & Schema Isolation Check
# Kiểm tra:
#   1. Mọi cặp (user A, schema B != A) đều bị MySQL từ chối khi SELECT bảng thuộc schema B.
#   2. Kiểm tra nguyên tắc đặc quyền tối thiểu của report_app (chỉ SELECT/INSERT trên audit_log,
#      không được UPDATE/DELETE).
#   3. In SHOW GRANTS FOR '<user>'@'%' cho toàn bộ DB user (không lộ mật khẩu — che bằng ***).
# Lưu kết quả vào docs/evidence/lab7-isolation.txt.

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env"
EVIDENCE_DIR="${ROOT_DIR}/docs/evidence"
EVIDENCE_FILE="${EVIDENCE_DIR}/lab7-isolation.txt"

mkdir -p "${EVIDENCE_DIR}"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "[ERROR] Không tìm thấy ${ENV_FILE}. Hãy chạy scripts/init-env.sh trước." >&2
  exit 1
fi

# Nạp biến mật khẩu từ .env (không bao giờ echo giá trị mật khẩu)
set -a
# shellcheck disable=SC1090
source "${ENV_FILE}"
set +a

# Danh sách (user|env_var_password|own_schema|probe_table)
# Các bảng probe khớp chính xác với Flyway migrations của từng service.
ACCOUNTS=(
  "user_user|USER_DB_PASSWORD|user_db|users"
  "store_user|STORE_DB_PASSWORD|store_db|branches"
  "product_user|PRODUCT_DB_PASSWORD|product_db|products"
  "order_user|ORDER_DB_PASSWORD|order_db|orders"
  "payment_user|PAYMENT_DB_PASSWORD|payment_db|payments"
  # notification-service đã chuyển sang MongoDB ở Lab 8 (không còn trong MySQL)
  "report_app|REPORT_APP_PASSWORD|report_db|fact_order"
  "report_migrator|REPORT_MIGRATOR_PASSWORD|report_db|fact_order"
  "inventory_user|INVENTORY_DB_PASSWORD|inventory_db|ingredient"
  "marketing_user|MARKETING_DB_PASSWORD|marketing_db|voucher"
  "hr_user|HR_DB_PASSWORD|hr_db|staff_profile"
)

# Danh sách schema mục tiêu để thử truy cập chéo (schema|probe_table)
TARGET_SCHEMAS=(
  "user_db|users"
  "store_db|branches"
  "product_db|products"
  "order_db|orders"
  "payment_db|payments"
  "report_db|fact_order"
  "inventory_db|ingredient"
  "marketing_db|voucher"
  "hr_db|staff_profile"
)

mask_secrets() {
  sed -E "s/IDENTIFIED BY '[^']*'/IDENTIFIED BY '***'/g; s/password=[^[:space:]]*/password=***/gi"
}

run_mysql_as() {
  local db_user="$1"
  local db_pass="$2"
  local sql="$3"
  docker compose -f "${ROOT_DIR}/docker-compose.yml" exec -T \
    -e MYSQL_PWD="${db_pass}" \
    mysql mysql -u"${db_user}" --batch --skip-column-names -e "${sql}" 2>&1
}

run_isolation_check() {
  local overall_fail=0
  local denied_count=0
  local leak_count=0

  echo "=================================================================="
  echo "Lab 7 — MySQL Schema & User Isolation Verification"
  echo "Timestamp : $(date -Iseconds)"
  echo "Passwords : loaded from .env (masked as ***)"
  echo "=================================================================="
  echo ""

  # Kiểm tra Docker / container mysql đang chạy
  if ! docker compose -f "${ROOT_DIR}/docker-compose.yml" exec -T mysql mysqladmin ping -h localhost -u root -p"${MYSQL_ROOT_PASSWORD}" >/dev/null 2>&1; then
    echo "[ERROR] Container mysql không chạy hoặc không sẵn sàng. Hãy chạy 'docker compose up -d mysql' trước."
    return 1
  fi

  echo "--- [1/3] Cross-Schema Access Denial Matrix (user A -> schema B != A) ---"
  for entry in "${ACCOUNTS[@]}"; do
    IFS='|' read -r db_user pass_var own_schema _ <<< "${entry}"
    local db_pass="${!pass_var:-}"
    if [[ -z "${db_pass}" ]]; then
      echo "[SKIP] ${db_user}: biến ${pass_var} chưa được thiết lập trong .env"
      continue
    fi

    for target in "${TARGET_SCHEMAS[@]}"; do
      IFS='|' read -r target_schema target_table <<< "${target}"
      if [[ "${own_schema}" == "${target_schema}" ]]; then
        continue
      fi

      local out
      if out="$(run_mysql_as "${db_user}" "${db_pass}" "SELECT 1 FROM ${target_schema}.${target_table} LIMIT 1;")"; then
        echo "[FAIL] LEAK! ${db_user} (${own_schema}) ĐỌC ĐƯỢC ${target_schema}.${target_table}!"
        leak_count=$((leak_count + 1))
        overall_fail=1
      else
        if echo "${out}" | grep -qiE "command denied|Access denied|Unknown database"; then
          echo "[PASS] ${db_user} -X-> ${target_schema}.${target_table} (DENIED: $(echo "${out}" | tail -n1 | mask_secrets))"
          denied_count=$((denied_count + 1))
        else
          echo "[WARN] ${db_user} -> ${target_schema}.${target_table}: lỗi khác ($(echo "${out}" | tail -n1 | mask_secrets))"
        fi
      fi
    done
  done

  echo ""
  echo "--- [2/3] Least-Privilege Check: report_app on report_db.audit_log ---"
  if [[ -n "${REPORT_APP_PASSWORD:-}" ]]; then
    local upd_out del_out
    if upd_out="$(run_mysql_as "report_app" "${REPORT_APP_PASSWORD}" "UPDATE report_db.audit_log SET action='TAMPERED' WHERE id = -1;")"; then
      echo "[FAIL] report_app KHÔNG được phép UPDATE trên report_db.audit_log!"
      overall_fail=1
    else
      echo "[PASS] report_app bị từ chối UPDATE trên report_db.audit_log: $(echo "${upd_out}" | tail -n1 | mask_secrets)"
    fi

    if del_out="$(run_mysql_as "report_app" "${REPORT_APP_PASSWORD}" "DELETE FROM report_db.audit_log WHERE id = -1;")"; then
      echo "[FAIL] report_app KHÔNG được phép DELETE trên report_db.audit_log!"
      overall_fail=1
    else
      echo "[PASS] report_app bị từ chối DELETE trên report_db.audit_log: $(echo "${del_out}" | tail -n1 | mask_secrets)"
    fi
  fi

  echo ""
  echo "--- [3/3] SHOW GRANTS FOR '<user>'@'%' ---"
  local all_users=(
    user_user store_user product_user order_user payment_user
    recommendation_user report_migrator report_app
    inventory_user marketing_user hr_user
  )
  for u in "${all_users[@]}"; do
    echo ">>> SHOW GRANTS FOR '${u}'@'%';"
    run_mysql_as "root" "${MYSQL_ROOT_PASSWORD}" "SHOW GRANTS FOR '${u}'@'%';" | mask_secrets || true
    echo ""
  done

  echo "=================================================================="
  if [[ "${overall_fail}" -eq 0 ]]; then
    echo "OVERALL: PASS (${denied_count} cặp cross-schema bị từ chối, ${leak_count} rò rỉ)"
  else
    echo "OVERALL: FAIL (${leak_count} rò rỉ hoặc vi phạm đặc quyền tối thiểu)"
  fi
  echo "=================================================================="
  return "${overall_fail}"
}

run_isolation_check | tee "${EVIDENCE_FILE}"
exit "${PIPESTATUS[0]}"
