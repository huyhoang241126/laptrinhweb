-- 2 nhà cung cấp mẫu
INSERT INTO supplier (id, name, phone, email, note, created_at, updated_at) VALUES
(1, 'Công ty Cà phê Đắk Lắk Mộc', '0901234567', 'sales@daklakmoc.vn', 'Cung cấp hạt Robusta & Arabica rang mộc', NOW(3), NOW(3)),
(2, 'Nhà phân phối Nguyên liệu Pha chế Sài Gòn', '0907654321', 'order@phachesaigon.vn', 'Sữa, trà, siro, topping, bánh ngọt', NOW(3), NOW(3));

-- 15 nguyên liệu mẫu
INSERT INTO ingredient (id, name, unit, on_hand, min_level, avg_cost, status, version, created_at, updated_at) VALUES
(1,  'Cà phê hạt Robusta',    'g',     5000.000, 1000.000,   250.00, 'OK', 0, NOW(3), NOW(3)),
(2,  'Cà phê hạt Arabica',    'g',     3000.000,  800.000,   350.00, 'OK', 0, NOW(3), NOW(3)),
(3,  'Sữa đặc',               'ml',    4000.000,  800.000,    65.00, 'OK', 0, NOW(3), NOW(3)),
(4,  'Sữa tươi không đường',  'ml',    6000.000, 1500.000,    35.00, 'OK', 0, NOW(3), NOW(3)),
(5,  'Sữa yến mạch',          'ml',    2000.000,  500.000,    85.00, 'OK', 0, NOW(3), NOW(3)),
(6,  'Trân châu đen',         'g',     2000.000,  400.000,    50.00, 'OK', 0, NOW(3), NOW(3)),
(7,  'Đường cát trắng',       'g',     5000.000, 1000.000,    25.00, 'OK', 0, NOW(3), NOW(3)),
(8,  'Đá viên',               'g',    20000.000, 5000.000,     5.00, 'OK', 0, NOW(3), NOW(3)),
(9,  'Trà ô long',            'g',     1500.000,  300.000,   300.00, 'OK', 0, NOW(3), NOW(3)),
(10, 'Trà đen',               'g',     1500.000,  300.000,   200.00, 'OK', 0, NOW(3), NOW(3)),
(11, 'Bột matcha Uji',        'g',      800.000,  200.000,  1200.00, 'OK', 0, NOW(3), NOW(3)),
(12, 'Siro đào',              'ml',    2000.000,  400.000,   120.00, 'OK', 0, NOW(3), NOW(3)),
(13, 'Kem béo thực vật',      'ml',    2000.000,  400.000,    95.00, 'OK', 0, NOW(3), NOW(3)),
(14, 'Mật ong rừng',          'ml',    1000.000,  200.000,   180.00, 'OK', 0, NOW(3), NOW(3)),
(15, 'Bánh Tiramisu (phần)',  'piece',   20.000,    5.000, 18000.00, 'OK', 0, NOW(3), NOW(3));

-- Các lô hàng ban đầu với hạn dùng khác nhau (phục vụ FEFO)
INSERT INTO ingredient_batch (ingredient_id, receipt_id, quantity_remaining, unit_cost, expiry_date, created_at) VALUES
(1,  NULL, 2000.000,   240.00, DATE_ADD(CURRENT_DATE, INTERVAL 30 DAY), NOW(3)),
(1,  NULL, 3000.000,   256.67, DATE_ADD(CURRENT_DATE, INTERVAL 90 DAY), NOW(3)),
(2,  NULL, 3000.000,   350.00, DATE_ADD(CURRENT_DATE, INTERVAL 60 DAY), NOW(3)),
(3,  NULL, 1500.000,    62.00, DATE_ADD(CURRENT_DATE, INTERVAL 15 DAY), NOW(3)),
(3,  NULL, 2500.000,    66.80, DATE_ADD(CURRENT_DATE, INTERVAL 60 DAY), NOW(3)),
(4,  NULL, 2000.000,    34.00, DATE_ADD(CURRENT_DATE, INTERVAL 5 DAY),  NOW(3)),
(4,  NULL, 4000.000,    35.50, DATE_ADD(CURRENT_DATE, INTERVAL 14 DAY), NOW(3)),
(5,  NULL, 2000.000,    85.00, DATE_ADD(CURRENT_DATE, INTERVAL 45 DAY), NOW(3)),
(6,  NULL, 2000.000,    50.00, DATE_ADD(CURRENT_DATE, INTERVAL 20 DAY), NOW(3)),
(7,  NULL, 5000.000,    25.00, NULL,                                    NOW(3)),
(8,  NULL, 20000.000,    5.00, NULL,                                    NOW(3)),
(9,  NULL, 1500.000,   300.00, DATE_ADD(CURRENT_DATE, INTERVAL 120 DAY), NOW(3)),
(10, NULL, 1500.000,   200.00, DATE_ADD(CURRENT_DATE, INTERVAL 120 DAY), NOW(3)),
(11, NULL,  800.000,  1200.00, DATE_ADD(CURRENT_DATE, INTERVAL 90 DAY),  NOW(3)),
(12, NULL, 2000.000,   120.00, DATE_ADD(CURRENT_DATE, INTERVAL 180 DAY), NOW(3)),
(13, NULL, 2000.000,    95.00, DATE_ADD(CURRENT_DATE, INTERVAL 10 DAY),  NOW(3)),
(14, NULL, 1000.000,   180.00, DATE_ADD(CURRENT_DATE, INTERVAL 365 DAY), NOW(3)),
(15, NULL,   20.000, 18000.00, DATE_ADD(CURRENT_DATE, INTERVAL 2 DAY),   NOW(3));

