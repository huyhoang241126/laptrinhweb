# Lab 8 — Thiết kế lựa chọn hệ lưu trữ (SQL / Redis / MongoDB)

Tài liệu này phân tích và đối chiếu toàn bộ các loại dữ liệu trong hệ thống **Mộc Coffee Microservices** với 3 công nghệ lưu trữ: **MySQL 8.4 (SQL)**, **Redis 7.4 (In-Memory Key-Value / Data Structures)** và **MongoDB 7.0 (Document NoSQL)**, kèm đường dẫn mã nguồn thực tế.

---

## 1. Nguyên tắc kiến trúc lựa chọn lưu trữ

1. **MySQL 8.4 (Relational / ACID) — Dữ liệu lõi, tài chính, ràng buộc toàn vẹn**:
   - Mọi dữ liệu liên quan đến **đơn hàng, thanh toán, hoàn tiền, ca thu ngân, kho nguyên liệu, bảng giá sản phẩm, tài khoản/RBAC, nhân sự, khuyến mãi, báo cáo đối soát** bắt buộc lưu trong MySQL với cơ sở dữ liệu tách biệt theo từng microservice (*Database-per-Service*).
   - Đảm bảo giao dịch ACID, khóa ngoại/unique constraint, Optimistic Locking (`@Version`), và Transactional Outbox (`outbox_event`) để không mất sự kiện khi phát lên Kafka.
   - **Tuyệt đối không** dùng cache để tính giá đơn hàng: `PriceCheckService.resolve()` luôn đọc trực tiếp từ MySQL (`product_db`).

2. **Redis 7.4 (In-Memory + AOF persistence) — Dữ liệu tạm thời, tái tạo được, tốc độ cao, có TTL**:
   - Dùng cho **Cache đọc nhiều/ghi ít** (thực đơn, chi tiết món, cấu hình chi nhánh, quyền vai trò, danh sách user theo quyền, báo cáo tổng quan, kết quả gợi ý), **trạng thái phiên ngắn hạn** (giỏ hàng, đơn nhóm, hồ sơ quiz, slot nhận món), **cơ chế hạ tầng phân tán** (JWT blacklist, Idempotency-Key, API Gateway Rate Limiter token bucket, Distributed Lock cho scheduled job, Redis Pub/Sub fan-out cho SSE giữa nhiều replica) và **cấu trúc dữ liệu chuyên biệt** (Sorted Set `ZSET` xếp hạng món phổ biến & sở thích người dùng).
   - **Nguyên tắc an toàn**:
     - Mọi khóa cache đều có **TTL dương** (không tồn tại key vô hạn gây phình RAM).
     - Cache áp dụng **Fail-Open** (`FailOpenCacheErrorHandler`): khi Redis gặp sự cố, đọc thực đơn/phân quyền tự động fallback về DB thay vì trả lỗi 500.
     - Redis bật **AOF (`appendonly yes`)** để giữ giỏ hàng và khóa idempotency khi Redis restart, và bật xác thực mật khẩu (`--requirepass`).

3. **MongoDB 7.0 (Document Store) — Dữ liệu hướng tài liệu, schema linh hoạt, tự động hết hạn (TTL index)**:
   - Dùng cho **`notification-service`** (`notification_db`, collection `notifications` và `counters`).
   - Thông báo đến từ 8 nguồn sự kiện khác nhau (`order.events`, `payment.events`, `inventory.events`, `review.events`, `hr.events`, `campaign.events`, `table.events`, `menu.events`), mỗi loại mang payload mở rộng `data` có cấu trúc khác nhau (ví dụ: `{orderId, orderCode, status}` với đơn hàng, `{ingredientId, ingredientName, alertType}` với kho, `{swapRequestId, slotId}` với đổi ca, `{campaignId, voucherId}` với khuyến mãi) — rất phù hợp mô hình Document không cần ALTER TABLE.
   - Tận dụng **TTL index** trên trường `expireAt` (`expireAfterSeconds: 0`) để MongoDB tự động dọn thông báo quá hạn (mặc định 90 ngày) mà không cần cron job `DELETE` nặng DB.
   - Tận dụng **Partial Unique Index** `{ eventId: 1, userId: 1, type: 1 }` (với filter `eventId` tồn tại) để đảm bảo idempotency cho Kafka consumer chỉ bằng một lệnh `insert` (bắt `DuplicateKeyException`) mà không cần transaction đa tài liệu.
   - Giữ nguyên hợp đồng API `AppNotification.id: Long` (số nguyên) cho frontend nhờ collection `counters` và thao tác nguyên tử `findAndModify($inc, upsert, returnNew)`.

---

## 2. Bảng đối chiếu dữ liệu — Hệ lưu trữ — Lý do — Mã nguồn

