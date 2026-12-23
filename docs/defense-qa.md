# Câu hỏi Phản biện & Đáp án (Defense Q&A — B14.4)

1. **Vì sao chọn microservices cho quán cà phê, 13 service có quá nhiều không, và việc chia tầng giải quyết gì?**
   Thực tế một quán cà phê đơn lẻ nên bắt đầu bằng modular monolith; nhóm chọn microservices để đáp ứng trọn vẹn mục tiêu học thuật của môn học (cô lập dữ liệu, cân bằng tải, giao tiếp đồng bộ/bất đồng bộ, chịu lỗi độc lập). 13 service sẽ nặng trên máy sinh viên 8 GB RAM, nên việc chia 3 tầng (`APP_TIER` + Compose profiles trong `docker-compose.yml`) giúp chạy trọn vẹn 10 service cốt lõi ở Tầng 1 (~6 GB RAM) mà vẫn giữ kiến trúc mở cho Tầng 2/3 (`503 FEATURE_UNAVAILABLE`).

2. **Vì sao dùng một MySQL nhiều schema thay vì mỗi service một máy chủ, và điều đó đánh đổi gì?**
   Chạy 10 container MySQL riêng trên máy 8 GB sẽ tốn thêm ~4–5 GB RAM. Dùng 1 container MySQL 8.4 với 11 schema và 12 tài khoản riêng (`deploy/mysql/init.sql`) vẫn đảm bảo cô lập logic ở mức quyền DB (đã chứng minh trong `docs/evidence/tier1-checks.txt`: `user_user` bị từ chối `SELECT` trên `order_db.orders`). Đánh đổi là chia sẻ chung I/O và vẫn còn điểm lỗi đơn (SPOF) ở tầng DB — cần tách instance khi triển khai thật.

3. **Idempotency hoạt động thế nào, và điều gì xảy ra khi hai yêu cầu cùng khoá đến cùng lúc?**
   `IdempotencyHelper` (`cafe-common`) dùng lệnh nguyên tử Redis `SET NX` lên khoá `idem:{userKey}:{key}` (TTL 24h) kèm mã băm SHA-256 của body. Nếu hai yêu cầu đến cùng lúc, yêu cầu thắng chiếm khoá với trạng thái `IN_PROGRESS`, yêu cầu thứ hai nhận `409 CONFLICT`; khi xong sẽ lưu phản hồi `DONE` để các lần phát lại cùng body nhận đúng kết quả cũ kèm header `Idempotent-Replay: true` (đã kiểm ở `smoke.sh 1` bước 4), còn khác body nhận `422 IDEMPOTENCY_KEY_REUSED`.

4. **Vì sao cần Outbox, và nếu Kafka chết giữa lúc tạo đơn thì dữ liệu thế nào?**
   Nếu lưu DB xong rồi mới gọi `kafkaTemplate.send()` trực tiếp, tiến trình chết giữa hai bước sẽ làm mất sự kiện (dual-write problem). `order-service` và `payment-service` ghi bảng `outbox_event` trong **cùng giao dịch DB** với đơn hàng/thanh toán (`V2__outbox_and_history.sql`), rồi `OutboxRelay` quét mỗi 500ms bằng `SELECT ... FOR UPDATE SKIP LOCKED`. Nếu Kafka chết, đơn vẫn lưu an toàn và các dòng `sent_at IS NULL` sẽ tự động được đẩy bù khi Kafka sống lại.

5. **Hai người cùng đặt chỗ cuối cùng của một khung giờ (Pickup) thì sao?**
   `PickupSlotService` trong `order-service` giữ chỗ trên khoá `pickup:slot:{branchId}:{yyyyMMddHHmm}` bằng một **script Lua nguyên tử** trên Redis: kiểm tra nếu `count >= maxOrdersPerSlot` thì trả `-1` (`409 SLOT_FULL`), ngược lại mới `INCR` và đặt `EXPIRE`. Vì Redis thực thi Lua đơn luồng nguyên tử, hai yêu cầu đồng thời không thể cùng vượt trần; nếu bước lưu DB lỗi hoặc đơn bị huỷ thì hoàn trả lại 1 chỗ.

6. **Làm sao đảm bảo không trừ kho hai lần (hoặc xử lý sự kiện hai lần) cho một đơn?**
   Mọi consumer đều thiết kế idempotent: các service có DB (`order-service`, `notification-service`, `report-service`) ghi bảng `processed_event(event_id, consumer)` trong cùng giao dịch với tác dụng nghiệp vụ; `recommendation-service` dùng Redis `SET NX evt:recommendation:{eventId}` (TTL 7 ngày). Ở Tầng 2 (`inventory-service`), thiết kế thêm bảng `consumed_order(order_id PK)` bảo đảm mỗi đơn chỉ trừ kho đúng một lần dù Kafka giao lại tin (at-least-once).

7. **Thu hồi JWT bằng cách nào, và gateway chống giả mạo header `X-User-*` ra sao?**
   Access token ngắn hạn (15 phút); khi đăng xuất `user-service` ghi `jwt:bl:{jti}` vào Redis đến lúc hết hạn; với `GUEST`, `store-service` xoá `guest:session:{sessionId}` khi release bàn — `JwtAuthFilter` ở gateway tra cả hai khoá này và trả `401 TOKEN_INVALID` ngay lập tức (`JwtAuthFilterTest`). Trước khi xác thực, gateway **xoá toàn bộ** header `X-User-*`, `X-Table-Id`, `X-Session-Id`, `X-Internal-Secret` từ client; các service phía sau chạy `GatewayContextFilter` bắt buộc `X-Internal-Secret` so sánh thời gian cố định (`CafeCommonTest`).

