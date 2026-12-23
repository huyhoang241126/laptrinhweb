-- Chuẩn hoá dữ liệu seed chi nhánh 1 & đủ 12 bàn chia 2 khu vực (H5.2, B5.4)
UPDATE branches
SET opening_hours_json = '[{"weekday":1,"open":"07:00","close":"22:00","closed":false},{"weekday":2,"open":"07:00","close":"22:00","closed":false},{"weekday":3,"open":"07:00","close":"22:00","closed":false},{"weekday":4,"open":"07:00","close":"22:00","closed":false},{"weekday":5,"open":"07:00","close":"22:00","closed":false},{"weekday":6,"open":"07:00","close":"22:00","closed":false},{"weekday":7,"open":"07:00","close":"22:00","closed":false}]',
    shipping_json = '{"enabled":true,"maxRadiusKm":6,"tiers":[{"uptoKm":2,"fee":15000},{"uptoKm":4,"fee":25000},{"uptoKm":6,"fee":35000}],"freeShipThreshold":200000,"etaBaseMinutes":15,"etaPerKmMinutes":5}',
    pickup_json = '{"slotMinutes":15,"maxOrdersPerSlot":6,"leadMinutes":15}',
    accept_timeout_minutes = 10
WHERE id = 1;

INSERT IGNORE INTO dining_tables (id, branch_id, name, zone, seats, status, x, y, qr_token, merged_into_id, session_id, open_order_ids_json, amount_due, opened_at) VALUES
(11, 1, 'Bàn 11', 'Tầng 1',   4, 'EMPTY', 360, 180, 'moc-t1-11', NULL, NULL, '[]', 0, NULL),
(12, 1, 'Bàn 12', 'Sân vườn', 4, 'EMPTY', 360, 180, 'moc-sv-12', NULL, NULL, '[]', 0, NULL);
