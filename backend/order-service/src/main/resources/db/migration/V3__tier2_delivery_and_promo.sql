ALTER TABLE orders
    ADD COLUMN delivery_recipient VARCHAR(150) NULL,
    ADD COLUMN delivery_phone VARCHAR(30) NULL,
    ADD COLUMN delivery_address VARCHAR(500) NULL,
    ADD COLUMN delivery_lat DOUBLE NULL,
    ADD COLUMN delivery_lng DOUBLE NULL,
    ADD COLUMN delivery_distance_km DOUBLE NULL,
    ADD COLUMN promo_reservation_id VARCHAR(64) NULL;
