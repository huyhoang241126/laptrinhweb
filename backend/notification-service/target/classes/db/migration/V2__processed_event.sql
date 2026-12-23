-- Bảng processed_event chống xử lý trùng sự kiện Kafka (B9).
-- Bảng notifications đã có sẵn INDEX idx_notifications_user_read (user_id, is_read, created_at) từ V1__init_notification_db.sql.
CREATE TABLE IF NOT EXISTS processed_event (
    event_id VARCHAR(36) NOT NULL,
    consumer VARCHAR(64) NOT NULL,
    processed_at DATETIME(3) NOT NULL,
    PRIMARY KEY (event_id, consumer),
    INDEX idx_processed_event_at (processed_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
