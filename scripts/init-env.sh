#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env"
EXAMPLE_FILE="${ROOT_DIR}/.env.example"

if [[ ! -f "${EXAMPLE_FILE}" ]]; then
  echo "[init-env] LỖI: Không tìm thấy tệp mẫu ${EXAMPLE_FILE}. Hãy kiểm tra lại kho mã." >&2
  exit 1
fi

if [[ -f "${ENV_FILE}" ]]; then
  echo "[init-env] .env đã tồn tại tại ${ENV_FILE} — không ghi đè."
  exit 0
fi

cp "${EXAMPLE_FILE}" "${ENV_FILE}"

# Thay từng CHANGE_ME bằng chuỗi ngẫu nhiên riêng biệt (48 bytes base64, bỏ /, +, =)
tmp_file="$(mktemp)"
while IFS= read -r line || [[ -n "${line}" ]]; do
  if [[ "${line}" == *"=CHANGE_ME" ]]; then
    key="${line%%=*}"
    secret="$(openssl rand -base64 48 | tr -d '/+=\n')"
    printf '%s=%s\n' "${key}" "${secret}" >> "${tmp_file}"
  else
    printf '%s\n' "${line}" >> "${tmp_file}"
  fi
done < "${ENV_FILE}"

mv "${tmp_file}" "${ENV_FILE}"
chmod 600 "${ENV_FILE}"
echo "[init-env] Đã tạo ${ENV_FILE} với các bí mật ngẫu nhiên."

