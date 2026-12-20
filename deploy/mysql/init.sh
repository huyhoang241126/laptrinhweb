#!/usr/bin/env bash
set -euo pipefail

echo "Initializing MySQL schemas and isolated users..."

sed \
  -e "s|@@USER_DB_PASSWORD@@|${USER_DB_PASSWORD}|g" \
  -e "s|@@STORE_DB_PASSWORD@@|${STORE_DB_PASSWORD}|g" \
  -e "s|@@PRODUCT_DB_PASSWORD@@|${PRODUCT_DB_PASSWORD}|g" \
  -e "s|@@ORDER_DB_PASSWORD@@|${ORDER_DB_PASSWORD}|g" \
  -e "s|@@PAYMENT_DB_PASSWORD@@|${PAYMENT_DB_PASSWORD}|g" \
  -e "s|@@NOTIFICATION_DB_PASSWORD@@|${NOTIFICATION_DB_PASSWORD}|g" \
  -e "s|@@RECOMMENDATION_DB_PASSWORD@@|${RECOMMENDATION_DB_PASSWORD}|g" \
  -e "s|@@REPORT_MIGRATOR_PASSWORD@@|${REPORT_MIGRATOR_PASSWORD}|g" \
  -e "s|@@REPORT_APP_PASSWORD@@|${REPORT_APP_PASSWORD}|g" \
  -e "s|@@INVENTORY_DB_PASSWORD@@|${INVENTORY_DB_PASSWORD}|g" \
  -e "s|@@MARKETING_DB_PASSWORD@@|${MARKETING_DB_PASSWORD}|g" \
  -e "s|@@HR_DB_PASSWORD@@|${HR_DB_PASSWORD}|g" \
  /templates/init.sql | mysql -u root -p"${MYSQL_ROOT_PASSWORD}"

echo "MySQL initialization completed successfully."

