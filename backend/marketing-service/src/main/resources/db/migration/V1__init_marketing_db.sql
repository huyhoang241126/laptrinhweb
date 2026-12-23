CREATE TABLE IF NOT EXISTS loyalty_account (
    user_id BIGINT PRIMARY KEY,
    customer_name VARCHAR(120) NULL,
    customer_phone VARCHAR(30) NULL,
    points INT NOT NULL DEFAULT 0,
    tier VARCHAR(16) NOT NULL DEFAULT 'MEMBER',
    spend_12m BIGINT NOT NULL DEFAULT 0,
    order_count INT NOT NULL DEFAULT 0,
    total_spend BIGINT NOT NULL DEFAULT 0,
    last_order_at DATETIME(3) NULL,
    updated_at DATETIME(3) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS points_ledger (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    delta INT NOT NULL,
    reason VARCHAR(24) NOT NULL,
    ref_id VARCHAR(80) NOT NULL,
    order_id BIGINT NULL,
    balance_after INT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    UNIQUE KEY uk_points_ledger_reason_ref (reason, ref_id),
    KEY idx_points_ledger_user_created (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS loyalty_order (
    order_id BIGINT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    order_code VARCHAR(40) NOT NULL,
    net_amount BIGINT NOT NULL,
    total_amount BIGINT NOT NULL,
    points_earned INT NOT NULL DEFAULT 0,
    points_used INT NOT NULL DEFAULT 0,
    voucher_code VARCHAR(40) NULL,
    status VARCHAR(24) NOT NULL,
    completed_at DATETIME(3) NOT NULL,
    KEY idx_loyalty_order_user_completed (user_id, completed_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS voucher (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(40) NOT NULL,
    name VARCHAR(160) NOT NULL,
    type VARCHAR(16) NOT NULL,
    voucher_value BIGINT NOT NULL,
    max_discount BIGINT NULL,
    min_order BIGINT NOT NULL DEFAULT 0,
    start_at DATETIME(3) NOT NULL,
    end_at DATETIME(3) NOT NULL,
    time_window_from VARCHAR(5) NULL,
    time_window_to VARCHAR(5) NULL,
    weekdays_json VARCHAR(64) NULL,
    channels_json VARCHAR(128) NULL,
    min_tier VARCHAR(16) NULL,
    usage_limit INT NULL,
    per_user_limit INT NULL,
    used_count INT NOT NULL DEFAULT 0,
    owner_user_id BIGINT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    UNIQUE KEY uk_voucher_code (code),
    KEY idx_voucher_owner (owner_user_id),
    KEY idx_voucher_active_dates (active, start_at, end_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS voucher_redemption (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    voucher_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    order_id BIGINT NULL,
    reservation_id VARCHAR(64) NULL,
    discount_amount BIGINT NOT NULL,
    status VARCHAR(24) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    KEY idx_vr_voucher_user (voucher_id, user_id, status),
    KEY idx_vr_order (order_id),
    KEY idx_vr_reservation (reservation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS promotion_reservation (
    id VARCHAR(64) PRIMARY KEY,
    user_id BIGINT NULL,
    order_id BIGINT NULL,
    voucher_id BIGINT NULL,
    voucher_code VARCHAR(40) NULL,
    voucher_discount BIGINT NOT NULL DEFAULT 0,
    points_used INT NOT NULL DEFAULT 0,
    points_discount BIGINT NOT NULL DEFAULT 0,
    status VARCHAR(24) NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    KEY idx_promo_res_status_exp (status, expires_at),
    KEY idx_promo_res_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS reward (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    points_cost INT NOT NULL,
    voucher_type VARCHAR(16) NOT NULL,
    voucher_value BIGINT NOT NULL,
    max_discount BIGINT NULL,
    min_order BIGINT NOT NULL DEFAULT 0,
    valid_days INT NOT NULL DEFAULT 30,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS review (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    order_code VARCHAR(40) NOT NULL,
    product_id BIGINT NULL,
    user_id BIGINT NOT NULL,
    user_name VARCHAR(120) NOT NULL,
    rating INT NOT NULL,
    comment VARCHAR(500) NOT NULL,
    owner_reply VARCHAR(1000) NULL,
    replied_at DATETIME(3) NULL,
    hidden BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    UNIQUE KEY uk_review_order (order_id),
    KEY idx_review_product (product_id, hidden, created_at),
    KEY idx_review_user (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS review_photo (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    review_id BIGINT NOT NULL,
    filename VARCHAR(120) NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL,
    KEY idx_review_photo_review (review_id),
    CONSTRAINT fk_review_photo_review FOREIGN KEY (review_id) REFERENCES review(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS review_case (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    review_id BIGINT NOT NULL,
    order_code VARCHAR(40) NOT NULL,
    customer_name VARCHAR(120) NOT NULL,
    rating INT NOT NULL,
    comment VARCHAR(500) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'OPEN',
    assignee_name VARCHAR(120) NULL,
    resolution_note VARCHAR(1000) NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    UNIQUE KEY uk_review_case_review (review_id),
    CONSTRAINT fk_review_case_review FOREIGN KEY (review_id) REFERENCES review(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS marketing_settings (
    id BIGINT PRIMARY KEY,
    points_per_amount BIGINT NOT NULL,
    point_value BIGINT NOT NULL,
    silver_threshold BIGINT NOT NULL,
    gold_threshold BIGINT NOT NULL,
    diamond_threshold BIGINT NOT NULL,
    member_multiplier DOUBLE NOT NULL,
    silver_multiplier DOUBLE NOT NULL,
    gold_multiplier DOUBLE NOT NULL,
    diamond_multiplier DOUBLE NOT NULL,
    inactive_days INT NOT NULL,
    updated_at DATETIME(3) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS outbox_event (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    event_id VARCHAR(36) NOT NULL,
    topic VARCHAR(64) NOT NULL,
    partition_key VARCHAR(64) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    payload_json JSON NOT NULL,
    created_at DATETIME(3) NOT NULL,
    sent_at DATETIME(3) NULL,
    UNIQUE KEY uk_outbox_event_id (event_id),
    KEY idx_outbox_pending (sent_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS processed_event (
    event_id VARCHAR(36) NOT NULL,
    consumer VARCHAR(64) NOT NULL,
    processed_at DATETIME(3) NOT NULL,
    PRIMARY KEY (event_id, consumer)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