8. **Vì sao dùng SSE chứ không dùng WebSocket?**
   Toàn bộ luồng thời gian thực của quán cà phê (đơn mới vào inbox, trạng thái đơn, phiếu KDS, trạng thái bàn) đều là **một chiều server → client**, còn thao tác ghi của người dùng đi qua REST chuẩn để tận dụng `Idempotency-Key`, rate limit và phân quyền. SSE chạy trên HTTP chuẩn, dễ đi qua Nginx (`proxy_buffering off`), tự có `id:`/`event:` và nhẹ hơn WebSocket; đồng thời `notification-service` dùng Redis pub/sub `rt:fanout` để chạy được nhiều bản sao.

9. **Giới hạn tần suất dùng thuật toán nào, và vì sao cho qua khi Redis lỗi (fail-open)?**
   Gateway dùng thuật toán **Token Bucket** (`RedisRateLimiter` của Spring Cloud Gateway) chia 6 nhóm trong `api-gateway/application.yml` (theo IP với đường public/auth, theo user với đường đã đăng nhập). `RateLimiterConfig` chỉ tin `X-Forwarded-For` khi kết nối đến từ proxy tin cậy (`frontend` Nginx đặt `$remote_addr`), còn mọi nguồn khác dùng IP kết nối trực tiếp (`RateLimiterConfigTest` 4/4 pass). Khi Redis lỗi, `FailOpenRedisRateLimiter` cho qua kèm log `WARN` và tăng `gateway_redis_failopen` để sự cố phụ ở Redis không làm tê liệt luồng đọc thực đơn.

10. **Vì sao `order-service` gọi `product-service` đồng bộ để tính giá thay vì tin giá do client gửi?**
    Trình duyệt hoàn toàn có thể bị sửa request để gửi giá 0 đồng hoặc tuỳ chọn đã hết hàng. Do đó `order-service` luôn gọi đồng bộ `POST /internal/products/resolve` (`ResolveServiceTest`) để lấy `basePrice`, `extraPrice` thật từ server và xác thực `required`/`minSelect`/`maxSelect`/`available` ngay tại thời điểm đặt; quy tắc tính tiền được kiểm chứng bằng unit test U1 (`PricingCalculatorTest`, ra đúng `115.400 đ`).

11. **Cân bằng tải thực hiện thế nào, và vì sao các service không giữ trạng thái trong bộ nhớ?**
    `product-service` chạy 2 container (`product-service-1`, `product-service-2`) cùng đăng ký tên `product-service` lên Eureka; gateway định tuyến qua `lb://product-service` (Spring Cloud LoadBalancer, chia đều **50/50** trong `docs/evidence/s2-load-test.txt`). Nếu giữ session/giỏ hàng trong RAM, request kế tiếp rơi vào instance khác sẽ mất dữ liệu — vì vậy toàn bộ trạng thái chia sẻ đều đặt ở MySQL/Redis (riêng kết nối SSE dùng `rt:fanout` pub/sub để đồng bộ giữa các instance).

12. **Chia hoá đơn bằng phương pháp Largest Remainder (phần dư lớn nhất) để làm gì?**
    Khi chia giảm giá voucher, điểm và phí giao theo tỷ lệ subtotal của từng nhóm bill trong đơn vị VND nguyên, nếu làm tròn xuống từng nhóm thì tổng các bill sẽ bị hụt vài đồng so với `order.total`. Phương pháp Largest Remainder phân bổ phần dư còn thiếu cho các nhóm có phần thập phân lớn nhất để bảo đảm tổng mọi bill luôn bằng chính xác `order.total` *(tính năng thuộc Tầng 3, chưa triển khai mã nguồn)*.

13. **Dữ liệu nhạy cảm được bảo vệ ra sao (mật khẩu, bí mật, log)?**
    Mật khẩu băm BCrypt cost 10 (`user-service`), không lưu plaintext; `.env.example` chỉ chứa `CHANGE_ME`, `.env` nằm trong `.gitignore`, sinh bí mật ngẫu nhiên bằng `scripts/init-env.sh`; `JWT_SECRET` yếu hoặc `< 32 byte` khiến service từ chối khởi động (`JwtServiceTest`). Trong log, tuyệt đối không ghi mật khẩu/token/mã xác nhận và số điện thoại được che còn 3 số cuối bằng `PhoneMasker` (`AuthServiceTest`).

14. **Muốn thêm chi nhánh mới hay một kênh thanh toán thật thì cần đổi những gì?**
    Hầu hết bảng và `AuthContext` đã mang `branchId` (header `X-Branch-Id`); chỉ cần bật `APP_TIER=3` (`multiBranch=true`), bỏ ép `branchId=1` ở gateway và mở `POST /api/store/branches`. Với cổng thanh toán thật (VNPay/MoMo/PayOS), chỉ cần thêm một adapter trong `payment-service` tạo phiên thanh toán và xác thực chữ ký webhook thật tại endpoint callback mà không cần sửa `order-service` hay Frontend nhờ sự kiện `PAYMENT_COMPLETED`.

15. **Điểm yếu lớn nhất của hệ thống hiện tại là gì?**
    Thứ nhất, Tầng 2 (`inventory-service`, `marketing-service`) và Tầng 3 (`hr-service`) hiện mới ở mức thiết kế kiến trúc/schema/gating `503` chứ chưa có mã nguồn. Thứ hai, hạ tầng hiện chạy đơn node (1 MySQL, 1 Redis, 1 Kafka KRaft) nên chưa đạt High Availability thật cho lớp lưu trữ, và thanh toán/thông báo đẩy đều ở mức mô phỏng phục vụ đồ án.