-- Công thức cho các món mẫu (product_id khớp với product-service V2__seed_products.sql)
INSERT INTO recipe (id, product_id, updated_at) VALUES
(1,  1,  NOW(3)), -- Cà phê sữa
(2,  2,  NOW(3)), -- Cà phê đen đá
(3,  3,  NOW(3)), -- Bạc xỉu
(4,  4,  NOW(3)), -- Cà phê muối
(5,  6,  NOW(3)), -- Latte nóng
(6,  7,  NOW(3)), -- Trà đào cam sả
(7,  8,  NOW(3)), -- Trà sen vàng
(8,  9,  NOW(3)), -- Trà hoa cúc mật ong
(9,  10, NOW(3)), -- Matcha đá xay
(10, 12, NOW(3)); -- Bánh Tiramisu

-- Định lượng nguyên liệu chuẩn theo từng món
INSERT INTO recipe_line (recipe_id, ingredient_id, quantity) VALUES
-- Món #1: Cà phê sữa
(1, 1,  25.000),
(1, 3,  30.000),
(1, 7,  10.000),
(1, 8, 150.000),
-- Món #2: Cà phê đen đá
(2, 1,  25.000),
(2, 7,  10.000),
(2, 8, 150.000),
-- Món #3: Bạc xỉu
(3, 1,  15.000),
(3, 3,  35.000),
(3, 4,  80.000),
(3, 8, 150.000),
-- Món #4: Cà phê muối
(4, 1,  25.000),
(4, 3,  25.000),
(4, 13, 35.000),
(4, 8, 150.000),
-- Món #5 (product 6): Latte nóng
(5, 2,  18.000),
(5, 4, 180.000),
-- Món #6 (product 7): Trà đào cam sả
(6, 10, 10.000),
(6, 12, 30.000),
(6, 7,  15.000),
(6, 8, 150.000),
-- Món #7 (product 8): Trà sen vàng
(7, 9,  10.000),
(7, 13, 30.000),
(7, 7,  15.000),
(7, 8, 150.000),
-- Món #8 (product 9): Trà hoa cúc mật ong
(8, 14, 20.000),
(8, 8, 100.000),
-- Món #9 (product 10): Matcha đá xay
(9, 11,  8.000),
(9, 4, 120.000),
(9, 13, 20.000),
(9, 8, 180.000),
-- Món #10 (product 12): Bánh Tiramisu
(10, 15, 1.000);

-- Điều chỉnh định lượng theo tuỳ chọn cho món #1 Cà phê sữa
INSERT INTO option_adjustment (recipe_id, option_id, ingredient_id, delta_quantity) VALUES
(1, 2,  1,   10.000), -- Size L: +10g cà phê Robusta
(1, 2,  3,   15.000), -- Size L: +15ml sữa đặc
(1, 3,  7,  -10.000), -- 0% đường: -10g đường
(1, 4,  7,   -7.000), -- 30% đường: -7g đường
(1, 5,  7,   -3.000), -- 70% đường: -3g đường
(1, 7,  8, -150.000), -- Không đá: -150g đá
(1, 8,  8,  -75.000), -- Ít đá: -75g đá
(1, 11, 3,  -30.000), -- Đổi sang sữa tươi: -30ml sữa đặc
(1, 11, 4,   60.000), -- Đổi sang sữa tươi: +60ml sữa tươi
(1, 12, 3,  -30.000), -- Đổi sang sữa yến mạch: -30ml sữa đặc
(1, 12, 5,   60.000), -- Đổi sang sữa yến mạch: +60ml sữa yến mạch
(1, 13, 6,   40.000), -- Topping trân châu: +40g trân châu
(1, 15, 13,  30.000), -- Topping kem cheese: +30ml kem béo
(1, 16, 2,   18.000); -- Thêm shot espresso: +18g Arabica
