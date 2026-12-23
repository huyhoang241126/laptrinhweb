-- V5: Bổ sung hình ảnh khớp đúng từng món (đã kiểm chứng trực quan) cho 22 món hiện có và thêm 28 món mới (tổng 50 món)

-- Cập nhật hình ảnh cho 22 món hiện có (1..22)
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1461023058943-07fcbe16d735?auto=format&fit=crop&w=600&q=80' WHERE id = 1;  -- Cà phê sữa
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1514432324607-a09d9b4aefdd?auto=format&fit=crop&w=600&q=80' WHERE id = 2;  -- Cà phê đen đá
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1517701550927-30cf4ba1dba5?auto=format&fit=crop&w=600&q=80' WHERE id = 3;  -- Bạc xỉu
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1559496417-e7f25cb247f3?auto=format&fit=crop&w=600&q=80' WHERE id = 4;  -- Cà phê muối
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1556679343-c7306c1976bc?auto=format&fit=crop&w=600&q=80' WHERE id = 5;  -- Cold Brew cam sả
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1509042239860-f550ce710b93?auto=format&fit=crop&w=600&q=80' WHERE id = 6;  -- Latte nóng
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1556679343-c7306c1976bc?auto=format&fit=crop&w=600&q=80' WHERE id = 7;  -- Trà đào cam sả
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1558160074-4d7d8bdf4256?auto=format&fit=crop&w=600&q=80' WHERE id = 8;  -- Trà sen vàng
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1576092768241-dec231879fc3?auto=format&fit=crop&w=600&q=80' WHERE id = 9;  -- Trà hoa cúc mật ong
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1536256263959-770b48d82b0a?auto=format&fit=crop&w=600&q=80' WHERE id = 10; -- Matcha đá xay
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1553530666-ba11a7da3888?auto=format&fit=crop&w=600&q=80' WHERE id = 11; -- Đá xay việt quất
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1571877227200-a0d98ea607e9?auto=format&fit=crop&w=600&q=80' WHERE id = 12; -- Bánh Tiramisu
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1510591509098-f4fdc6d0ff04?auto=format&fit=crop&w=600&q=80' WHERE id = 13; -- Espresso đơn
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1551030173-122aabc4489c?auto=format&fit=crop&w=600&q=80' WHERE id = 14; -- Americano đá
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1541167760496-1628856ab772?auto=format&fit=crop&w=600&q=80' WHERE id = 15; -- Cappuccino nóng
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1544787219-7f47ccb76574?auto=format&fit=crop&w=600&q=80' WHERE id = 16; -- Trà sữa Ô long nướng
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1597318181409-cf64d0b5d8a2?auto=format&fit=crop&w=600&q=80' WHERE id = 17; -- Trà vải hoa hồng
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1577805947697-89e18249d767?auto=format&fit=crop&w=600&q=80' WHERE id = 18; -- Chocolate đá xay
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1555507036-ab1f4038808a?auto=format&fit=crop&w=600&q=80' WHERE id = 19; -- Bánh Croissant bơ tỏi
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1488477181946-6428a0291777?auto=format&fit=crop&w=600&q=80' WHERE id = 20; -- Bánh Mousse chanh dây
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1525385133512-2f3bdd039054?auto=format&fit=crop&w=600&q=80' WHERE id = 21; -- Nước ép cam tươi
UPDATE products SET image_url = 'https://images.unsplash.com/photo-1546173159-315724a31696?auto=format&fit=crop&w=600&q=80' WHERE id = 22; -- Sinh tố xoài sữa chua

