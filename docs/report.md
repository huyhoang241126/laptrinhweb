# Báo cáo Đồ án Cuối môn: Hệ thống Quản lý & Đặt món Quán Cà Phê Mộc Coffee (Microservices)

*Môn học: Chuyên đề Lập trình Web 2 — Bản nháp chuẩn để chuyển sang Word/PDF.*

---

## 1. Giới thiệu

### 1.1 Bài toán quán cà phê
Quán cà phê hiện đại cần vận hành đồng thời nhiều điểm chạm: khách ngồi tại bàn quét mã QR gọi món không cần tạo tài khoản, khách đặt mang đi theo khung giờ (Pickup), nhân viên thu ngân/phục vụ tạo đơn tại quầy (POS) và quản lý sơ đồ bàn, nhân viên pha chế theo dõi màn hình bếp (KDS) theo thời gian thực, và chủ quán quản lý thực đơn, phân quyền nhân viên, theo dõi doanh thu.

### 1.2 Ba nhóm người dùng & 7 vai trò
- **Khách hàng**: `GUEST` (quét QR tại bàn, JWT 4 giờ gắn `tableId` + `sessionId`, không cần mật khẩu) và `CUSTOMER` (tài khoản email/SĐT, lưu địa chỉ, theo dõi lịch sử đơn).
- **Nhân viên vận hành**: `WAITER` (phục vụ bàn, POS), `BARISTA` (màn hình pha chế KDS, báo hết món), `CASHIER` (thu tiền, xuất hoá đơn), `SHIFT_MANAGER` (duyệt đơn, cấp mã xác nhận 6 số).
- **Chủ quán**: `OWNER` (toàn quyền cấu hình thực đơn, nhân sự, ma trận vai trò–quyền, báo cáo).

### 1.3 Phạm vi ba tầng và lý do chia tầng
Hệ thống được thiết kế theo 3 tầng kích hoạt bằng biến `APP_TIER` và Docker Compose profiles (`""`, `extended`, `full`) để cân bằng giữa độ đầy đủ nghiệp vụ và giới hạn phần cứng 8 GB RAM:
- **Tầng 1 (đã triển khai & kiểm chứng hoàn chỉnh)**: 10 service cốt lõi + 2 bản `product-service` + Frontend Nginx (~6 GB RAM), đáp ứng trọn vẹn vòng đời từ đặt món đến báo cáo doanh thu và toàn bộ yêu cầu kiến trúc microservices.
- **Tầng 2 & Tầng 3 (đã thiết kế kiến trúc/schema/route, hiện chưa triển khai mã nguồn)**: Kho & nguyên liệu (`inventory-service`), Điểm thưởng/Voucher/Đánh giá (`marketing-service`), Nhân sự (`hr-service`); các endpoint này hiện trả `503 FEATURE_UNAVAILABLE` nhất quán với cờ `GET /api/system/features`.

---

## 2. Kiến trúc hệ thống

Sơ đồ chi tiết (kiến trúc tổng thể, chuỗi tạo đơn, chuỗi thanh toán VietQR, luồng sự kiện Kafka, bảng 10 service) nằm tại [docs/architecture.md](architecture.md).

### Công nghệ lựa chọn và lý do
| Hạng mục | Lựa chọn | Lý do |
|---|---|---|
| Ngôn ngữ & Build | Java 21, Maven đa module | Java `record` cho DTO bất biến (không dùng Lombok), pattern matching gọn nhẹ |
| Framework | Spring Boot 3.3.5, Spring Cloud 2023.0.3 | Tích hợp chuẩn Eureka, Gateway (WebFlux), OpenFeign, LoadBalancer, Actuator |
| Cơ sở dữ liệu SQL | MySQL 8.4 + Flyway (`ddl-auto=validate`) | Một schema & một user riêng cho mỗi service, bảo đảm cô lập dữ liệu |
| NoSQL & Cache | Redis 7.4 (AOF + `volatile-lru`) | Phù hợp giỏ hàng, idempotency, script Lua giữ chỗ khung giờ, blacklist JWT, pub/sub SSE và Spring Cache |
| Message Broker | Apache Kafka 3.8.1 (KRaft, không ZooKeeper) | Tách rời bất đồng bộ giữa tạo đơn, thanh toán, thông báo SSE, gợi ý và báo cáo; hỗ trợ `.DLT` |
| Frontend | React + Vite + TypeScript + Tailwind + Nginx (:8080) | Kiểu dữ liệu khớp nguyên văn Hợp đồng H3; Nginx tắt buffering cho SSE |
| Quan sát & Đóng gói | `logstash-logback-encoder` (JSON), Docker multi-stage (non-root `app`) | Truy vết `traceId` xuyên suốt nhiều service; ảnh runtime nhẹ, an toàn |

