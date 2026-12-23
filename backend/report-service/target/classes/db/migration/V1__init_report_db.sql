CREATE TABLE fact_order (
    order_id BIGINT PRIMARY KEY,
    order_code VARCHAR(32),
    branch_id BIGINT,
    channel VARCHAR(24),
    payment_method VARCHAR(24),
    status VARCHAR(24),
    payment_status VARCHAR(24),
    customer_id BIGINT NULL,
    subtotal BIGINT NOT NULL DEFAULT 0,
    voucher_discount BIGINT NOT NULL DEFAULT 0,
    points_discount BIGINT NOT NULL DEFAULT 0,
    delivery_fee BIGINT NOT NULL DEFAULT 0,
    total BIGINT NOT NULL DEFAULT 0,
    refunded_total BIGINT NOT NULL DEFAULT 0,
    completed_at DATETIME(3) NULL,
    order_date DATE NULL,
    order_hour INT NULL,
    last_event_at DATETIME(3) NOT NULL,
    INDEX idx_fact_order_date_branch (order_date, branch_id),
    INDEX idx_fact_order_customer (customer_id, order_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE fact_order_item (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    product_name VARCHAR(255),
    quantity INT NOT NULL DEFAULT 0,
    line_total BIGINT NOT NULL DEFAULT 0,
    INDEX idx_fact_order_item_order (order_id),
    INDEX idx_fact_order_item_product (product_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE fact_payment (
    payment_id BIGINT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    method VARCHAR(24),
    amount BIGINT NOT NULL DEFAULT 0,
    paid_at DATETIME(3),
    INDEX idx_fact_payment_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE fact_cogs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    cost BIGINT NOT NULL DEFAULT 0,
    consumed_at DATETIME(3),
    INDEX idx_fact_cogs_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE audit_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    at DATETIME(3) NOT NULL,
    actor_id BIGINT,
    actor_name VARCHAR(120),
    actor_role VARCHAR(32),
    action VARCHAR(48),
    entity_type VARCHAR(64),
    entity_id VARCHAR(64),
    before_json JSON NULL,
    after_json JSON NULL,
    reason VARCHAR(500) NULL,
    trace_id VARCHAR(64),
    INDEX idx_audit_log_at (at),
    INDEX idx_audit_log_action (action),
    INDEX idx_audit_log_actor (actor_id),
    INDEX idx_audit_log_entity (entity_type, entity_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE processed_event (
    event_id VARCHAR(36) NOT NULL,
    consumer VARCHAR(64) NOT NULL,
    processed_at DATETIME(3) NOT NULL,
    PRIMARY KEY (event_id, consumer)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