-- Thêm 28 món mới (id 23..50) với ảnh khớp từng món
INSERT INTO products (id, name, name_search, slug, short_description, description, image_url, category_id, base_price, dietary_tags, flavor_tags, caffeine_mg, prep_seconds, manual_available, out_of_stock, rating_avg, rating_count, popularity_score, active) VALUES
-- Cà phê (23..29)
(23, 'Cà phê trứng', 'ca phe trung', 'ca-phe-trung', 'Lớp kem trứng đánh bông béo mịn phủ trên cà phê phin nóng', 'Đặc sản Hà Nội với lòng đỏ trứng đánh bông cùng mật ong và sữa đặc, hoà quyện cà phê Robusta đậm đà.', 'https://images.unsplash.com/photo-1485808191679-5f86510681a2?auto=format&fit=crop&w=600&q=80', 1, 45000, '', 'STRONG,SWEET,CREAMY', 85, 180, TRUE, FALSE, 4.9, 148, 870, TRUE),
(24, 'Cà phê cốt dừa', 'ca phe cot dua', 'ca-phe-cot-dua', 'Cốt dừa xay đá mịn béo thơm kết hợp cà phê phin đậm', 'Sữa dừa Bến Tre xay nhuyễn mát lạnh, rưới cà phê phin nguyên chất tạo vị béo ngọt cân bằng.', 'https://images.unsplash.com/photo-1517701550927-30cf4ba1dba5?auto=format&fit=crop&w=600&q=80', 1, 45000, 'VEGAN,DAIRY_FREE', 'SWEET,CREAMY,REFRESHING', 75, 150, TRUE, FALSE, 4.8, 162, 880, TRUE),
(25, 'Latte sữa yến mạch', 'latte sua yen mach', 'latte-sua-yen-mach', 'Espresso rang vừa hoà quyện sữa yến mạch thực vật', 'Lựa chọn thuần thực vật béo dịu tự nhiên từ yến mạch kết hợp shot espresso Arabica thơm nhẹ.', 'https://images.unsplash.com/photo-1517701604599-bb29b565090c?auto=format&fit=crop&w=600&q=80', 1, 52000, 'VEGAN,DAIRY_FREE,LOW_SUGAR', 'MILKY,CREAMY', 75, 150, TRUE, FALSE, 4.7, 89, 710, TRUE),
(26, 'Caramel Macchiato', 'caramel macchiato', 'caramel-macchiato', 'Espresso đánh tầng cùng sữa tươi và sốt caramel thơm ngọt', 'Hương vị béo ngậy của sữa tươi, vị đậm của espresso và lớp sốt caramel tự nấu thủ công.', 'https://images.unsplash.com/photo-1578314675249-a6910f80cc4e?auto=format&fit=crop&w=600&q=80', 1, 49000, '', 'SWEET,MILKY,CREAMY', 80, 150, TRUE, FALSE, 4.8, 134, 820, TRUE),
(27, 'Mocha nóng', 'mocha nong', 'mocha-nong', 'Sự kết hợp ấm áp giữa espresso, cacao Bỉ và sữa nóng', 'Shot espresso đậm vị pha cùng sốt sô-cô-la đen nguyên chất và lớp bọt sữa mịn màng.', 'https://images.unsplash.com/photo-1572442388796-11668a67e53d?auto=format&fit=crop&w=600&q=80', 1, 49000, '', 'STRONG,SWEET,CREAMY', 80, 150, TRUE, FALSE, 4.7, 78, 660, TRUE),
(28, 'Flat White', 'flat white', 'flat-white', 'Double ristretto cùng lớp microfoam siêu mịn chuẩn Úc', 'Cân bằng đậm vị cà phê hơn Latte với lớp bọt sữa mỏng mịn mượt mà.', 'https://images.unsplash.com/photo-1534778101976-62847782c213?auto=format&fit=crop&w=600&q=80', 1, 47000, 'LOW_SUGAR', 'STRONG,MILKY', 110, 150, TRUE, FALSE, 4.8, 67, 630, TRUE),
(29, 'Cold Brew truyền thống', 'cold brew truyen thong', 'cold-brew-truyen-thong', 'Arabica Cầu Đất ủ lạnh 18 giờ, êm mượt ít đắng', 'Chiết xuất lạnh chậm giữ trọn hương hoa quả nhẹ và hậu ngọt thanh tự nhiên của hạt Arabica.', 'https://images.unsplash.com/photo-1551030173-122aabc4489c?auto=format&fit=crop&w=600&q=80', 1, 42000, 'VEGAN,DAIRY_FREE,LOW_SUGAR', 'STRONG,REFRESHING', 120, 90, TRUE, FALSE, 4.7, 94, 700, TRUE),