| Dữ liệu | Hệ lưu trữ | Key / Collection / Schema & TTL | Lý do chọn | Đường dẫn mã nguồn |
|---|---|---|---|---|
| **Tài khoản, vai trò, phiên refresh token, phê duyệt** | **SQL (MySQL)** | Schema `user_db` | Cần ACID, unique email/phone, quan hệ User–Role–Permission | `backend/user-service/src/main/java/com/example/cafe/user/entity/` |
| **Danh mục, món, nhóm tùy chọn, giá gốc** | **SQL (MySQL)** | Schema `product_db` | Nguồn chân lý (source of truth) cho giá và cấu trúc tùy chọn | `backend/product-service/src/main/java/com/example/cafe/product/entity/` |
| **Đơn hàng, chi tiết món, trạng thái, Outbox** | **SQL (MySQL)** | Schema `order_db` | Dữ liệu tài chính lõi, cần ACID + Transactional Outbox | `backend/order-service/src/main/java/com/example/cafe/order/entity/` |
| **Thanh toán, hoàn tiền, ca thu ngân** | **SQL (MySQL)** | Schema `payment_db` | Giao dịch tiền tệ, đối soát ca, chống chi trả trùng | `backend/payment-service/src/main/java/com/example/cafe/payment/entity/` |
| **Chi nhánh, bàn ăn, phiên bàn** | **SQL (MySQL)** | Schema `store_db` | Dữ liệu cấu hình nghiệp vụ, quan hệ chi nhánh – bàn | `backend/store-service/src/main/java/com/example/cafe/store/entity/` |
| **Kho nguyên liệu, lô hàng, công thức, cảnh báo** | **SQL (MySQL)** | Schema `inventory_db` | Trừ kho FEFO nguyên tử, chống âm kho | `backend/inventory-service/src/main/java/com/example/cafe/inventory/entity/` |
| **Voucher, điểm thưởng, đánh giá, chiến dịch** | **SQL (MySQL)** | Schema `marketing_db` | Ràng buộc số lượng voucher, lịch sử điểm thưởng | `backend/marketing-service/src/main/java/com/example/cafe/marketing/entity/` |
| **Lịch ca, đổi ca, chấm công** | **SQL (MySQL)** | Schema `hr_db` | Dữ liệu nhân sự có cấu trúc và quan hệ rõ ràng | `backend/hr-service/src/main/java/com/example/cafe/hr/entity/` |
| **Số liệu tổng hợp báo cáo theo ngày/món** | **SQL (MySQL)** | Schema `report_db` | Truy vấn tổng hợp (GROUP BY, khoảng thời gian) | `backend/report-service/src/main/java/com/example/cafe/report/entity/` |
| **Cache danh sách thực đơn & chi tiết món** | **Redis** | `cache::menu::*` (TTL 60s), `cache::product::{id}` (TTL 5m) | Đọc cực nhiều, ít ghi; evict tức thời khi sửa món/giá/tồn kho; fail-open | `backend/product-service/src/main/java/com/example/cafe/product/config/CacheConfig.java`, `ProductService.java`, `CategoryService.java`, `OptionGroupService.java` |
| **Cache quyền theo vai trò (RBAC)** | **Redis** | `cache::rolePerms::{role}` (TTL 5m) | Giảm tải truy vấn bảng `role_permissions` mỗi request đăng nhập/phân quyền | `backend/user-service/src/main/java/com/example/cafe/user/config/CacheConfig.java`, `RoleService.java` |
| **Cache danh sách userId theo quyền** | **Redis** | `cache::permHolders::{perm}` (TTL 60s) | Tránh gọi Feign tới `user-service` lặp lại mỗi khi có sự kiện Kafka gửi thông báo nhân viên | `backend/notification-service/src/main/java/com/example/cafe/notification/config/CacheConfig.java`, `PermissionHolderLookupService.java` |
| **Cache cấu hình chi nhánh** | **Redis** | `cache::branchConfig::{id}` (TTL 5m) | Đọc thường xuyên khi kiểm tra giờ mở cửa/slot; evict khi sửa chi nhánh | `backend/store-service/src/main/java/com/example/cafe/store/config/CacheConfig.java`, `BranchConfigCache.java`, `BranchService.java` |
| **Cache báo cáo tổng quan** | **Redis** | `cache::reportOverview::*` (TTL 60s) | Giảm tải truy vấn aggregate trên dashboard; evict khi có sự kiện doanh thu mới | `backend/report-service/src/main/java/com/example/cafe/report/config/CacheConfig.java`, `ReportQueryService.java`, `ReportIngestionService.java` |
| **Cache kết quả gợi ý sản phẩm** | **Redis** | `cache::rec::*` (TTL 120s) | Giảm tính toán xếp hạng lặp lại trên trang chủ | `backend/recommendation-service/src/main/java/com/example/cafe/recommendation/config/CacheConfig.java`, `RecommendationService.java` |
| **Giỏ hàng (khách đăng nhập & khách vãng lai)** | **Redis** | `cart:user:{userId}` (TTL 7d), `cart:guest:{sessionId}` (TTL 4h) | Dữ liệu tạm thời trước khi chốt đơn, đọc/ghi liên tục, có AOF chống mất khi restart | `backend/order-service/src/main/java/com/example/cafe/order/service/CartService.java` |
| **Khóa Idempotency-Key** | **Redis** | `idem:{scope}:{key}` (TTL 24h) | Chống tạo đơn / thanh toán trùng khi client retry; cần tốc độ O(1) với `SETNX` | `backend/cafe-common/src/main/java/com/cafe/common/redis/IdempotencyHelper.java`, `backend/order-service/src/main/java/com/example/cafe/order/config/AppConfig.java`, `backend/payment-service/src/main/java/com/example/cafe/payment/config/AppConfig.java` |
| **JWT Blacklist (thu hồi token khi logout/đổi mật khẩu)** | **Redis** | `jwt:blacklist:{jti}` (TTL = thời gian sống còn lại của token) | Tra cứu O(1) tại API Gateway ở mọi request, tự hết hạn khi JWT hết hạn | `backend/user-service/src/main/java/com/example/cafe/user/service/AuthService.java`, `backend/api-gateway/src/main/java/com/example/cafe/gateway/filter/JwtAuthFilter.java` |
| **API Gateway Rate Limiter (Token Bucket)** | **Redis** | Spring Cloud Gateway `RequestRateLimiter` (Lua script) | Chia sẻ hạn mức request/giây (5–40 req/s tùy route) giữa nhiều instance gateway | `backend/api-gateway/src/main/java/com/example/cafe/gateway/config/RateLimiterConfig.java`, `backend/api-gateway/src/main/resources/application.yml` |
| **SSE Fan-out Pub/Sub (Thông báo & Đơn nhóm)** | **Redis** | Channel `rt:fanout`, `group-order:fanout` | Broadcast sự kiện thời gian thực tới mọi bản sao `notification-service` / `order-service` | `backend/notification-service/src/main/java/com/example/cafe/notification/config/RedisPubSubConfig.java`, `SseHub.java`, `backend/order-service/src/main/java/com/example/cafe/order/config/GroupOrderPubSubConfig.java`, `GroupOrderSseHub.java` |
| **Khung giờ nhận món (Pickup Slots)** | **Redis** | `pickup:slot:{branchId}:{slotIso}` (TTL theo ngày) | Đếm số lượng đơn đặt theo khung giờ 15 phút bằng bộ đếm nguyên tử `INCR`/`DECR` | `backend/order-service/src/main/java/com/example/cafe/order/service/PickupSlotService.java` |
| **Xếp hạng gợi ý sản phẩm (ZSET) & Chống trùng event** | **Redis** | `rec:popular:{branchId}` (ZSET, 30d), `rec:user:{userId}` (ZSET, 90d), `rec:event:{id}` (7d) | Cấu trúc `ZSET` hỗ trợ `ZINCRBY` và `ZREVRANGE` top-N trong O(log N) | `backend/recommendation-service/src/main/java/com/example/cafe/recommendation/service/RecommendationService.java` |
| **Hồ sơ khẩu vị Quiz** | **Redis** | `quiz:profile:{userId}` (TTL 30d) | Dữ liệu sở thích nhẹ, tái tạo được khi người dùng làm lại quiz | `backend/recommendation-service/src/main/java/com/example/cafe/recommendation/service/QuizService.java` |
| **Phiên đặt đơn nhóm (Group Order)** | **Redis** | `group:{code}` (TTL 2h) | Trạng thái phòng tạm thời nhiều người cùng thêm món trước khi chủ phòng chốt đơn | `backend/order-service/src/main/java/com/example/cafe/order/service/GroupOrderService.java` |
| **Distributed Lock cho các tác vụ định kỳ** | **Redis** | `lock:order:timeout` (25s), `lock:inventory:expiring` (10m), `lock:marketing:tiers` | Đảm bảo chỉ 1 replica thực thi cron job tại một thời điểm (`SET NX PX`) | `backend/order-service/src/main/java/com/example/cafe/order/service/OrderTimeoutScheduler.java`, `backend/inventory-service/src/main/java/com/example/cafe/inventory/job/ExpiringBatchJob.java`, `backend/marketing-service/src/main/java/com/example/cafe/marketing/service/LoyaltyService.java` |
| **Thông báo người dùng & Bộ đếm ID** | **MongoDB** | DB `notification_db`: `notifications` (TTL 90d theo `expireAt`), `counters` | Document hướng sự kiện có trường `data` linh hoạt theo 8 loại sự kiện; TTL index tự dọn; partial unique index `{eventId, userId, type}` chống trùng không cần transaction | `backend/notification-service/src/main/java/com/example/cafe/notification/document/NotificationDocument.java`, `CounterDocument.java`, `MongoIndexConfig.java`, `SequenceGeneratorService.java`, `NotificationService.java` |

---

## 3. Tài liệu tham khảo chính thức

- **Spring Data Redis Reference**: https://docs.spring.io/spring-data/redis/reference/
- **Spring Framework Cache Abstraction**: https://docs.spring.io/spring-framework/reference/integration/cache.html
- **Spring Data MongoDB Reference**: https://docs.spring.io/spring-data/mongodb/reference/
- **MongoDB TTL Indexes**: https://www.mongodb.com/docs/manual/core/index-ttl/
- **MongoDB Partial Indexes**: https://www.mongodb.com/docs/manual/core/index-partial/