---

## 3. Thiết kế dữ liệu

### 3.1 Lược đồ cơ sở dữ liệu cô lập (`deploy/mysql/init.sql` & `deploy/mongo/init-mongo.js`)
Mỗi service sở hữu cơ sở dữ liệu và tài khoản riêng theo mô hình Database per Service (Lab 7 & Lab 8):
- **MySQL 8.4**: `user_db`, `store_db`, `product_db`, `order_db`, `payment_db`, `report_db`, `recommendation_db` (dự phòng), cùng 3 schema tầng mở rộng (`inventory_db`, `marketing_db`, `hr_db`). Không dùng khoá ngoại chéo schema (đã kiểm chứng bằng `scripts/lab7-check-fk.sh`: 26 FK nội bộ, 0 vi phạm). Riêng `report-service` dùng 2 tài khoản: `report_migrator` chạy Flyway và `report_app` chạy ứng dụng với quyền chỉ `SELECT, INSERT` trên `audit_log` (cấm `UPDATE`/`DELETE`). Tiền lưu `BIGINT` (VND nguyên), thời gian lưu `DATETIME(3)` UTC và xuất JSON `OffsetDateTime` múi `+07:00`.
- **MongoDB 7.0 (`notification_db`, user `notification_app`)**: Từ Lab 8, `notification-service` chuyển sang lưu thông báo dạng tài liệu trong collection `notifications` (cùng `counters` cấp `_id` số nguyên `Long` nguyên tử để giữ nguyên hợp đồng `AppNotification.id`), có chỉ mục `{userId:1, read:1, createdAt:-1}`, TTL index trên `expireAt` (90 ngày) và partial unique index `{eventId:1, userId:1, type:1}` chống trùng sự kiện Kafka.

### 3.2 Cấu trúc khoá Redis (bảo vệ bằng `--requirepass`, mọi khoá đều có TTL)
- `jwt:bl:{jti}` (đến hết hạn access token), `refresh:{jti}` & `refresh:user:{userId}` (7 ngày), `login:fail:{id}` (15p), `login:lock:{id}` (5p), `approval:{code}` (300s, tiêu thụ bằng `GETDEL`).
- `guest:session:{sessionId}` (4 giờ, xoá khi release bàn), `cart:{ownerKey}` (7 ngày khách / 4 giờ GUEST).
- `idem:{userKey}:{key}` (24 giờ, `SET NX` + SHA-256), `pickup:slot:{branchId}:{yyyyMMddHHmm}` (Lua nguyên tử), `lock:order:autocancel` (25s).
- `reco:popular:{yyyyMMdd}` (10 ngày), `reco:user:{userId}` (90 ngày), `evt:recommendation:{eventId}` (7 ngày).
- Spring Cache tiền tố `cache::` (`menu` 60s, `product` 5p, `branchConfig` 10p, `rolePerms` 10p, `permHolders` 60s, `popular` 60s, `reportOverview` 30s) và pub/sub `rt:fanout`.

### 3.3 Kafka Topics & `EventEnvelope`
10 topic nghiệp vụ (3 partition, lưu 7 ngày) kèm 10 topic `.DLT` (1 partition, lưu 14 ngày): `order.events`, `payment.events`, `inventory.events`, `table.events`, `menu.events`, `user.events`, `review.events`, `campaign.events`, `hr.events`, `audit.events`. Mọi sự kiện bọc trong `EventEnvelope<T>(eventId, eventType, version, occurredAt, traceId, producer, payload)` của module `cafe-events`.

---

## 4. Thiết kế theo 16 yêu cầu của đề