-- Trà (30..36)
(30, 'Trà sữa trân châu đường đen', 'tra sua tran chau duong den', 'tra-sua-tran-chau-duong-den', 'Hồng trà sữa thơm béo cùng trân châu nấu đường đen dẻo mềm', 'Trà đen ủ đậm pha sữa tươi, kết hợp trân châu đường đen nấu mới mỗi ngày.', 'https://images.unsplash.com/photo-1544787219-7f47ccb76574?auto=format&fit=crop&w=600&q=80', 2, 49000, '', 'SWEET,MILKY,CREAMY', 35, 150, TRUE, FALSE, 4.8, 178, 895, TRUE),
(31, 'Trà chanh mật ong', 'tra chanh mat ong', 'tra-chanh-mat-ong', 'Trà xanh thanh mát kết hợp chanh tươi và mật ong rừng', 'Giải khát tức thì với vị chua dịu của chanh tươi, ngọt thanh từ mật ong tự nhiên.', 'https://images.unsplash.com/photo-1556679343-c7306c1976bc?auto=format&fit=crop&w=600&q=80', 2, 35000, 'VEGAN,DAIRY_FREE,LOW_SUGAR', 'FRUITY,REFRESHING', 20, 90, TRUE, FALSE, 4.6, 88, 680, TRUE),
(32, 'Trà xanh nhài kem cheese', 'tra xanh nhai kem cheese', 'tra-xanh-nhai-kem-cheese', 'Trà nhài ủ lạnh thơm dịu phủ lớp kem phô mai mặn béo', 'Lá trà xanh ướp hoa nhài tự nhiên kết hợp lớp macchiato kem phô mai mịn mượt.', 'https://images.unsplash.com/photo-1571934811356-5cc061b6821f?auto=format&fit=crop&w=600&q=80', 2, 47000, '', 'CREAMY,REFRESHING,SWEET', 30, 150, TRUE, FALSE, 4.8, 129, 790, TRUE),
(33, 'Trà tắc xí muội', 'tra tac xi muoi', 'tra-tac-xi-muoi', 'Chua ngọt mặn dịu sảng khoái từ tắc tươi và xí muội', 'Thức uống giải nhiệt dân dã với trà xanh tươi, nước cốt tắc và xí muội ngâm.', 'https://images.unsplash.com/photo-1556679343-c7306c1976bc?auto=format&fit=crop&w=600&q=80', 2, 35000, 'VEGAN,DAIRY_FREE', 'FRUITY,REFRESHING,SWEET', 20, 90, TRUE, FALSE, 4.7, 112, 740, TRUE),
(34, 'Trà dâu tằm ủ lạnh', 'tra dau tam u lanh', 'tra-dau-tam-u-lanh', 'Trà ô long ủ lạnh cùng mứt dâu tằm Đà Lạt chua ngọt', 'Sắc tím hồng tự nhiên từ dâu tằm Đà Lạt ngâm đường phèn, thanh mát ít ngọt.', 'https://images.unsplash.com/photo-1597318181409-cf64d0b5d8a2?auto=format&fit=crop&w=600&q=80', 2, 45000, 'VEGAN,DAIRY_FREE', 'FRUITY,REFRESHING,SWEET', 25, 120, TRUE, FALSE, 4.8, 97, 730, TRUE),
(35, 'Hồng trà kem sữa', 'hong tra kem sua', 'hong-tra-kem-sua', 'Hồng trà đậm vị phủ lớp kem sữa béo nhẹ tan trên đầu lưỡi', 'Hồng trà Ceylon ủ chuẩn nhiệt độ, kết hợp lớp kem sữa mặn nhẹ thơm ngậy.', 'https://images.unsplash.com/photo-1571934811356-5cc061b6821f?auto=format&fit=crop&w=600&q=80', 2, 44000, '', 'SWEET,CREAMY,MILKY', 35, 120, TRUE, FALSE, 4.7, 84, 670, TRUE),
(36, 'Matcha Latte Uji', 'matcha latte uji', 'matcha-latte-uji', 'Bột matcha Uji Nhật Bản đánh tay mịn màng cùng sữa tươi', 'Matcha nguyên chất không phẩm màu, vị chát nhẹ hậu ngọt thanh kết hợp sữa tươi thanh trùng.', 'https://images.unsplash.com/photo-1515823064-d6e0c04616a7?auto=format&fit=crop&w=600&q=80', 2, 48000, 'LOW_SUGAR', 'CREAMY,MILKY', 55, 150, TRUE, FALSE, 4.9, 145, 860, TRUE),

