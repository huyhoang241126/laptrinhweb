-- Bổ sung danh mục thứ 5 và 10 món để đạt >= 5 danh mục và >= 20 món (tổng 22 món)
INSERT INTO categories (id, name, slug, sort_order, active) VALUES
(5, 'Nước ép & Sinh tố', 'nuoc-ep-sinh-to', 5, TRUE);

INSERT INTO products (id, name, name_search, slug, short_description, description, image_url, category_id, base_price, dietary_tags, flavor_tags, caffeine_mg, prep_seconds, manual_available, out_of_stock, rating_avg, rating_count, popularity_score, active) VALUES
(13, 'Espresso đơn', 'espresso don', 'espresso-don', 'Shot espresso nguyên chất chiết xuất áp suất cao', 'Một shot espresso đậm đặc từ hạt Arabica kết hợp Robusta rang vừa, lớp crema vàng óng.', NULL, 1, 32000, 'VEGAN,DAIRY_FREE,LOW_SUGAR', 'STRONG', 80, 90, TRUE, FALSE, 4.7, 64, 580, TRUE),
(14, 'Americano đá', 'americano da', 'americano-da', 'Espresso pha loãng thanh nhẹ, tỉnh táo suốt ngày dài', 'Hai shot espresso hoà cùng nước lọc tinh khiết và đá viên, giữ trọn hương thơm cà phê.', NULL, 1, 35000, 'VEGAN,DAIRY_FREE,LOW_SUGAR', 'STRONG,REFRESHING', 100, 90, TRUE, FALSE, 4.7, 118, 760, TRUE),
(15, 'Cappuccino nóng', 'cappuccino nong', 'cappuccino-nong', 'Cân bằng hoàn hảo giữa espresso, sữa nóng và bọt sữa mịn', 'Thức uống Ý kinh điển với tỷ lệ 1:1:1 giữa espresso, sữa hấp và lớp bọt sữa dày xốp.', NULL, 1, 45000, '', 'MILKY,CREAMY', 75, 150, TRUE, FALSE, 4.8, 95, 690, TRUE),
(16, 'Trà sữa Ô long nướng', 'tra sua o long nuong', 'tra-sua-o-long-nuong', 'Trà ô long rang thơm nồng hoà quyện sữa béo mịn', 'Lá trà ô long nướng thủ công ủ đậm, pha cùng sữa tươi béo thơm không quá ngọt.', NULL, 2, 49000, '', 'SWEET,MILKY,CREAMY', 35, 150, TRUE, FALSE, 4.8, 156, 850, TRUE),
(17, 'Trà vải hoa hồng', 'tra vai hoa hong', 'tra-vai-hoa-hong', 'Trà nhài thanh mát kết hợp vải thiều mọng nước', 'Hương hoa hồng dịu nhẹ hoà cùng trà nhài ủ lạnh và trái vải tươi giòn ngọt.', NULL, 2, 47000, 'VEGAN,DAIRY_FREE', 'FRUITY,REFRESHING,SWEET', 25, 120, TRUE, FALSE, 4.7, 104, 710, TRUE),
(18, 'Chocolate đá xay', 'chocolate da xay', 'chocolate-da-xay', 'Sô-cô-la Bỉ đậm vị xay mịn cùng kem tươi mát lạnh', 'Bột cacao nguyên chất kết hợp sốt sô-cô-la Bỉ xay nhuyễn với sữa tươi và đá.', NULL, 3, 55000, 'CAFFEINE_FREE', 'SWEET,CREAMY,MILKY', 0, 180, TRUE, FALSE, 4.7, 89, 670, TRUE),
(19, 'Bánh Croissant bơ tỏi', 'banh croissant bo toi', 'banh-croissant-bo-toi', 'Bánh sừng bò nghìn lớp nướng giòn thơm bơ tỏi', 'Vỏ bánh ngàn lớp giòn rụm, bên trong mềm xốp thấm đẫm sốt bơ tỏi phô mai thơm lừng.', NULL, 4, 38000, 'CAFFEINE_FREE', 'CREAMY', 0, 60, TRUE, FALSE, 4.8, 92, 650, TRUE),
(20, 'Bánh Mousse chanh dây', 'banh mousse chanh day', 'banh-mousse-chanh-day', 'Kem mousse chua thanh vị chanh dây tươi mát', 'Lớp mousse mềm tan kết hợp lớp thạch chanh dây chua ngọt cân bằng, ăn kèm trà rất hợp.', NULL, 4, 42000, 'CAFFEINE_FREE', 'FRUITY,SWEET,CREAMY', 0, 60, TRUE, FALSE, 4.7, 73, 610, TRUE),
(21, 'Nước ép cam tươi', 'nuoc ep cam tuoi', 'nuoc-ep-cam-tuoi', '100% cam sành vắt tươi giàu vitamin C', 'Cam sành tuyển chọn vắt trực tiếp khi gọi món, không chất bảo quản, thanh mát tự nhiên.', NULL, 5, 45000, 'VEGAN,DAIRY_FREE,CAFFEINE_FREE,LOW_SUGAR', 'FRUITY,REFRESHING', 0, 120, TRUE, FALSE, 4.8, 121, 790, TRUE),
(22, 'Sinh tố xoài sữa chua', 'sinh to xoai sua chua', 'sinh-to-xoai-sua-chua', 'Xoài cát chín ngọt xay cùng sữa chua sánh mịn', 'Xoài chín cây hoà quyện sữa chua lên men tự nhiên, thơm béo nhẹ và giải nhiệt cực tốt.', NULL, 5, 49000, 'CAFFEINE_FREE', 'FRUITY,SWEET,CREAMY,REFRESHING', 0, 180, TRUE, FALSE, 4.8, 86, 700, TRUE);

-- Gắn nhóm tuỳ chọn cho các món mới
INSERT INTO product_option_groups (product_id, group_id, sort_order) VALUES
-- Espresso đơn: SIZE, SUGAR
(13, 1, 1), (13, 2, 2),
-- Americano đá: SIZE, SUGAR, ICE, TOPPING
(14, 1, 1), (14, 2, 2), (14, 3, 3), (14, 5, 4),
-- Cappuccino nóng: SIZE, SUGAR, MILK
(15, 1, 1), (15, 2, 2), (15, 4, 3),
-- Trà sữa Ô long nướng: SIZE, SUGAR, ICE, MILK, TOPPING
(16, 1, 1), (16, 2, 2), (16, 3, 3), (16, 4, 4), (16, 5, 5),
-- Trà vải hoa hồng: SIZE, SUGAR, ICE, TOPPING
(17, 1, 1), (17, 2, 2), (17, 3, 3), (17, 5, 4),
-- Chocolate đá xay: SIZE, SUGAR, MILK, TOPPING
(18, 1, 1), (18, 2, 2), (18, 4, 3), (18, 5, 4),
-- Nước ép cam tươi: SIZE, SUGAR, ICE
(21, 1, 1), (21, 2, 2), (21, 3, 3),
-- Sinh tố xoài sữa chua: SIZE, SUGAR, TOPPING
(22, 1, 1), (22, 2, 2), (22, 5, 3);
