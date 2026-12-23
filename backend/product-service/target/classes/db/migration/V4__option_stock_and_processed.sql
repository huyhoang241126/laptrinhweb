-- Tầng 2 (B6.1): Thêm cờ stock_unavailable trên options và bảng processed_event chống xử lý trùng Kafka.
ALTER TABLE options
    ADD COLUMN stock_unavailable BOOLEAN NOT NULL DEFAULT FALSE AFTER available;

CREATE TABLE IF NOT EXISTS processed_event (
    event_id VARCHAR(36) NOT NULL,
    consumer VARCHAR(64) NOT NULL,
    processed_at DATETIME(3) NOT NULL,
    PRIMARY KEY (event_id, consumer),
    INDEX idx_processed_event_at (processed_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
