-- Schema & user isolation template (B7, B12.2)
-- Placeholders @@...@@ are replaced at container init by deploy/mysql/init.sh

CREATE DATABASE IF NOT EXISTS user_db CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS store_db CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS product_db CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS order_db CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS payment_db CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS notification_db CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS recommendation_db CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS report_db CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS inventory_db CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS marketing_db CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS hr_db CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE USER IF NOT EXISTS 'user_user'@'%' IDENTIFIED BY '@@USER_DB_PASSWORD@@';
GRANT ALL PRIVILEGES ON user_db.* TO 'user_user'@'%';

CREATE USER IF NOT EXISTS 'store_user'@'%' IDENTIFIED BY '@@STORE_DB_PASSWORD@@';
GRANT ALL PRIVILEGES ON store_db.* TO 'store_user'@'%';

CREATE USER IF NOT EXISTS 'product_user'@'%' IDENTIFIED BY '@@PRODUCT_DB_PASSWORD@@';
GRANT ALL PRIVILEGES ON product_db.* TO 'product_user'@'%';

CREATE USER IF NOT EXISTS 'order_user'@'%' IDENTIFIED BY '@@ORDER_DB_PASSWORD@@';
GRANT ALL PRIVILEGES ON order_db.* TO 'order_user'@'%';

CREATE USER IF NOT EXISTS 'payment_user'@'%' IDENTIFIED BY '@@PAYMENT_DB_PASSWORD@@';
GRANT ALL PRIVILEGES ON payment_db.* TO 'payment_user'@'%';

CREATE USER IF NOT EXISTS 'notification_user'@'%' IDENTIFIED BY '@@NOTIFICATION_DB_PASSWORD@@';
GRANT ALL PRIVILEGES ON notification_db.* TO 'notification_user'@'%';

CREATE USER IF NOT EXISTS 'recommendation_user'@'%' IDENTIFIED BY '@@RECOMMENDATION_DB_PASSWORD@@';
GRANT ALL PRIVILEGES ON recommendation_db.* TO 'recommendation_user'@'%';

-- report-service dual accounts (B7): migrator (DDL + GRANT OPTION) & app (DML restricted by Flyway callback)
CREATE USER IF NOT EXISTS 'report_migrator'@'%' IDENTIFIED BY '@@REPORT_MIGRATOR_PASSWORD@@';
GRANT ALL PRIVILEGES ON report_db.* TO 'report_migrator'@'%' WITH GRANT OPTION;

CREATE USER IF NOT EXISTS 'report_app'@'%' IDENTIFIED BY '@@REPORT_APP_PASSWORD@@';
GRANT SELECT ON report_db.* TO 'report_app'@'%';

CREATE USER IF NOT EXISTS 'inventory_user'@'%' IDENTIFIED BY '@@INVENTORY_DB_PASSWORD@@';
GRANT ALL PRIVILEGES ON inventory_db.* TO 'inventory_user'@'%';

CREATE USER IF NOT EXISTS 'marketing_user'@'%' IDENTIFIED BY '@@MARKETING_DB_PASSWORD@@';
GRANT ALL PRIVILEGES ON marketing_db.* TO 'marketing_user'@'%';

CREATE USER IF NOT EXISTS 'hr_user'@'%' IDENTIFIED BY '@@HR_DB_PASSWORD@@';
GRANT ALL PRIVILEGES ON hr_db.* TO 'hr_user'@'%';

FLUSH PRIVILEGES;

