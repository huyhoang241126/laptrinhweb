#!/bin/bash
set -e

echo "Initializing MySQL databases and users..."

mysql -u root -p"${MYSQL_ROOT_PASSWORD}" <<EOSQL
-- Create schemas
CREATE DATABASE IF NOT EXISTS user_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS product_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS order_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS store_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS payment_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS notification_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

-- Create users and grant privileges
CREATE USER IF NOT EXISTS 'user_user'@'%' IDENTIFIED BY '${USER_DB_PASSWORD}';
GRANT ALL PRIVILEGES ON user_db.* TO 'user_user'@'%';

CREATE USER IF NOT EXISTS 'product_user'@'%' IDENTIFIED BY '${PRODUCT_DB_PASSWORD}';
GRANT ALL PRIVILEGES ON product_db.* TO 'product_user'@'%';

CREATE USER IF NOT EXISTS 'order_user'@'%' IDENTIFIED BY '${ORDER_DB_PASSWORD}';
GRANT ALL PRIVILEGES ON order_db.* TO 'order_user'@'%';

CREATE USER IF NOT EXISTS 'store_user'@'%' IDENTIFIED BY '${STORE_DB_PASSWORD}';
GRANT ALL PRIVILEGES ON store_db.* TO 'store_user'@'%';

CREATE USER IF NOT EXISTS 'payment_user'@'%' IDENTIFIED BY '${PAYMENT_DB_PASSWORD}';
GRANT ALL PRIVILEGES ON payment_db.* TO 'payment_user'@'%';

CREATE USER IF NOT EXISTS 'notification_user'@'%' IDENTIFIED BY '${NOTIFICATION_DB_PASSWORD}';
GRANT ALL PRIVILEGES ON notification_db.* TO 'notification_user'@'%';

FLUSH PRIVILEGES;
EOSQL

echo "MySQL initialization completed successfully."