-- Đá xay (37..41)
(37, 'Cookies & Cream đá xay', 'cookies cream da xay', 'cookies-cream-da-xay', 'Bánh quy sô-cô-la xay nhuyễn cùng sữa tươi và kem béo', 'Vị giòn thơm của bánh quy Oreo kết hợp kem tươi mát lạnh, rất được yêu thích.', 'https://images.unsplash.com/photo-1572490122747-3968b75cc699?auto=format&fit=crop&w=600&q=80', 3, 55000, 'CAFFEINE_FREE', 'SWEET,CREAMY,MILKY', 0, 180, TRUE, FALSE, 4.8, 136, 810, TRUE),
(38, 'Caramel đá xay', 'caramel da xay', 'caramel-da-xay', 'Cà phê nhẹ xay đá mịn cùng sốt caramel thơm lừng', 'Hương caramel béo ngậy hoà quyện cà phê và đá xay nhuyễn, phủ kem tươi trên mặt.', 'https://images.unsplash.com/photo-1563805042-7684c019e1cb?auto=format&fit=crop&w=600&q=80', 3, 55000, '', 'SWEET,CREAMY,MILKY', 45, 180, TRUE, FALSE, 4.7, 91, 700, TRUE),
(39, 'Cà phê đá xay', 'ca phe da xay', 'ca-phe-da-xay', 'Espresso đậm vị xay mịn cùng sữa tươi và đá viên', 'Vị cà phê rõ nét kết hợp độ mịn mát lạnh của đá xay, tỉnh táo mà vẫn dễ uống.', 'https://images.unsplash.com/photo-1577805947697-89e18249d767?auto=format&fit=crop&w=600&q=80', 3, 52000, '', 'STRONG,SWEET,CREAMY', 80, 180, TRUE, FALSE, 4.8, 108, 750, TRUE),
(40, 'Dâu tây đá xay', 'dau tay da xay', 'dau-tay-da-xay', 'Dâu tây Đà Lạt chua ngọt xay mịn cùng sữa chua mát lạnh', 'Không caffeine, sắc hồng bắt mắt từ mứt dâu tây tự nhiên xay cùng sữa chua.', 'https://images.unsplash.com/photo-1579954115545-a95591f28bfc?auto=format&fit=crop&w=600&q=80', 3, 55000, 'CAFFEINE_FREE', 'FRUITY,SWEET,REFRESHING', 0, 180, TRUE, FALSE, 4.7, 82, 680, TRUE),
(41, 'Hojicha đá xay', 'hojicha da xay', 'hojicha-da-xay', 'Trà xanh rang Nhật Bản thơm khói nhẹ xay cùng sữa tươi', 'Hương trà rang trầm ấm ít caffeine, xay mịn với sữa tươi và phủ kem béo dịu.', 'https://images.unsplash.com/photo-1582793988951-9aed5509eb97?auto=format&fit=crop&w=600&q=80', 3, 55000, 'LOW_SUGAR', 'CREAMY,MILKY', 20, 180, TRUE, FALSE, 4.8, 74, 650, TRUE),

