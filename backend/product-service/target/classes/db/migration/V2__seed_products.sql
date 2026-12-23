-- Danh mục
INSERT INTO categories (id, name, slug, sort_order, active) VALUES
(1, 'Cà phê', 'ca-phe', 1, TRUE),
(2, 'Trà', 'tra', 2, TRUE),
(3, 'Đá xay', 'da-xay', 3, TRUE),
(4, 'Bánh ngọt', 'banh-ngot', 4, TRUE);

-- 5 nhóm tuỳ chọn chuẩn
INSERT INTO option_groups (id, code, name, selection_type, required, min_select, max_select, sort_order) VALUES
(1, 'SIZE', 'Kích cỡ', 'SINGLE', TRUE, 1, 1, 1),
(2, 'SUGAR', 'Mức đường', 'SINGLE', TRUE, 1, 1, 2),
(3, 'ICE', 'Mức đá', 'SINGLE', TRUE, 1, 1, 3),
(4, 'MILK', 'Loại sữa', 'SINGLE', FALSE, 0, 1, 4),
(5, 'TOPPING', 'Topping thêm', 'MULTI', FALSE, 0, 3, 5);

-- Tuỳ chọn cho từng nhóm
INSERT INTO options (id, group_id, name, extra_price, available, is_default, sort_order) VALUES
(1, 1, 'M', 0, TRUE, TRUE, 1),
(2, 1, 'L', 6000, TRUE, FALSE, 2),

(3, 2, '0% đường', 0, TRUE, FALSE, 1),
(4, 2, '30% đường', 0, TRUE, FALSE, 2),
(5, 2, '70% đường', 0, TRUE, FALSE, 3),
(6, 2, '100% đường', 0, TRUE, TRUE, 4),

(7, 3, 'Không đá', 0, TRUE, FALSE, 1),
(8, 3, 'Ít đá', 0, TRUE, FALSE, 2),
(9, 3, 'Bình thường', 0, TRUE, TRUE, 3),

(10, 4, 'Sữa đặc', 0, TRUE, TRUE, 1),
(11, 4, 'Sữa tươi', 0, TRUE, FALSE, 2),
(12, 4, 'Sữa yến mạch', 10000, TRUE, FALSE, 3),

(13, 5, 'Trân châu', 8000, TRUE, FALSE, 1),
(14, 5, 'Thạch cà phê', 8000, TRUE, FALSE, 2),
(15, 5, 'Kem cheese', 12000, TRUE, FALSE, 3),
(16, 5, 'Shot espresso', 10000, TRUE, FALSE, 4);

