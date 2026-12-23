CREATE TABLE IF NOT EXISTS campaign (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    segment VARCHAR(24) NOT NULL,
    voucher_id BIGINT NULL,
    message VARCHAR(1000) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
    sent_count INT NOT NULL DEFAULT 0,
    sent_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    KEY idx_campaign_status (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS campaign_delivery (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    campaign_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    voucher_id BIGINT NULL,
    voucher_code VARCHAR(40) NULL,
    delivered_at DATETIME(3) NOT NULL,
    UNIQUE KEY uk_campaign_delivery_camp_user (campaign_id, user_id),
    KEY idx_campaign_delivery_user (user_id, delivered_at),
    CONSTRAINT fk_campaign_delivery_campaign FOREIGN KEY (campaign_id) REFERENCES campaign(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
