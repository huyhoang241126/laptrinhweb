CREATE TABLE ingredient (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(160) NOT NULL UNIQUE,
    unit VARCHAR(16) NOT NULL,
    on_hand DECIMAL(14,3) NOT NULL DEFAULT 0.000,
    min_level DECIMAL(14,3) NOT NULL DEFAULT 0.000,
    avg_cost DECIMAL(14,2) NOT NULL DEFAULT 0.00,
    status VARCHAR(16) NOT NULL DEFAULT 'OK',
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    INDEX idx_ingredient_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE supplier (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    phone VARCHAR(32) NULL,
    email VARCHAR(160) NULL,
    note VARCHAR(500) NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE purchase_receipt (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    supplier_id BIGINT NOT NULL,
    received_at DATETIME(3) NOT NULL,
    total BIGINT NOT NULL DEFAULT 0,
    note VARCHAR(500) NULL,
    created_by BIGINT NULL,
    created_at DATETIME(3) NOT NULL,
    INDEX idx_receipt_supplier (supplier_id),
    INDEX idx_receipt_received_at (received_at),
    CONSTRAINT fk_receipt_supplier FOREIGN KEY (supplier_id) REFERENCES supplier(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE purchase_receipt_line (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    receipt_id BIGINT NOT NULL,
    ingredient_id BIGINT NOT NULL,
    quantity DECIMAL(14,3) NOT NULL,
    unit_cost DECIMAL(14,2) NOT NULL,
    expiry_date DATE NULL,
    INDEX idx_receipt_line_receipt (receipt_id),
    CONSTRAINT fk_receipt_line_receipt FOREIGN KEY (receipt_id) REFERENCES purchase_receipt(id) ON DELETE CASCADE,
    CONSTRAINT fk_receipt_line_ingredient FOREIGN KEY (ingredient_id) REFERENCES ingredient(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ingredient_batch (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    ingredient_id BIGINT NOT NULL,
    receipt_id BIGINT NULL,
    quantity_remaining DECIMAL(14,3) NOT NULL,
    unit_cost DECIMAL(14,2) NOT NULL,
    expiry_date DATE NULL,
    created_at DATETIME(3) NOT NULL,
    INDEX idx_batch_fefo (ingredient_id, expiry_date, id),
    INDEX idx_batch_expiry (expiry_date),
    CONSTRAINT fk_batch_ingredient FOREIGN KEY (ingredient_id) REFERENCES ingredient(id),
    CONSTRAINT fk_batch_receipt FOREIGN KEY (receipt_id) REFERENCES purchase_receipt(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE recipe (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_id BIGINT NOT NULL UNIQUE,
    updated_at DATETIME(3) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE recipe_line (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    recipe_id BIGINT NOT NULL,
    ingredient_id BIGINT NOT NULL,
    quantity DECIMAL(14,3) NOT NULL,
    UNIQUE KEY uk_recipe_line (recipe_id, ingredient_id),
    INDEX idx_recipe_line_ingredient (ingredient_id),
    CONSTRAINT fk_recipe_line_recipe FOREIGN KEY (recipe_id) REFERENCES recipe(id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_line_ingredient FOREIGN KEY (ingredient_id) REFERENCES ingredient(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE option_adjustment (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    recipe_id BIGINT NOT NULL,
    option_id BIGINT NOT NULL,
    ingredient_id BIGINT NOT NULL,
    delta_quantity DECIMAL(14,3) NOT NULL,
    UNIQUE KEY uk_option_adjustment (recipe_id, option_id, ingredient_id),
    INDEX idx_option_adj_ingredient (ingredient_id),
    CONSTRAINT fk_option_adj_recipe FOREIGN KEY (recipe_id) REFERENCES recipe(id) ON DELETE CASCADE,
    CONSTRAINT fk_option_adj_ingredient FOREIGN KEY (ingredient_id) REFERENCES ingredient(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE stock_movement (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    ingredient_id BIGINT NOT NULL,
    type VARCHAR(16) NOT NULL,
    quantity DECIMAL(14,3) NOT NULL,
    cost BIGINT NOT NULL DEFAULT 0,
    order_id BIGINT NULL,
    note VARCHAR(500) NULL,
    created_at DATETIME(3) NOT NULL,
    INDEX idx_movement_ing_time (ingredient_id, created_at),
    INDEX idx_movement_type_time (type, created_at),
    INDEX idx_movement_order (order_id),
    CONSTRAINT fk_movement_ingredient FOREIGN KEY (ingredient_id) REFERENCES ingredient(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE stocktake (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    counted_at DATETIME(3) NOT NULL,
    status VARCHAR(16) NOT NULL,
    note VARCHAR(500) NULL,
    created_by BIGINT NULL,
    confirmed_by BIGINT NULL,
    confirmed_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL,
    INDEX idx_stocktake_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE stocktake_line (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    stocktake_id BIGINT NOT NULL,
    ingredient_id BIGINT NOT NULL,
    system_qty DECIMAL(14,3) NOT NULL,
    counted_qty DECIMAL(14,3) NOT NULL,
    variance DECIMAL(14,3) NOT NULL,
    variance_value BIGINT NOT NULL DEFAULT 0,
    INDEX idx_stocktake_line_st (stocktake_id),
    CONSTRAINT fk_stocktake_line_st FOREIGN KEY (stocktake_id) REFERENCES stocktake(id) ON DELETE CASCADE,
    CONSTRAINT fk_stocktake_line_ingredient FOREIGN KEY (ingredient_id) REFERENCES ingredient(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE stock_alert (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    type VARCHAR(24) NOT NULL,
    ingredient_id BIGINT NOT NULL,
    message VARCHAR(500) NOT NULL,
    acknowledged BOOLEAN NOT NULL DEFAULT FALSE,
    acknowledged_at DATETIME(3) NULL,
    acknowledged_by BIGINT NULL,
    created_at DATETIME(3) NOT NULL,
    INDEX idx_alert_ack_ing (acknowledged, ingredient_id, type),
    CONSTRAINT fk_alert_ingredient FOREIGN KEY (ingredient_id) REFERENCES ingredient(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE consumed_order (
    order_id BIGINT PRIMARY KEY,
    total_cost BIGINT NOT NULL DEFAULT 0,
    consumed_at DATETIME(3) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE outbox_event (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    event_id VARCHAR(36) NOT NULL UNIQUE,
    topic VARCHAR(64) NOT NULL,
    partition_key VARCHAR(64) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    payload_json JSON NOT NULL,
    created_at DATETIME(3) NOT NULL,
    sent_at DATETIME(3) NULL,
    INDEX idx_outbox_pending (sent_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE processed_event (
    event_id VARCHAR(36) NOT NULL,
    consumer VARCHAR(64) NOT NULL,
    processed_at DATETIME(3) NOT NULL,
    PRIMARY KEY (event_id, consumer)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
