CREATE TABLE IF NOT EXISTS cash_shift (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    branch_id BIGINT NOT NULL DEFAULT 1,
    cashier_id BIGINT NOT NULL,
    cashier_name VARCHAR(150) NULL,
    status VARCHAR(20) NOT NULL,
    opened_at DATETIME(3) NOT NULL,
    closed_at DATETIME(3) NULL,
    opening_float BIGINT NOT NULL DEFAULT 0,
    cash_in BIGINT NOT NULL DEFAULT 0,
    cash_refunded BIGINT NOT NULL DEFAULT 0,
    expected_cash BIGINT NOT NULL DEFAULT 0,
    counted_cash BIGINT NULL,
    variance BIGINT NULL,
    order_count INT NOT NULL DEFAULT 0,
    note VARCHAR(500) NULL,
    INDEX idx_cash_shift_cashier_status (cashier_id, status),
    INDEX idx_cash_shift_opened (opened_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS refund (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    order_code VARCHAR(40) NOT NULL,
    amount BIGINT NOT NULL,
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(20) NOT NULL,
    method VARCHAR(20) NOT NULL,
    requested_by_id BIGINT NOT NULL,
    requested_by_name VARCHAR(150) NULL,
    decided_by_id BIGINT NULL,
    decided_by_name VARCHAR(150) NULL,
    decision_note VARCHAR(500) NULL,
    created_at DATETIME(3) NOT NULL,
    decided_at DATETIME(3) NULL,
    INDEX idx_refund_order (order_id),
    INDEX idx_refund_requested_by (requested_by_id),
    INDEX idx_refund_status_created (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_payments_shift ON payments (shift_id);
