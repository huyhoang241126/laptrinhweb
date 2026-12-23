INSERT INTO marketing_settings (
    id, points_per_amount, point_value,
    silver_threshold, gold_threshold, diamond_threshold,
    member_multiplier, silver_multiplier, gold_multiplier, diamond_multiplier,
    inactive_days, updated_at
) VALUES (
    1, 10000, 100,
    2000000, 5000000, 10000000,
    1.0, 1.1, 1.2, 1.5,
    30, NOW(3)
);

INSERT INTO reward (
    name, points_cost, voucher_type, voucher_value, max_discount, min_order, valid_days, active, created_at, updated_at
) VALUES
    ('Giảm 15.000đ cho đơn từ 40.000đ', 150, 'FIXED', 15000, NULL, 40000, 30, TRUE, NOW(3), NOW(3)),
    ('Giảm 20% tối đa 30.000đ', 250, 'PERCENT', 20, 30000, 60000, 30, TRUE, NOW(3), NOW(3)),
    ('Giảm 50.000đ cho đơn từ 120.000đ', 500, 'FIXED', 50000, NULL, 120000, 60, TRUE, NOW(3), NOW(3));

INSERT INTO voucher (
    code, name, type, voucher_value, max_discount, min_order,
    start_at, end_at, time_window_from, time_window_to,
    weekdays_json, channels_json, min_tier,
    usage_limit, per_user_limit, used_count, owner_user_id, active, created_at, updated_at
) VALUES
    ('MOC10', 'Giảm 10% tối đa 20.000đ', 'PERCENT', 10, 20000, 50000,
     '2025-01-01 00:00:00.000', '2028-12-31 23:59:59.000', NULL, NULL,
     NULL, NULL, NULL,
     NULL, NULL, 0, NULL, TRUE, NOW(3), NOW(3)),
    ('WELCOME20K', 'Chào bạn mới giảm 20.000đ', 'FIXED', 20000, NULL, 60000,
     '2025-01-01 00:00:00.000', '2028-12-31 23:59:59.000', NULL, NULL,
     NULL, NULL, NULL,
     500, 1, 0, NULL, TRUE, NOW(3), NOW(3));
