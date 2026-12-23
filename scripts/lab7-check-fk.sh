#!/usr/bin/env bash
# Lab 7 — Database per Service: Foreign Key & Cross-Schema Audit Script
# Kiểm tra:
#   1. Mọi ràng buộc REFERENCES <table> trong Flyway migration của từng service
#      đều chỉ trỏ tới bảng được tạo trong CÙNG service đó (không có FK xuyên schema).
#   2. Không có câu truy vấn cross-schema (*_db.) trong mã nguồn Java và SQL
#      (ngoại trừ deploy/mysql/init.sql, file test, và GRANT trên chính schema của service).

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BACKEND_DIR="${ROOT_DIR}/backend"
EVIDENCE_DIR="${ROOT_DIR}/docs/evidence"
EVIDENCE_FILE="${EVIDENCE_DIR}/lab7-fk-check.txt"

mkdir -p "${EVIDENCE_DIR}"

run_audit() {
  local overall_fail=0
  local total_services=0
  local total_fks=0

  echo "=================================================================="
  echo "Lab 7 — Foreign Key & Cross-Schema Audit"
  echo "Timestamp : $(date -Iseconds)"
  echo "Workspace : ${ROOT_DIR}"
  echo "=================================================================="
  echo ""
  echo "--- [1/2] Flyway Migration Foreign Key Check (Same-Service Only) ---"

  for svc_dir in "${BACKEND_DIR}"/*-service; do
    [[ -d "${svc_dir}" ]] || continue
    local svc_name
    svc_name="$(basename "${svc_dir}")"
    local mig_dir="${svc_dir}/src/main/resources/db/migration"

    if [[ ! -d "${mig_dir}" ]] || ! ls "${mig_dir}"/*.sql >/dev/null 2>&1; then
      echo "[INFO] ${svc_name}: không có Flyway migration (bỏ qua kiểm tra FK)"
      continue
    fi

    total_services=$((total_services + 1))

    # Thu thập toàn bộ tên bảng được CREATE TABLE trong migration của service này
    local created_tables
    created_tables="$(
      grep -hiE 'CREATE[[:space:]]+TABLE([[:space:]]+IF[[:space:]]+NOT[[:space:]]+EXISTS)?[[:space:]]+`?[a-zA-Z0-9_]+`?' "${mig_dir}"/*.sql 2>/dev/null \
        | sed -E 's/.*CREATE[[:space:]]+TABLE([[:space:]]+IF[[:space:]]+NOT[[:space:]]+EXISTS)?[[:space:]]+`?([a-zA-Z0-9_]+)`?.*/\2/I' \
        | tr '[:upper:]' '[:lower:]' \
        | sort -u || true
    )"

    # Thu thập toàn bộ bảng được tham chiếu bởi REFERENCES <target>
    local ref_entries
    ref_entries="$(
      grep -hniE 'REFERENCES[[:space:]]+`?[a-zA-Z0-9_.`]+`?' "${mig_dir}"/*.sql 2>/dev/null \
        | sed -E 's/.*REFERENCES[[:space:]]+`?([a-zA-Z0-9_.`]+)`?.*/\1/I' \
        | tr -d '`' \
        | tr '[:upper:]' '[:lower:]' || true
    )"

    local svc_fail=0
    local svc_fk_count=0
    if [[ -n "${ref_entries}" ]]; then
      while IFS= read -r ref_target; do
        [[ -z "${ref_target}" ]] && continue
        svc_fk_count=$((svc_fk_count + 1))
        total_fks=$((total_fks + 1))

        # Nếu ref_target chứa dấu chấm (schema.table) -> vi phạm cross-schema ngay lập tức
        if [[ "${ref_target}" == *.* ]]; then
          echo "  [FAIL] ${svc_name}: phát hiện REFERENCES có prefix schema: ${ref_target}"
          svc_fail=1
          overall_fail=1
        elif ! echo "${created_tables}" | grep -qx "${ref_target}"; then
          echo "  [FAIL] ${svc_name}: REFERENCES '${ref_target}' không thuộc bảng nào trong migration của ${svc_name}"
          svc_fail=1
          overall_fail=1
        fi
      done <<< "${ref_entries}"
    fi

    local table_count
    table_count="$(echo "${created_tables}" | grep -c . || true)"
    if [[ "${svc_fail}" -eq 0 ]]; then
      echo "[PASS] ${svc_name}: ${table_count} bảng, ${svc_fk_count} ràng buộc REFERENCES — tất cả đều nội bộ trong ${svc_name}"
    fi
  done

  echo ""
  echo "--- [2/2] Cross-Schema Query Scan (_db. trong Java & SQL) ---"

  local cross_hits=0
  # Quét tất cả file .java và .sql trong backend/*/src/main (bỏ qua test và deploy/mysql/init.sql)
  while IFS= read -r file; do
    [[ -z "${file}" ]] && continue
    local rel_path="${file#${ROOT_DIR}/}"
    local svc_name
    svc_name="$(echo "${rel_path}" | awk -F/ '{print $2}')"
    local own_schema="${svc_name%-service}_db"

    while IFS= read -r match_line; do
      [[ -z "${match_line}" ]] && continue
      # Cho phép lệnh GRANT của chính service trong afterMigrate callback trên schema của chính nó
      if [[ "${rel_path}" == *"/afterMigrate__"* ]] && echo "${match_line}" | grep -qiE "GRANT[[:space:]].*ON[[:space:]]+${own_schema}\."; then
        echo "[INFO] ${rel_path}: bỏ qua GRANT nội bộ trên schema ${own_schema} (${match_line})"
        continue
      fi
      echo "[FAIL] Phát hiện tham chiếu *_db. tại ${rel_path}: ${match_line}"
      cross_hits=$((cross_hits + 1))
      overall_fail=1
    done < <(grep -nE '[a-zA-Z0-9_]+_db\.' "${file}" 2>/dev/null || true)
  done < <(find "${BACKEND_DIR}" -path "*/src/main/*" \( -name "*.java" -o -name "*.sql" \) | sort)

  if [[ "${cross_hits}" -eq 0 ]]; then
    echo "[PASS] Không phát hiện câu truy vấn cross-schema (*_db.) nào trong mã nguồn Java & SQL (src/main)"
  fi

  echo ""
  echo "=================================================================="
  if [[ "${overall_fail}" -eq 0 ]]; then
    echo "OVERALL: PASS (Đã kiểm tra ${total_services} service có migration, ${total_fks} FK nội bộ, 0 vi phạm cross-schema)"
  else
    echo "OVERALL: FAIL (Phát hiện vi phạm FK hoặc cross-schema)"
  fi
  echo "=================================================================="

  return "${overall_fail}"
}

run_audit | tee "${EVIDENCE_FILE}"
exit "${PIPESTATUS[0]}"
