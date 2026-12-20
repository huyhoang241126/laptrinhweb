# Kế hoạch triển khai Backend Microservices — Mộc Coffee (B1–B15)

**Trạng thái môi trường**: Java 21, Maven 3.10.2, Docker Engine 29.10.2 (đã xác nhận chạy tốt).
**Cấu trúc kho hiện có**: Monorepo `/home/hoangclt/Downloads/laptrinhweb` gồm `backend/` (Maven đa module, hiện đã có 9 service chạy bản nền Tầng 1 và 49 unit test xanh, không dùng Lombok), `frontend/` (React + Vite + TS đã khớp H3 và build xanh), `docs/`, `scripts/`.

---

## 1. Thứ tự tầng (APP_TIER & Compose profiles)

| Tầng | `APP_TIER` | `COMPOSE_PROFILES` | Các service hoạt động | Mục tiêu chốt |
|---|---|---|---|---|
| **Tầng 1 (Cốt lõi)** | `1` | *(trống)* | `eureka-server`, `api-gateway`, `user-service`, `store-service`, `product-service` (x2: `product-1`, `product-2`), `order-service`, `payment-service`, `notification-service`, `recommendation-service`, `report-service` + `frontend` | Dựng trọn vẹn trên máy 8 GB; qua đủ U/I/S tầng 1, `scripts/smoke.sh 1` xanh |
| **Tầng 2 (Mở rộng)** | `2` | `extended` | Tầng 1 + `inventory-service` (8817), `marketing-service` (8818) + bật giao hàng, hoàn tiền, ca tiền mặt, báo cáo tài chính, audit | `scripts/smoke.sh 2` xanh, `smoke.sh 1` không vỡ, U4–U6, U9, I5 xanh |
| **Tầng 3 (Đầy đủ)** | `3` | `full` | Tầng 2 + `hr-service` (8820) + bật đơn nhóm, đặt bàn, nhiều chi nhánh, tách bill, quiz khẩu vị, chiến dịch | `scripts/smoke.sh 3` xanh, U5, U10, I13, S9 đủ chiều xanh |

---

## 2. Thứ tự giai đoạn & module (theo B15.1)

### Giai đoạn 0 — Bộ khung dùng chung (`cafe-common`, `cafe-events`)
- Tạo `backend/cafe-common`: `ErrorCode` (đủ bảng H4), `ErrorResponse`, `ApiException`, `GlobalExceptionHandler`, `PageResponse`, `CorrelationIdFilter`, `InstanceIdFilter`, `GatewayContextFilter` (bắt buộc `X-Internal-Secret` cho mọi path trừ `/actuator/health/**`), `@Authenticated`/`@RequireRole`/`@RequirePerm` + interceptor, `FeignConfig` (forward `X-Correlation-Id`/`X-User-*`, gắn `X-Internal-Secret`, error decoder giữ nguyên `ErrorCode`), `IdempotencyHelper` (Redis `SET NX` + SHA-256), Jackson (`+07:00`, giữ `null`), `Clock`, `CacheErrorHandler` fail-open, `DemoConsumerAdminController` (khi `DEMO_ENDPOINTS=true`).
- Tạo `backend/cafe-events`: `EventEnvelope<T>`, hằng số 10 topic (+ `.DLT`) theo B9, các Java `record` payload.
- Cập nhật `backend/pom.xml` (BOM Spring Boot 3.3.5, Spring Cloud 2023.0.3, Resilience4j, `logstash-logback-encoder`, JaCoCo, Testcontainers, WireMock), `.dockerignore`, `.gitignore`.
- **Xong khi**: `cd backend && mvn -B verify` xanh.

### Giai đoạn 1 — Hạ tầng, Eureka, Gateway & Định danh
- Tạo `deploy/Dockerfile.service` (multi-stage, user `app` non-root, có `curl`), `deploy/mysql/init.sh` + `deploy/mysql/init.sql` (11 schema + 12 user, gồm `report_migrator` và `report_app`), `deploy/kafka/create-topics.sh` (10 topic 3 partitions + 10 `.DLT` 1 partition), `deploy/nginx/` (fallback khi không gắn frontend), `docker-compose.yml` (3 profile), `.env.example`, `scripts/init-env.sh`, `scripts/up.sh`.
- Chuẩn hoá `eureka-server` (8761, tắt self-preservation ở profile `docker`).
- Chuẩn hoá `api-gateway` (8900): route đủ 11 nhóm H6 (đặc thù trước, chung sau), `GET /api/system/features` gom metadata `features` từ Eureka của đủ 13 service, kiểm JWT (chỉ HS256, lệch ≤ 5s, kiểm `jwt:bl:{jti}` và `guest:session:{sessionId}`, fail-open tăng `gateway_redis_failopen`), rate limit 6 nhóm B10.3, fallback `503 FEATURE_UNAVAILABLE` / `SERVICE_UNAVAILABLE`, `RouteCoverageTest`.
- Chuẩn hoá `user-service` (8811): chuyển sang `cafe-common`/`cafe-events`, khoá đăng nhập sai 5 lần (`login:fail:*`/`login:lock:*`), `rolePerms` Spring Cache, `approval:{code}` bằng `GETDEL`, phát `user.events` và `audit.events`, kiểm `JWT_SECRET ≥ 32 byte` lúc khởi động (U11), không log mật khẩu/token.
- **Xong khi**: `scripts/up.sh 1` lên healthy; test JWT/auth (I8) xanh.