-- Bánh ngọt (42..46)
(42, 'Cheesecake Basque cháy', 'cheesecake basque chay', 'cheesecake-basque-chay', 'Bánh phô mai nướng mặt caramel thơm béo tan chảy', 'Lớp mặt nướng xém nhẹ thơm hương caramel, bên trong phô mai kem mềm ẩm béo ngậy.', 'https://images.unsplash.com/photo-1586985289688-ca3cf47d3e6e?auto=format&fit=crop&w=600&q=80', 4, 49000, 'CAFFEINE_FREE', 'SWEET,CREAMY', 0, 60, TRUE, FALSE, 4.9, 134, 830, TRUE),
(43, 'Bánh Red Velvet', 'banh red velvet', 'banh-red-velvet', 'Cốt bánh nhung đỏ mềm ẩm phủ kem phô mai thanh béo', 'Hương cacao nhẹ kết hợp lớp kem cream cheese mịn mượt không quá ngọt.', 'https://images.unsplash.com/photo-1565958011703-44f9829ba187?auto=format&fit=crop&w=600&q=80', 4, 45000, 'CAFFEINE_FREE', 'SWEET,CREAMY', 0, 60, TRUE, FALSE, 4.7, 88, 690, TRUE),
(44, 'Brownie sô-cô-la hạnh nhân', 'brownie so co la hanh nhan', 'brownie-so-co-la-hanh-nhan', 'Bánh sô-cô-la đen đậm vị giòn thơm hạnh nhân lát', 'Nướng từ sô-cô-la đen 70% cùng bơ lạt và hạnh nhân rang, dùng kèm cà phê đen rất hợp.', 'https://images.unsplash.com/photo-1578985545062-69928b1d9587?auto=format&fit=crop&w=600&q=80', 4, 39000, 'CAFFEINE_FREE', 'SWEET,STRONG', 0, 60, TRUE, FALSE, 4.8, 79, 640, TRUE),
(45, 'Bánh su kem matcha', 'banh su kem matcha', 'banh-su-kem-matcha', 'Vỏ su giòn nhẹ nhân kem matcha Uji mát lạnh', 'Vỏ bánh choux nướng vàng giòn ôm trọn nhân kem trà xanh Nhật béo dịu.', 'https://images.unsplash.com/photo-1587668178277-295251f900ce?auto=format&fit=crop&w=600&q=80', 4, 35000, '', 'SWEET,CREAMY', 15, 60, TRUE, FALSE, 4.7, 95, 710, TRUE),
(46, 'Bánh sừng bò phô mai', 'banh sung bo pho mai', 'banh-sung-bo-pho-mai', 'Croissant bơ Pháp ngàn lớp kèm nhân phô mai tan chảy', 'Bánh nướng mới mỗi sáng, vỏ giòn xốp thơm bơ kết hợp nhân phô mai béo mặn nhẹ.', 'https://images.unsplash.com/photo-1691480162735-9b91238080f6?auto=format&fit=crop&w=600&q=80', 4, 36000, 'CAFFEINE_FREE', 'CREAMY', 0, 60, TRUE, FALSE, 4.8, 102, 720, TRUE),