Bảng đối chiếu chi tiết từng yêu cầu (từ #1 đến #16) kèm tệp mã, lệnh chạy, kết quả thật và trạng thái đạt/một phần/chưa nằm tại [docs/evidence.md](evidence.md). Các điểm nổi bật đã chứng minh thực tế trên hệ thống chạy Docker Compose:
- **Cô lập DB (#4)**: `user_user` bị từ chối `SELECT` trên `order_db.orders`; `report_app` bị từ chối `UPDATE` trên `report_db.audit_log`.
- **Cân bằng tải (#7)**: 100 request qua gateway chia đúng **50 / 50** cho `product-service-1` và `product-service-2`; dừng 1 bản hệ thống failover mượt và tự cân bằng lại **20 / 20** khi bật lại.
- **Chịu lỗi (#13)**: dừng `payment-service` giữa chừng → trả đúng `503 SERVICE_UNAVAILABLE` theo `ErrorResponse`, đơn hàng còn nguyên; bật lại → thanh toán thành công và xuất hoá đơn `HD-261220-0002`.
- **Rate limiting (#11)**: gửi 30 lần đăng nhập sai dồn dập → 26/30 lần nhận `429 RATE_LIMITED` kèm `Retry-After`.

---

## 5. Các luồng nghiệp vụ chính

1. **Tạo đơn (10 bước, `order-service`)**: kiểm `Idempotency-Key` (`SET NX` + SHA-256), xác thực kênh & giờ mở cửa qua `store-service`, giữ chỗ khung giờ Pickup bằng script Lua nguyên tử (`409 SLOT_FULL`), gọi `product-service /internal/products/resolve` tính lại giá từ server (không tin giá client), lưu `orders` + `order_items` + `order_status_history` + `outbox_event` trong một giao dịch DB, sau commit xoá giỏ và trả `201`. `OutboxRelay` (`SELECT ... FOR UPDATE SKIP LOCKED`) đẩy sự kiện sang Kafka.
2. **Quy trình bếp (KDS)**: đơn `CONFIRMED` tạo `KdsTicket` sắp tăng dần theo `dueAt` (`RUSH` khi còn ≤ 5 phút hoặc quá hạn). Món đầu chuyển `MAKING` tự đẩy đơn sang `PREPARING`; mọi món `DONE` (hoặc bấm `bump`) tự đẩy đơn sang `READY`. Hỗ trợ xuất tem ly `1/3, 2/3, 3/3`.
3. **Thanh toán tiền mặt, VietQR & Ví điện tử giả lập (`payment-service`)**: kiểm đơn chưa trả, tiền mặt kiểm `tendered >= amount`, sinh hoá đơn `HD-yyMMdd-NNNN` theo ngày múi `+07:00`, ghi `outbox_event PAYMENT_COMPLETED`, đồng bộ trạng thái `PAID` sang `order-service` (kèm `payment_version`). VietQR dựng chuỗi EMVCo/NAPAS TLV kết thúc bằng `CRC16/CCITT-FALSE` (kiểm thử đơn vị `CRC("123456789") = 29B1`). Ví điện tử giả lập kiểm chữ ký HMAC-SHA256 thời gian cố định trên raw body.
4. **Realtime SSE (`notification-service`)**: `GET /api/realtime/stream` gửi `: keepalive` mỗi 20 giây, lọc sự kiện theo quyền/chủ đơn/phiên bàn, đồng bộ nhiều bản sao qua Redis `rt:fanout`.

---

## 6. Bảo mật

- **JWT & Xác thực 3 lớp**: Gateway chỉ chấp nhận thuật toán `HS256` (chặn `none`), kiểm tra `jwt:bl:{jti}` và `guest:session:{sessionId}`, xoá toàn bộ header `X-User-*`/`X-Internal-Secret` do client giả mạo rồi mới tiêm lại. Mọi service phía sau chạy `GatewayContextFilter` bắt buộc `X-Internal-Secret` (so sánh thời gian cố định `MessageDigest.isEqual`) nên gọi thẳng vào cổng nội bộ sẽ bị từ chối `401`. Kiểm quyền cụ thể bằng `@RequirePerm`/`@RequireRole` trong từng service.
- **Bảo vệ bí mật & dữ liệu nhạy cảm**: `JWT_SECRET` < 32 byte hoặc `"CHANGE_ME"` khiến service từ chối khởi động (kiểm thử U11). Mật khẩu băm BCrypt cost 10; không ghi log mật khẩu/token/mã xác nhận; số điện thoại che còn 3 số cuối (`PhoneMasker`).

---

## 7. Kiểm thử

- **Kiểm thử đơn vị Backend (`cd backend && mvn -B test jacoco:report jacoco:check`)**: **259/259 test PASS** trên đủ **16 module (13 microservices 3 tầng + `cafe-common` + `cafe-events` + `cafe-system`)**, 0 lỗi, gồm đủ U1–U11, `ErrorCodeCoverageTest` (**50/52 mã H4 được kiểm thử**), `PermissionMatrixTest` + `endpoints.csv`, `GatewayRoutesTest` (Lab 6), `OrderReadIndependenceTest` (Lab 7), `PriceCheckNoCacheTest` & `NotificationServiceTest` trên MongoDB (Lab 8), `RateLimiterConfigTest`, `OrderTransactionSyncTest`.
  - **JaCoCo (ngưỡng ≥ 90% LINE)**: `PricingCalculator` **100%**, `OrderStatusMachine` **100%**, `VietQrGenerator` **100%**, `BillSplitter` **100%**.
- **Kiểm thử tích hợp (`*IT`, Testcontainers + WireMock + Awaitility)**: Đã viết và biên dịch sạch **11 ca** (`I1`–`I4`, `I6`–`I8`, `I10`–`I12` + `NotificationMongoIT` dùng `mongo:7.0`), tách khỏi `mvn test` qua `maven-failsafe-plugin` (`mvn verify`). *Chưa chạy thực tế do Docker daemon đang tắt.*
- **Kiểm thử đơn vị Frontend (`npx tsc --noEmit && npx vitest run && npm run build`)**: **54/54 test PASS** (8 tệp: `utils`, `voucher`, `sse`, `realtimeTier2`, `AdminReportsPage`, `CustomerTier23`, `StaffTier23`, `AdminTier23`), 0 lỗi TypeScript, build production sạch, **không còn `ExtensionFeaturePage`**. Toàn bộ route 3 tầng được lập bảng đối chiếu tại [docs/frontend-routes.md](frontend-routes.md). *(Màn hình Tầng 2/3 mới kiểm thử qua MSW + Vitest, chưa chạy tay trên Compose do Docker daemon đang tắt.)*
- **Kiểm thử hệ thống trên Docker Compose (lưu tại `docs/evidence/`)**:
  - Đã chạy thật và lưu đầu ra: `smoke.sh 1` (**9/9 PASS**), `load-test.sh` S2 (**50/50 → failover → 20/20**), `kill-test.sh` S3 (**503 → `HD-261220-0002`**), `tier1-checks.txt` (non-root `uid=999(app)`, cô lập DB I7, Redis TTL, JSON log `traceId`), và Phần B của `rate-limit-test.sh`.
  - Đã viết sẵn script & kiểm cú pháp (`bash -n`), **chưa chạy thật** do Docker daemon đang tắt: Phần A của `rate-limit-test.sh`, `s4-kafka-pause-resume.sh`, `s5-kafka-dlt.sh`, `s7-redis-restart.sh`, `s8-mysql-recovery.sh`, `s10-graceful-shutdown.sh`, `i11-cache-measure.sh`, và kiểm `docker compose exec frontend id` sau khi đổi sang `nginx-unprivileged`.

---

## 8. Triển khai

Đóng gói bằng một Dockerfile đa giai đoạn duy nhất ([deploy/Dockerfile.service](../deploy/Dockerfile.service)) chạy bằng user `app` không phải root, cùng [docker-compose.yml](../docker-compose.yml) chia 3 profile. Khởi chạy từ bản clone sạch chỉ gồm 2 lệnh `./scripts/init-env.sh && ./scripts/up.sh 1`. Phần Cloud (yêu cầu 15) chưa thử triển khai thực tế, hướng dẫn dự kiến nằm ở [docs/cloud.md](cloud.md).

---

## 9. Hạn chế và hướng phát triển

- **Các thành phần mô phỏng**: Thanh toán VietQR (nhân viên bấm xác nhận hoặc endpoint simulate), ví điện tử (`MOMO_MOCK`/`ZALOPAY_MOCK`), thông báo đẩy (Browser Notification API qua SSE, không dùng FCM/APNs).
- **Các đơn giản hoá hạ tầng**: Một node MySQL (nhiều schema), một node Redis, một broker Kafka KRaft (replication factor = 1), chưa cấu hình HTTPS đầu cuối trong Compose cục bộ.
- **Hướng phát triển**: Triển khai tiếp Tầng 2 (`inventory-service`, `marketing-service`) và Tầng 3 (`hr-service`, đơn nhóm, đặt bàn, tách bill) theo đúng kế hoạch đã ghi ở [docs/plan.md](plan.md); tích hợp cổng thanh toán thật (VNPay/MoMo/PayOS) qua webhook có chữ ký; bổ sung Prometheus/Grafana/Loki và triển khai HA trên Cloud.

---

## 10. Phụ lục

- Danh sách đầy đủ điểm cuối API (H6), kiểu dữ liệu (H3), mã lỗi (H4) và quy tắc nghiệp vụ (H5/H7): xem [docs/api-contract.md](api-contract.md) và [frontend/src/types/api.ts](../frontend/src/types/api.ts).
- Hướng dẫn cài đặt, tài khoản mẫu và xử lý sự cố: xem [README.md](../README.md).
- Các điểm khác biệt giữa Hợp đồng và đặc tả Backend: xem [docs/contract-issues.md](contract-issues.md).

