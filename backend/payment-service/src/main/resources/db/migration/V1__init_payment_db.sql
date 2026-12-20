CREATE TABLE IF NOT EXISTS payments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    bill_id BIGINT NULL,
    method VARCHAR(20) NOT NULL,
    amount BIGINT NOT NULL,
    tendered BIGINT NULL,
    change_amount BIGINT NULL,
    status VARCHAR(20) NOT NULL,
    reference VARCHAR(120) NULL,
    paid_at DATETIME(3) NULL,
    cashier_id BIGINT NULL,
    cashier_name VARCHAR(150) NULL,
    shift_id BIGINT NULL,
    invoice_number VARCHAR(32) NULL UNIQUE,
    created_at DATETIME(3) NOT NULL,
    INDEX idx_payments_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS invoice_seq (
    seq_date DATE PRIMARY KEY,
    last_seq INT NOT NULL DEFAULT 0
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