-- 12 món thực đơn cà phê Việt phong phú (món #1 đúng ví dụ H5.2: Cà phê sữa 29.000)
INSERT INTO products (id, name, name_search, slug, short_description, description, image_url, category_id, base_price, dietary_tags, flavor_tags, caffeine_mg, prep_seconds, manual_available, out_of_stock, rating_avg, rating_count, popularity_score, active) VALUES
(1, 'Cà phê sữa', 'ca phe sua', 'ca-phe-sua', 'Phin Robusta đậm đà hoà quyện sữa đặc béo ngậy', 'Cà phê phin truyền thống từ hạt Robusta Đắk Lắk rang mộc, kết hợp sữa đặc thơm béo chuẩn vị Sài Gòn.', NULL, 1, 29000, '', 'STRONG,SWEET,MILKY', 95, 120, TRUE, FALSE, 4.9, 218, 980, TRUE),
(2, 'Cà phê đen đá', 'ca phe den da', 'ca-phe-den-da', 'Đậm vị nguyên bản, thơm nồng hậu vị sô-cô-la', 'Chiết xuất phin chậm từ 100% Robusta rang vừa, giữ trọn vị đắng thanh và hương thơm nguyên bản.', NULL, 1, 25000, 'VEGAN,DAIRY_FREE,LOW_SUGAR', 'STRONG', 110, 90, TRUE, FALSE, 4.8, 165, 860, TRUE),
(3, 'Bạc xỉu', 'bac xiu', 'bac-xiu', 'Nhiều sữa béo mịn, điểm nhẹ hương cà phê thơm', 'Sự kết hợp cân bằng giữa sữa tươi, sữa đặc và một chút cà phê phin cho người thích vị nhẹ nhàng.', NULL, 1, 35000, '', 'SWEET,MILKY,CREAMY', 60, 120, TRUE, FALSE, 4.8, 192, 910, TRUE),
(4, 'Cà phê muối', 'ca phe muoi', 'ca-phe-muoi', 'Lớp kem muối mịn màng tôn lên vị đậm của cà phê', 'Đặc sản Huế với lớp kem béo mặn dịu hoà cùng cà phê phin đậm đà, tạo hậu vị khó quên.', NULL, 1, 39000, '', 'STRONG,SWEET,CREAMY', 85, 150, TRUE, FALSE, 4.9, 174, 890, TRUE),
(5, 'Cold Brew cam sả', 'cold brew cam sa', 'cold-brew-cam-sa', 'Ủ lạnh 18 giờ thanh mát cùng cam vàng và sả tươi', 'Cà phê Arabica Cầu Đất ủ lạnh 18 giờ ít chua, kết hợp nước cam tươi và hương sả dịu nhẹ.', NULL, 1, 49000, 'VEGAN,DAIRY_FREE,LOW_SUGAR', 'STRONG,FRUITY,REFRESHING', 120, 120, TRUE, FALSE, 4.7, 98, 720, TRUE),
(6, 'Latte nóng', 'latte nong', 'latte-nong', 'Espresso mịn mượt kết hợp sữa nóng tạo hình', 'Một shot espresso đậm thơm hoà cùng lớp sữa đánh mịn, phù hợp cho buổi sáng nhẹ nhàng.', NULL, 1, 45000, '', 'MILKY,CREAMY', 75, 150, TRUE, FALSE, 4.6, 84, 640, TRUE),
(7, 'Trà đào cam sả', 'tra dao cam sa', 'tra-dao-cam-sa', 'Trà đen ủ tươi cùng đào miếng giòn và cam sả', 'Thức uống giải nhiệt bán chạy với trà đen thanh chát, miếng đào vàng giòn và hương cam sả tươi mát.', NULL, 2, 45000, 'VEGAN,DAIRY_FREE', 'FRUITY,REFRESHING,SWEET', 30, 120, TRUE, FALSE, 4.8, 205, 940, TRUE),
(8, 'Trà sen vàng', 'tra-sen-vang', 'tra-sen-vang', 'Trà ô long hương sen cùng củ năng giòn và kem mịn', 'Trà ô long thanh tao kết hợp hạt sen bùi, củ năng giòn sần sật và lớp kem sữa mềm mượt.', NULL, 2, 49000, '', 'SWEET,CREAMY,REFRESHING', 25, 150, TRUE, FALSE, 4.7, 142, 810, TRUE),
(9, 'Trà hoa cúc mật ong', 'tra hoa cuc mat ong', 'tra-hoa-cuc-mat-ong', 'Thảo mộc không caffeine, dịu nhẹ thư giãn', 'Hoa cúc khô nguyên bông ủ nóng cùng mật ong rừng nguyên chất, thích hợp mọi thời điểm trong ngày.', NULL, 2, 42000, 'CAFFEINE_FREE,DAIRY_FREE,LOW_SUGAR', 'REFRESHING', 0, 120, TRUE, FALSE, 4.6, 76, 590, TRUE),
(10, 'Matcha đá xay', 'matcha da xay', 'matcha-da-xay', 'Trà xanh Uji Nhật Bản xay mịn cùng sữa tươi', 'Bột matcha Uji thơm đậm xay nhuyễn với đá và sữa tươi, phủ lớp kem tươi béo nhẹ.', NULL, 3, 55000, '', 'SWEET,MILKY,CREAMY', 55, 180, TRUE, FALSE, 4.8, 130, 770, TRUE),
(11, 'Đá xay việt quất', 'da xay viet quat', 'da-xay-viet-quat', 'Việt quất chua ngọt sảng khoái, không caffeine', 'Mứt việt quất tự nhiên xay mịn cùng sữa chua mát lạnh, giải nhiệt tức thì.', NULL, 3, 55000, 'CAFFEINE_FREE', 'FRUITY,SWEET,REFRESHING', 0, 180, TRUE, FALSE, 4.5, 68, 560, TRUE),
(12, 'Bánh Tiramisu', 'banh tiramisu', 'banh-tiramisu', 'Bánh Ý mềm mịn thấm vị espresso và mascarpone', 'Lớp bánh ladyfinger thấm cà phê espresso hoà quyện kem phô mai mascarpone và bột cacao đắng nhẹ.', NULL, 4, 45000, '', 'SWEET,CREAMY', 20, 60, TRUE, FALSE, 4.9, 112, 740, TRUE);

-- Sửa name_search bị typo cho món #8
UPDATE products SET name_search = 'tra sen vang' WHERE id = 8;

-- Gắn nhóm tuỳ chọn cho món
-- Cà phê sữa: SIZE, SUGAR, ICE, MILK, TOPPING
INSERT INTO product_option_groups (product_id, group_id, sort_order) VALUES
(1, 1, 1), (1, 2, 2), (1, 3, 3), (1, 4, 4), (1, 5, 5),
-- Cà phê đen đá: SIZE, SUGAR, ICE, TOPPING
(2, 1, 1), (2, 2, 2), (2, 3, 3), (2, 5, 4),
-- Bạc xỉu: SIZE, SUGAR, ICE, MILK, TOPPING
(3, 1, 1), (3, 2, 2), (3, 3, 3), (3, 4, 4), (3, 5, 5),
-- Cà phê muối: SIZE, SUGAR, ICE, TOPPING
(4, 1, 1), (4, 2, 2), (4, 3, 3), (4, 5, 4),
-- Cold Brew cam sả: SIZE, SUGAR, ICE
(5, 1, 1), (5, 2, 2), (5, 3, 3),
-- Latte nóng: SIZE, SUGAR, MILK
(6, 1, 1), (6, 2, 2), (6, 4, 3),
-- Trà đào cam sả: SIZE, SUGAR, ICE, TOPPING
(7, 1, 1), (7, 2, 2), (7, 3, 3), (7, 5, 4),
-- Trà sen vàng: SIZE, SUGAR, ICE, TOPPING
(8, 1, 1), (8, 2, 2), (8, 3, 3), (8, 5, 4),
-- Trà hoa cúc mật ong: SIZE, SUGAR, ICE
(9, 1, 1), (9, 2, 2), (9, 3, 3),
-- Matcha đá xay: SIZE, SUGAR, MILK, TOPPING
(10, 1, 1), (10, 2, 2), (10, 4, 3), (10, 5, 4),
-- Đá xay việt quất: SIZE, SUGAR, TOPPING
(11, 1, 1), (11, 2, 2), (11, 5, 3);