### Giai đoạn 2 — Cửa hàng & Thực đơn (`store-service`, `product-service`)
- Chuẩn hoá `store-service` (8815): `cafe-common`/`cafe-events`, `branchConfig` cache 10p, `POST /internal/tables/session` ghi `guest:session:{sessionId}` (TTL 4h) & xoá khi `release`, `move`/`merge` gọi `order-service /internal/orders/tables/reassign` có hoàn tác, `table-summaries`, `pickup-load`, phát `table.events` & `audit.events`.
- Chuẩn hoá `product-service` (8810, chạy 2 bản `product-1`/`product-2`): `cafe-common`/`cafe-events`, seed ≥ 5 danh mục & ≥ 20 món (gồm ví dụ H5.2), `menu` & `product` Spring Cache + evict khi đổi, `/internal/products/resolve` & `/internal/products/summaries` đúng record B5.11, phát `menu.events` & `audit.events`.
- **Xong khi**: I11 (cache & TTL) xanh; `scripts/load-test.sh` (S2) chạy đạt.

### Giai đoạn 3 — Đặt hàng & Thanh toán (`order-service`, `payment-service`)
- Chuẩn hoá `order-service` (8813): `cafe-common`/`cafe-events`, bảng `outbox_event` + relay `@Scheduled(fixedDelay=500)` dùng `SKIP LOCKED`, `order_status_history`, luồng tạo đơn 10 bước B5.6 (Lua giữ slot khung giờ, idempotency, bù trừ khi lỗi), khoá Redis `lock:order:autocancel`, Resilience4j + fallback B11.3, tiêu thụ `payment.events` (idempotent theo `processed_event`, so `version`).
- Chuẩn hoá `payment-service` (8816): `cafe-common`/`cafe-events`, bảng `outbox_event`, `ewallet_session`, thêm luồng ví điện tử giả lập (`/ewallet`, `/ewallet/callback` kiểm HMAC-SHA256 thời gian cố định, `/mock/ewallet/{id}/complete`, `/mock/vietqr/{id}/simulate` chỉ bật khi `PAYMENT_MOCK_ENABLED=true`), đẩy đồng bộ `payment-status` kèm `version` + phát `payment.events`.
- **Xong khi**: U1–U4, I1–I3 xanh; đặt đơn tới `COMPLETED` + hoá đơn hoạt động.

### Giai đoạn 4 — Realtime, Gợi ý & Báo cáo (`notification-service`, `recommendation-service`, `report-service`)
- Chuẩn hoá `notification-service` (8814): `cafe-common`/`cafe-events`, consumer idempotent (`processed_event`) + retry 1s/2s/4s → `.DLT`, Redis pub/sub `rt:fanout` hỗ trợ nhiều bản sao, gọi `/internal/orders/{id}/kds-ticket` & `/internal/users/by-permission` (cache 60s), `X-Accel-Buffering: no`.
- Hoàn thiện `recommendation-service` (8812): Redis ZSET `reco:popular:{yyyyMMdd}` & `reco:user:{userId}`, nghe `order.events`, gọi `product-service /internal/products/summaries` fallback danh sách rỗng, cache `popular` 60s. Gateway đổi route `/api/recommendations/**` sang `recommendation-service`.
- Tạo mới `report-service` (8819, `report_db`): Flyway với `report_migrator` + callback cấp quyền `report_app` (`audit_log` chỉ `SELECT, INSERT`), bảng `fact_order`, `fact_order_item`, `fact_payment`, `audit_log`, consumer idempotent đọc từ `earliest`, `POST /internal/reports/rebuild`, cache `reportOverview` 30s, API H6.10 tầng 1 (`overview`, `revenue/daily`, `revenue/hourly`, `products`, `export` CSV UTF-8 BOM).
- **Xong khi**: I7 (cô lập DB + `report_app` bị từ chối UPDATE `audit_log`), I10 (SSE), S4 (pause/resume consumer) xanh.