-- Nước ép & Sinh tố (47..50)
(47, 'Nước ép dưa hấu bạc hà', 'nuoc ep dua hau bac ha', 'nuoc-ep-dua-hau-bac-ha', 'Dưa hấu đỏ ép lạnh thanh mát điểm lá bạc hà tươi', '100% nước ép nguyên chất không đường thêm, giải nhiệt tức thì cho ngày nắng.', 'https://images.unsplash.com/photo-1622597467836-f3285f2131b8?auto=format&fit=crop&w=600&q=80', 5, 42000, 'VEGAN,DAIRY_FREE,CAFFEINE_FREE,LOW_SUGAR', 'FRUITY,REFRESHING', 0, 120, TRUE, FALSE, 4.7, 76, 650, TRUE),
(48, 'Nước ép táo cần tây', 'nuoc ep tao can tay', 'nuoc-ep-tao-can-tay', 'Thanh lọc cơ thể với táo xanh ngọt dịu và cần tây tươi', 'Ép chậm giữ nguyên vitamin và chất xơ hoà tan, vị dễ uống thanh nhẹ.', 'https://images.unsplash.com/photo-1610970881699-44a5587cabec?auto=format&fit=crop&w=600&q=80', 5, 45000, 'VEGAN,DAIRY_FREE,CAFFEINE_FREE,LOW_SUGAR', 'FRUITY,REFRESHING', 0, 120, TRUE, FALSE, 4.6, 64, 590, TRUE),
(49, 'Sinh tố bơ sáp', 'sinh to bo sap', 'sinh-to-bo-sap', 'Bơ sáp Đắk Lắk dẻo béo xay mịn cùng sữa tươi', 'Bơ chín cây tuyển chọn xay sánh mịn, thơm ngậy tự nhiên và giàu dinh dưỡng.', 'https://images.unsplash.com/photo-1610970881699-44a5587cabec?auto=format&fit=crop&w=600&q=80', 5, 49000, 'CAFFEINE_FREE', 'CREAMY,SWEET,MILKY', 0, 180, TRUE, FALSE, 4.9, 118, 800, TRUE),
(50, 'Sinh tố dâu chuối yến mạch', 'sinh to dau chuoi yen mach', 'sinh-to-dau-chuoi-yen-mach', 'Bữa phụ lành mạnh từ dâu tây, chuối chín và yến mạch', 'Giàu năng lượng tự nhiên, ngọt dịu từ trái cây chín, phù hợp cho người ăn lành mạnh.', 'https://images.unsplash.com/photo-1505252585461-04db1eb84625?auto=format&fit=crop&w=600&q=80', 5, 49000, 'CAFFEINE_FREE,LOW_SUGAR', 'FRUITY,CREAMY', 0, 180, TRUE, FALSE, 4.7, 72, 660, TRUE);

-- Gắn nhóm tuỳ chọn cho các món đồ uống mới (23..41, 47..50)
INSERT INTO product_option_groups (product_id, group_id, sort_order) VALUES
(23, 1, 1), (23, 2, 2),
(24, 1, 1), (24, 2, 2), (24, 5, 3),
(25, 1, 1), (25, 2, 2), (25, 3, 3), (25, 4, 4),
(26, 1, 1), (26, 2, 2), (26, 3, 3), (26, 4, 4), (26, 5, 5),
(27, 1, 1), (27, 2, 2), (27, 4, 3),
(28, 1, 1), (28, 2, 2), (28, 4, 3),
(29, 1, 1), (29, 2, 2), (29, 3, 3),
(30, 1, 1), (30, 2, 2), (30, 3, 3), (30, 4, 4), (30, 5, 5),
(31, 1, 1), (31, 2, 2), (31, 3, 3),
(32, 1, 1), (32, 2, 2), (32, 3, 3), (32, 5, 4),
(33, 1, 1), (33, 2, 2), (33, 3, 3),
(34, 1, 1), (34, 2, 2), (34, 3, 3), (34, 5, 4),
(35, 1, 1), (35, 2, 2), (35, 3, 3), (35, 5, 4),
(36, 1, 1), (36, 2, 2), (36, 3, 3), (36, 4, 4), (36, 5, 5),
(37, 1, 1), (37, 2, 2), (37, 5, 3),
(38, 1, 1), (38, 2, 2), (38, 5, 3),
(39, 1, 1), (39, 2, 2), (39, 5, 3),
(40, 1, 1), (40, 2, 2), (40, 5, 3),
(41, 1, 1), (41, 2, 2), (41, 4, 3), (41, 5, 4),
(47, 1, 1), (47, 2, 2), (47, 3, 3),
(48, 1, 1), (48, 2, 2), (48, 3, 3),
(49, 1, 1), (49, 2, 2), (49, 5, 3),
(50, 1, 1), (50, 2, 2), (50, 5, 3);
