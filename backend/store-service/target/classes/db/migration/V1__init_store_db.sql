CREATE TABLE IF NOT EXISTS branches (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    address VARCHAR(255) NOT NULL,
    phone VARCHAR(30) NOT NULL,
    lat DOUBLE NOT NULL,
    lng DOUBLE NOT NULL,
    opening_hours_json TEXT NOT NULL,
    viet_qr_json TEXT NULL,
    shipping_json TEXT NOT NULL,
    pickup_json TEXT NOT NULL,
    accept_timeout_minutes INT NOT NULL DEFAULT 10,
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS dining_tables (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    branch_id BIGINT NOT NULL,
    name VARCHAR(50) NOT NULL,
    zone VARCHAR(60) NOT NULL,
    seats INT NOT NULL DEFAULT 4,
    status VARCHAR(24) NOT NULL DEFAULT 'EMPTY',
    x INT NOT NULL DEFAULT 0,
    y INT NOT NULL DEFAULT 0,
    qr_token VARCHAR(64) NOT NULL UNIQUE,
    merged_into_id BIGINT NULL,
    session_id VARCHAR(64) NULL,
    open_order_ids_json TEXT NOT NULL,
    amount_due BIGINT NOT NULL DEFAULT 0,
    opened_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    INDEX idx_table_branch (branch_id),
    INDEX idx_table_session (session_id),
    INDEX idx_table_merged (merged_into_id),
    CONSTRAINT fk_table_branch FOREIGN KEY (branch_id) REFERENCES branches(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Seed chi nhánh 1: Mộc Coffee - Quận 1
INSERT INTO branches (id, name, address, phone, lat, lng, opening_hours_json, viet_qr_json, shipping_json, pickup_json, accept_timeout_minutes) VALUES (
    1,
    'Mộc Coffee - Quận 1',
    '123 Lê Lợi, Phường Bến Thành, Quận 1, TP.HCM',
    '028 3822 1234',
    10.7731,
    106.7009,
    '[{"weekday":1,"open":"07:00","close":"22:30","closed":false},{"weekday":2,"open":"07:00","close":"22:30","closed":false},{"weekday":3,"open":"07:00","close":"22:30","closed":false},{"weekday":4,"open":"07:00","close":"22:30","closed":false},{"weekday":5,"open":"07:00","close":"22:30","closed":false},{"weekday":6,"open":"07:00","close":"22:30","closed":false},{"weekday":7,"open":"07:00","close":"22:30","closed":false}]',
    '{"bankBin":"970436","bankName":"Vietcombank","accountNo":"0071001234567","accountName":"MOC COFFEE"}',
    '{"enabled":true,"maxRadiusKm":6,"tiers":[{"uptoKm":2,"fee":15000},{"uptoKm":4,"fee":25000},{"uptoKm":6,"fee":35000}],"freeShipThreshold":200000,"etaBaseMinutes":15,"etaPerKmMinutes":5}',
    '{"slotMinutes":15,"maxOrdersPerSlot":5,"leadMinutes":15}',
    10
);

-- Seed 10 bàn chia 2 khu vực: Tầng 1 và Sân vườn
INSERT INTO dining_tables (id, branch_id, name, zone, seats, status, x, y, qr_token, merged_into_id, session_id, open_order_ids_json, amount_due, opened_at) VALUES
(1,  1, 'Bàn 1',  'Tầng 1',   2, 'EMPTY', 40,  40,  'moc-t1-01', NULL, NULL, '[]', 0, NULL),
(2,  1, 'Bàn 2',  'Tầng 1',   2, 'EMPTY', 180, 40,  'moc-t1-02', NULL, NULL, '[]', 0, NULL),
(3,  1, 'Bàn 3',  'Tầng 1',   4, 'EMPTY', 320, 40,  'moc-t1-03', NULL, NULL, '[]', 0, NULL),
(4,  1, 'Bàn 4',  'Tầng 1',   4, 'EMPTY', 40,  180, 'moc-t1-04', NULL, NULL, '[]', 0, NULL),
(5,  1, 'Bàn 5',  'Tầng 1',   6, 'EMPTY', 220, 180, 'moc-t1-05', NULL, NULL, '[]', 0, NULL),
(6,  1, 'Bàn 6',  'Sân vườn', 2, 'EMPTY', 40,  40,  'moc-sv-06', NULL, NULL, '[]', 0, NULL),
(7,  1, 'Bàn 7',  'Sân vườn', 4, 'EMPTY', 180, 40,  'moc-sv-07', NULL, NULL, '[]', 0, NULL),
(8,  1, 'Bàn 8',  'Sân vườn', 4, 'EMPTY', 320, 40,  'moc-sv-08', NULL, NULL, '[]', 0, NULL),
(9,  1, 'Bàn 9',  'Sân vườn', 6, 'EMPTY', 40,  180, 'moc-sv-09', NULL, NULL, '[]', 0, NULL),
(10, 1, 'Bàn 10', 'Sân vườn', 6, 'EMPTY', 220, 180, 'moc-sv-10', NULL, NULL, '[]', 0, NULL);