### Giai đoạn 5 — Chốt Tầng 1
- Hoàn thiện logging JSON (`logstash-logback-encoder` profile `docker`), Resilience4j đủ bảng B11.3, `ErrorCodeCoverageTest`, ma trận phân quyền `endpoints.csv` (I9), container `frontend` cổng 8080, toàn bộ script (`smoke.sh`, `load-test.sh`, `kill-test.sh`, `rate-limit-test.sh`).
- Chạy đủ kiểm thử U, I, S tầng 1, lưu đầu ra thật vào `docs/evidence/`.

### Giai đoạn 6 — Tầng 2 (`APP_TIER=2`, profile `extended`)
- Tạo mới `inventory-service` (8817, `inventory_db`): nguyên liệu, lô FEFO, nhà cung cấp, phiếu nhập, BOM + `option_adjustment`, kiểm kho, hao hụt, cảnh báo, `consumed_order` chống trừ kho 2 lần, phát `inventory.events`.
- Tạo mới `marketing-service` (8818, `marketing_db`): điểm + `points_ledger` idempotent, hạng thành viên + job 02:00, voucher + `/internal/promotions/preview|reserve|commit|release`, đổi thưởng, đánh giá + ảnh (kiểm magic bytes, volume `/data/review-photos`), `review_case`.
- Mở rộng service tầng 1 sau cờ `APP_TIER >= 2`: `payment-service` (hoàn tiền, ca tiền mặt), `order-service` (kênh `DELIVERY`, huỷ đơn đã PAID + `approvalCode`, nghe `REFUND_PROCESSED`), `store-service` (`/delivery-quote`), `product-service` (`option.stock_unavailable`), `report-service` (`fact_cogs`, `REPORT_FINANCE`, `audit_log`, `retention`), `notification-service` (consumer tầng 2).
- **Xong khi**: `smoke.sh 2` & `smoke.sh 1` xanh; U4–U6, U9, I5, S9 (1↔2) xanh.

### Giai đoạn 7 — Tầng 3 (`APP_TIER=3`, profile `full`)
- Tạo mới `hr-service` (8820, `hr_db`): `staff_profile` đồng bộ từ `user-service`, lịch làm, đổi ca, chấm công, bảng lương (`finalize` khoá dòng).
- Mở rộng sau cờ `APP_TIER >= 3`: `order-service` (đơn nhóm Redis + SSE `rt:group`), `store-service` (đặt bàn `RESERVED` trước 30p, đa chi nhánh), `payment-service` (tách bill theo largest remainder), `recommendation-service` (quiz khẩu vị + `recommendation_db`), `marketing-service` (chiến dịch & phân khúc), `report-service` (lọc `branchId`).
- **Xong khi**: `smoke.sh 3`, `smoke.sh 1` xanh; U5, U10, I13, S9 (1↔2↔3) xanh.

### Giai đoạn 8 — Tài liệu, Báo cáo & Trình diễn
- Hoàn thiện `README.md`, `docs/architecture.md`, `docs/evidence.md` (đủ 16 hàng), `docs/report.md`, `docs/demo-script.md`, `docs/defense-qa.md`, `docs/cloud.md` (ghi rõ đã thử hay chưa).

---

## 3. Các rủi ro thấy trước & hướng giảm thiểu

1. **Xung đột tên khoá Redis & đường dẫn `/internal/**` giữa bản nền cũ và B5–B8**:
   - Bản nền hiện tại dùng `auth:blacklist:{jti}`, `session:closed:{sessionId}`, `approval:code:{code}`, `/internal/products/price-check`. B8 & B5.11 quy định `jwt:bl:{jti}`, `guest:session:{sessionId}`, `approval:{code}`, `/internal/products/resolve`.
   - *Giảm thiểu*: Chuẩn hoá dứt điểm theo B5.11 & B8 ngay ở Giai đoạn 1–3, không để tồn tại song song 2 chuẩn.
2. **Tài nguyên RAM trên máy 8 GB khi chạy 10–13 container + MySQL + Redis + Kafka**:
   - *Giảm thiểu*: Áp đặt đúng giới hạn B12.5 (`mem_limit: 512m`, `-Xmx256m` cho service; MySQL 768m với `--performance-schema=OFF --innodb-buffer-pool-size=128M`; Kafka 768m `-Xmx384m`; Redis 300m) và tách profile `extended`/`full`.
3. **Thứ tự sự kiện Kafka không đảm bảo giữa nhiều topic (ví dụ `PAYMENT_COMPLETED` đến `report-service` trước `ORDER_CREATED`)**:
   - *Giảm thiểu*: Upsert theo `orderId` + so sánh phiên bản/thời điểm, idempotent qua `processed_event(event_id, consumer)`.
4. **Hợp đồng chung (H) có vài điểm nhỏ khác chi tiết trong Prompt Backend (B)**:
   - *Giảm thiểu*: Ghi nhận đầy đủ tại `docs/contract-issues.md` và luôn ưu tiên Hợp đồng chung (H) để Frontend không phải sửa.

---

## 4. Tiến độ cập nhật
- **Đã xong**:
  - Kế hoạch [docs/plan.md](plan.md) và danh sách điểm cần làm rõ [docs/contract-issues.md](contract-issues.md).
  - **Giai đoạn 0 (Bộ khung)**: [backend/pom.xml](../backend/pom.xml), [.dockerignore](../.dockerignore), `cafe-events` (2/2 test pass), `cafe-common` (6/6 test pass).
  - **Giai đoạn 1 (Hạ tầng & Định danh)**: `deploy/Dockerfile.service`, `deploy/mysql/init.sh` + `init.sql` (11 schema + 12 user), `deploy/kafka/create-topics.sh` (10 topic + 10 `.DLT`), `deploy/nginx/`, `frontend/Dockerfile` + `nginx.conf`, `docker-compose.yml` (3 profile), `docker-compose.debug.yml`, `.env.example`, `scripts/init-env.sh`, `scripts/up.sh`, chuẩn hoá `eureka-server` + `api-gateway` (20/20 test pass) và `user-service` (17/17 test pass).
  - **Giai đoạn 2 (Cửa hàng & Thực đơn)**: chuẩn hoá `store-service` (14/14 test pass gồm U4 Haversine/phí giao, `guest:session:*`, Spring Cache `branchConfig`, 12 bàn, `table.events`/`audit.events`) và `product-service` (15/15 test pass, Spring Cache `menu`/`product`, `/internal/products/resolve`/`summaries`/`query`, 5 danh mục & 22 món gồm ví dụ H5.2, `menu.events`/`audit.events`).
  - **Giai đoạn 3 (Đặt hàng & Thanh toán)**: chuẩn hoá `order-service` (16/16 test pass gồm U1 đủ 11 lý do voucher + ví dụ `115.400`, U3 máy trạng thái, U7 ngày `+07:00`, outbox `SKIP LOCKED`, Lua giữ slot `pickup:slot:*`, `/internal/products/resolve`, consumer `payment.events` + `.DLT`) và `payment-service` (13/13 test pass gồm U2 VietQR/CRC16 `29B1`, ví điện tử HMAC-SHA256, U7 số hoá đơn `+07:00`, outbox `SKIP LOCKED`).
  - **Giai đoạn 4 (Realtime, Gợi ý & Báo cáo)**: chuẩn hoá `notification-service` (15/15 test pass, SSE + Redis `rt:fanout`, `processed_event`, `.DLT`, `permHolders` cache, demo `pause`/`resume`/`dlt`), `recommendation-service` (10/10 test pass, Redis ZSET `reco:popular:*`/`reco:user:*`, fallback `[]`), và tạo mới `report-service` (3/3 test pass, Flyway 2 tài khoản `report_migrator`/`report_app`, `audit_log` chỉ `SELECT, INSERT`, API H6.10 tầng 1, CSV UTF-8 BOM).
  - **Giai đoạn 5 (Chốt Tầng 1)**: Hoàn thiện `scripts/smoke.sh`, `scripts/load-test.sh`, `scripts/kill-test.sh`, `scripts/rate-limit-test.sh`; dựng trọn vẹn 15/15 container Tầng 1 `healthy` qua Docker Compose; đạt `smoke.sh 1` (9/9 PASS), S2 (`load-test.sh` 50/50 + failover + 20/20), S3 (`kill-test.sh` 503 → hồi phục `HD-261220-0002`), S6 (`rate-limit-test.sh` 26/30 `429`), I7 (cô lập DB & `report_app` bị từ chối `UPDATE audit_log`), non-root `uid=999(app)`, frontend cổng 8080 `HTTP 200`. Bằng chứng thật lưu tại `docs/evidence/`.
  - **Giai đoạn 8 (Tài liệu, Báo cáo & Bảo vệ)**: Hoàn thiện đủ bộ tài liệu B14.1 (`README.md`, `docs/architecture.md`, `docs/evidence.md` đủ 16 hàng, `docs/contract-issues.md`, `docs/report.md`, `docs/demo-script.md`, `docs/defense-qa.md`, `docs/cloud.md`).
- **Tạm hoãn (theo lựa chọn người dùng)**: **Giai đoạn 6 (Tầng 2)** (`inventory-service`, `marketing-service`, mở rộng giao hàng/hoàn tiền/ca/tài chính/audit) và **Giai đoạn 7 (Tầng 3)** (`hr-service`, đơn nhóm, đặt bàn, đa chi nhánh, tách bill, quiz, chiến dịch). Mọi endpoint tầng 2/3 hiện trả `503 FEATURE_UNAVAILABLE` nhất quán với `GET /api/system/features`.

