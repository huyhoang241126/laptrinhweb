# Báo cáo Lab 7 — Database per Service

Họ và tên: ___ · MSSV: ___

> **Ghi chú phạm vi:** **Mục 5 (nâng cao — Saga tồn kho `product_stock`): Không làm phần nâng cao** theo cấu hình đề bài (`Làm phần nâng cao (mục 5): KHÔNG`).

---

## 1. Kiến trúc dữ liệu & Luồng dữ liệu

Tài liệu chi tiết toàn bộ bảng sở hữu dữ liệu, sơ đồ ER từng service và sơ đồ luồng đồng bộ/bất đồng bộ được lưu tại [docs/lab7/data-ownership.md](../lab7/data-ownership.md).

### 1.1. Tóm tắt phân quyền sở hữu dữ liệu (Database per Service)

| Service | Schema / DB | DB User | Bảng / Collection chính | Cột ID tham chiếu chéo (không FK) | Cột Snapshot |
|---|---|---|---|---|---|
| `user-service` | `user_db` (MySQL) | `user_user` | `users`, `permissions`, `role_permissions`, `addresses` | `branch_id` | — |
| `store-service` | `store_db` (MySQL) | `store_user` | `branches`, `dining_tables`, `reservation` | `customer_id`, `open_order_ids_json` | `customer_name`, `phone` |
| `product-service` | `product_db` (MySQL) | `product_user` | `categories`, `products`, `option_groups`, `options`, `product_option_groups`, `processed_event` | — | — |
| `order-service` | `order_db` (MySQL) | `order_user` | `orders`, `order_items`, `order_code_seq`, `order_status_history`, `outbox_event`, `processed_event` | `branch_id`, `customer_id`, `table_id`, `created_by_id`, `product_id`, `actor_id` | `customer_name`, `customer_phone`, `table_name`, `created_by_name`, `delivery_*`, `product_name`, `unit_price`, `line_total`, `chosen_json` |
| `payment-service` | `payment_db` (MySQL) | `payment_user` | `payments`, `invoice_seq`, `ewallet_session`, `cash_shift`, `refund`, `bill`, `bill_item`, `outbox_event`, `processed_event` | `order_id`, `cashier_id`, `branch_id`, `requested_by_id`, `decided_by_id`, `order_item_id` | `cashier_name`, `order_code`, `requested_by_name`, `decided_by_name` |
| `notification-service` | `notification_db` (MongoDB trong Docker; MySQL được khởi tạo sẵn trong `init.sql`) | `notification_app` / `notification_user` | `notifications`, `processed_event` | `user_id` | `title`, `body`, `link` |
| `report-service` | `report_db` (MySQL) | `report_migrator` (DDL) & `report_app` (DML tối thiểu) | `fact_order`, `fact_order_item`, `fact_payment`, `fact_cogs`, `audit_log`, `processed_event` | `order_id`, `branch_id`, `customer_id`, `product_id`, `payment_id`, `actor_id`, `entity_id` | `order_code`, `product_name`, `actor_name`, `actor_role` |
| `recommendation-service` | Redis (chưa có datasource/Flyway; `recommendation_db` cấp phát sẵn cho Tier 3 quiz) | `recommendation_user` | Redis keys (trending, co-occurrence) | `productId`, `userId` | — |
| Tier 2/3 (`inventory`, `marketing`, `hr`) | `inventory_db`, `marketing_db`, `hr_db` | `inventory_user`, `marketing_user`, `hr_user` | 15 bảng kho, 15 bảng marketing, 7 bảng nhân sự | `product_id`, `order_id`, `user_id` | `customer_name`, `user_name`, `staff_profile.*` |

### 1.2. Sơ đồ tổng quan `order_db` và luồng dữ liệu chính

```mermaid
erDiagram
    orders {
        BIGINT id PK
        VARCHAR code UK
        BIGINT branch_id "id tham chiếu, không có khoá ngoại"
        BIGINT customer_id "id tham chiếu, không có khoá ngoại"
        VARCHAR customer_name "snapshot từ user-service"
        VARCHAR customer_phone "snapshot từ user-service"
        BIGINT table_id "id tham chiếu, không có khoá ngoại"
        VARCHAR table_name "snapshot từ store-service"
        BIGINT subtotal
        BIGINT total
    }
    order_items {
        BIGINT id PK
        BIGINT order_id FK
        BIGINT product_id "id tham chiếu, không có khoá ngoại"
        VARCHAR product_name "snapshot từ product-service"
        INT quantity
        BIGINT unit_price "snapshot từ product-service"
        BIGINT line_total "snapshot = unit_price * quantity"
        TEXT chosen_json "snapshot tuỳ chọn"
    }
    orders ||--o{ order_items : "fk_order_items_order"
```

```mermaid
flowchart LR
    OS["order-service\n(order_db)"]
    PS["product-service\n(product_db)"]
    US["user-service\n(user_db)"]
    SS["store-service\n(store_db)"]
    PYS["payment-service\n(payment_db)"]
    RS["report-service\n(report_db)"]
    NS["notification-service\n(notification_db)"]
    K[["Kafka Topics\n(order.events, payment.events, audit.events, ...)"]]

    OS -->|"Feign POST /internal/products/resolve"| PS
    OS -->|"Feign GET /internal/users/{id}"| US
    OS -->|"Feign GET /internal/branches/{id}/order-context"| SS
    PYS -->|"Feign GET /internal/orders/{id}"| OS
    OS -->|"Outbox -> Kafka"| K
    PYS -->|"Outbox -> Kafka"| K
    K --> RS
    K --> NS
    K --> OS
    K --> PYS
```

> Xem đầy đủ 7 sơ đồ ER theo từng service và 2 sơ đồ luồng Feign/Kafka chi tiết tại [docs/lab7/data-ownership.md](../lab7/data-ownership.md).

---

## 2. Nghiên cứu lý thuyết & Quyết định thiết kế

### 2.1. Tài liệu tham khảo chính thức

1. **Database per Service vs Shared Database** — Chris Richardson, *Microservices.io*:
   - https://microservices.io/patterns/data/database-per-service.html
   - https://microservices.io/patterns/data/shared-database.html
   - Trong mô hình **Shared Database**, nhiều service đọc/ghi chung một schema dẫn tới ghép nối chặt ở mức bảng (thay đổi cột làm gãy nhiều service, tranh chấp lock, không chọn được DB tối ưu theo đặc thù đọc/ghi). Ngược lại, **Database per Service** bảo đảm mỗi service sở hữu riêng schema và tài khoản DB, chỉ giao tiếp qua API nội bộ (Feign) hoặc sự kiện bất đồng bộ (Kafka).
2. **Spring Data JPA** — Tài liệu chính thức Spring:
   - https://docs.spring.io/spring-data/jpa/reference/
   - Mỗi microservice cấu hình `spring.jpa.hibernate.ddl-auto=validate` kết hợp Flyway để schema luôn do chính service đó kiểm soát phiên bản, không bao giờ ánh xạ `@ManyToOne` xuyên sang entity của service khác.
3. **Eventual Consistency & Transactional Outbox** — Chris Richardson, *Microservices.io*:
   - https://microservices.io/patterns/data/transactional-outbox.html
   - `order-service`, `payment-service`, `inventory-service`, `marketing-service`, `hr-service` ghi sự kiện vào bảng `outbox_event` trong **cùng transaction** với nghiệp vụ, sau đó `OutboxRelay` đẩy lên Kafka; các consumer (`report-service`, `notification-service`, `order-service`, `payment-service`, `product-service`) dùng bảng `processed_event` để bảo đảm idempotency (nhất quán sau cùng — Eventual Consistency).
4. **Saga Pattern** — Chris Richardson, *Microservices.io*:
   - https://microservices.io/patterns/data/saga.html
   - Giải quyết giao dịch phân tán qua chuỗi local transaction + compensating transaction thay vì 2PC. **Lưu ý:** Phần nâng cao mục 5 (Saga trừ/hoàn tồn kho `product_stock`) **không thực hiện** theo cấu hình đề bài (`Làm phần nâng cao (mục 5): KHÔNG`).

### 2.2. Lý do thiết kế Snapshot tại `order-service` & Đánh đổi (Trade-offs)

Khi tạo đơn hàng, `order-service` **chụp ảnh (snapshot)** các thuộc tính `product_name`, `unit_price`, `line_total`, `chosen_json` (từ `product-service`) và `customer_name`, `customer_phone` (từ `user-service`), `table_name` (từ `store-service`) vào `order_db` thay vì chỉ lưu `product_id`/`customer_id` rồi gọi Feign mỗi lần đọc đơn:

- **Bất biến lịch sử giá (Historical Price Immutability):** Nếu chủ quán đổi giá món từ 35.000đ lên 40.000đ, hoá đơn A đã đặt trước đó **bắt buộc** vẫn phải hiển thị 35.000đ để đối soát doanh thu và hoàn tiền chính xác.
- **Độc lập khi đọc (Read Independence & Fault Isolation):** `GET /api/orders/{id}` và `GET /api/orders/me` chỉ đọc từ `order_db`, **0 lời gọi Feign**. Ngay cả khi toàn bộ instance của `product-service` dừng hoạt động, khách hàng và nhân viên vẫn xem được chi tiết đơn và lịch sử đơn với HTTP 200.
- **Hiệu năng & tránh N+1 RPC:** Tránh việc gọi hàng chục request HTTP sang `product-service`/`user-service` khi liệt kê 20–100 đơn hàng.
- **Đánh đổi (Trade-offs):**
  - *Dữ liệu hiển thị có thể cũ (Stale display):* Nếu khách đổi tên tài khoản hoặc quán đổi tên món, các đơn cũ vẫn giữ tên tại thời điểm đặt — điều này thực chất là **mong muốn** cho chứng từ/hoá đơn, dù tốn thêm một ít dung lượng lưu trữ (phi chuẩn hoá có chủ đích).

---

## 3. Các bước triển khai, kiểm chứng & Bằng chứng

### 3.1. Kiểm toán Snapshot trong `OrderService` và bản vá bảo mật dữ liệu

Khi rà soát `backend/order-service/src/main/java/com/example/cafe/order/service/OrderService.java`:

| Cột Snapshot trong `order_db` | Nguồn dữ liệu chính xác trong `OrderService` | Kiểm chứng |
|---|---|---|
| `order_items.product_name`, `unit_price`, `line_total`, `chosen_json` | `resolveLinesStrict(inputs)` gọi Feign `ProductClient.resolve(...)` (`POST /internal/products/resolve`); `lineTotal = rl.unitPrice() * in.quantity()`. DTO `CartLineInput` không có trường giá hay tên món. | Đạt — không tin body client |
| `orders.subtotal`, `orders.total` | `appendResolvedItems(...)` cộng dồn `lineTotal`; `total = max(0, subtotal - voucherDiscount - pointsDiscount + deliveryFee)`. | Đạt — tính hoàn toàn từ giá đã snapshot |
| `orders.customer_name`, `orders.customer_phone` | **Phát hiện & đã sửa:** Trước đây `createCustomerOrderInternal` lấy `req.customerName()` / `req.customerPhone()` trước rồi mới gọi `userClient.getUser(...)` nếu rỗng (cho phép `CUSTOMER` giả mạo tên/SĐT trong body). Đã sửa để với `CUSTOMER`, luôn lấy từ `userClient.getUser(user.userId())` (fallback `"Khách #" + user.userId()`), bỏ qua tên/SĐT client gửi lên; với đơn POS có SĐT khách đã đăng ký, ưu tiên `found.fullName()` từ `userClient.byPhone(...)`. | Đã vá & kiểm chứng bằng unit test |
| `orders.table_name` | `storeClient.byToken(req.tableToken())` (QR_TABLE) hoặc `storeClient.getTable(req.tableId())` (POS). | Đạt |
| `orders.created_by_name` | `userClient.getUser(user.userId())` (POS). | Đạt |
| Đọc đơn (`getOrder`, `myOrders`, `searchStaffOrders`) | Chỉ truy vấn `orderRepo` và ánh xạ qua `OrderMapper`. | Đạt — **0 lời gọi Feign** |

### 3.2. Kiểm chứng Unit Test (`OrderReadIndependenceTest`)

Đã bổ sung lớp test `backend/order-service/src/test/java/com/example/cafe/order/OrderReadIndependenceTest.java` dùng Mockito `verifyNoInteractions(productClient, userClient, storeClient, marketingClient)` cho `getOrder`, `myOrders`, `searchStaffOrders` và kiểm chứng chống giả mạo snapshot trên `createCustomerOrder`.

Kết quả chạy lệnh thật:

```text
$ cd /home/hoangclt/Downloads/laptrinhweb/backend && mvn -B -pl order-service -am test
...
[INFO] Running com.example.cafe.order.OrderReadIndependenceTest
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.034 s
[INFO] Results:
[INFO] Tests run: 42, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

### 3.3. Cô lập tài khoản MySQL & Đặc quyền tối thiểu (`deploy/mysql/init.sql`)

- Mỗi schema (`user_db`, `store_db`, `product_db`, `order_db`, `payment_db`, `notification_db`, `recommendation_db`, `inventory_db`, `marketing_db`, `hr_db`) có một tài khoản riêng chỉ được cấp `GRANT ALL PRIVILEGES ON <schema>.* TO '<user>'@'%'` (phục vụ Flyway DDL + DML nội bộ trong đúng schema của mình).
- Riêng `report-service` áp dụng **cặp tài khoản đặc quyền tối thiểu (Least Privilege)**:
  - `report_migrator`: `GRANT ALL PRIVILEGES ON report_db.* ... WITH GRANT OPTION` — chỉ dùng cho Flyway (`SPRING_FLYWAY_USER`).
  - `report_app`: Chỉ dùng cho runtime ứng dụng (`SPRING_DATASOURCE_USERNAME`). Callback `backend/report-service/src/main/resources/db/migration/afterMigrate__grant_report_app.sql` cấp `SELECT, INSERT, UPDATE, DELETE` trên các bảng `fact_*` và `processed_event`, nhưng **riêng `audit_log` chỉ cấp `SELECT, INSERT`** (bất biến, chống sửa/xoá nhật ký kiểm toán).
- Kiểm thử tích hợp **I7 (Testcontainers MySQL)** đã có sẵn tại `backend/report-service/src/test/java/com/example/cafe/report/DatabaseIsolationIT.java`, xác nhận `report_app` `INSERT` thành công vào `audit_log` nhưng bị MySQL từ chối với `UPDATE command denied` và `DELETE command denied`.

### 3.4. Trích đoạn cấu hình `docker-compose.yml` (cô lập DB theo service)

```yaml
  product-service-1: &product
    environment:
      SPRING_DATASOURCE_URL: jdbc:mysql://mysql:3306/product_db
      SPRING_DATASOURCE_USERNAME: product_user
      SPRING_DATASOURCE_PASSWORD: ${PRODUCT_DB_PASSWORD:?}

  order-service:
    environment:
      SPRING_DATASOURCE_URL: jdbc:mysql://mysql:3306/order_db
      SPRING_DATASOURCE_USERNAME: order_user
      SPRING_DATASOURCE_PASSWORD: ${ORDER_DB_PASSWORD:?}

  report-service:
    environment:
      SPRING_DATASOURCE_URL: jdbc:mysql://mysql:3306/report_db
      SPRING_DATASOURCE_USERNAME: report_app
      SPRING_DATASOURCE_PASSWORD: ${REPORT_APP_PASSWORD:?}
      SPRING_FLYWAY_USER: report_migrator
      SPRING_FLYWAY_PASSWORD: ${REPORT_MIGRATOR_PASSWORD:?}
```

### 3.5. Kết quả script kiểm toán & Bằng chứng (`docs/evidence/`)

| Script | Mục đích | Trạng thái & File bằng chứng |
|---|---|---|
| `scripts/lab7-check-fk.sh` | Quét toàn bộ Flyway migration kiểm tra FK nội bộ & quét truy vấn cross-schema `*_db.` | **ĐÃ CHẠY THẬT — PASS:** 9 service có migration, 26 ràng buộc `REFERENCES` nội bộ, 0 vi phạm cross-schema. Xem [docs/evidence/lab7-fk-check.txt](../evidence/lab7-fk-check.txt). |
| `scripts/lab7-isolation-check.sh` | Kiểm tra ma trận từ chối truy cập chéo `(user A, schema B != A)`, kiểm tra `report_app` trên `audit_log`, in `SHOW GRANTS` (che mật khẩu `***`) | Đã tạo, `chmod +x`, kiểm tra cú pháp `bash -n` PASS. **Chưa chạy thực tế vì Docker daemon hiện đang tắt**; khi bật Docker, chạy `./scripts/lab7-isolation-check.sh` sẽ tự ghi [docs/evidence/lab7-isolation.txt](../evidence/lab7-isolation.txt). |
| `scripts/lab7-scenario.sh` | Kịch bản E2E 6 bước qua API Gateway: tạo đơn A -> đổi giá -> kiểm tra không stale cache -> đơn A giữ giá gốc, đơn B giá mới -> tắt `product-service-1/2` -> đọc đơn A & lịch sử vẫn 200 -> khôi phục | Đã tạo, `chmod +x`, kiểm tra cú pháp `bash -n` PASS. **Chưa chạy thực tế vì Docker daemon hiện đang tắt**; khi bật Docker, chạy `./scripts/lab7-scenario.sh` sẽ tự ghi [docs/evidence/lab7-scenario.txt](../evidence/lab7-scenario.txt). |

### 3.6. Danh sách file đã tạo / chỉnh sửa trong Lab 7

- Tạo mới: `docs/lab7/data-ownership.md`
- Tạo mới: `scripts/lab7-check-fk.sh` và bằng chứng thật `docs/evidence/lab7-fk-check.txt`
- Tạo mới: `scripts/lab7-isolation-check.sh`
- Tạo mới: `scripts/lab7-scenario.sh`
- Chỉnh sửa: `backend/order-service/src/main/java/com/example/cafe/order/service/OrderService.java` (ép nguồn snapshot `customerName`/`customerPhone` từ `UserClient`)
- Tạo mới: `backend/order-service/src/test/java/com/example/cafe/order/OrderReadIndependenceTest.java`
- Tạo mới: `docs/lab-reports/lab7.md`

### 3.7. Checklist ảnh chụp màn hình cần bổ sung khi chạy Docker

1. **Ảnh 1:** Kết quả chạy `./scripts/lab7-check-fk.sh` hiển thị `OVERALL: PASS` (9 service, 26 FK nội bộ, 0 vi phạm cross-schema).
2. **Ảnh 2:** Kết quả chạy `./scripts/lab7-isolation-check.sh` hiển thị ma trận `[PASS] ... DENIED` giữa các cặp `(user A, schema B)` và `SHOW GRANTS` của `order_user`, `product_user`, `report_app`, `report_migrator`.
3. **Ảnh 3:** Kết quả chạy `mvn -B -pl order-service -am test` hiển thị `OrderReadIndependenceTest` (4/4 PASS) và tổng 42/42 PASS.
4. **Ảnh 4:** Kết quả chạy `./scripts/lab7-scenario.sh` bước (3)–(5): đơn A giữ nguyên giá gốc, đơn B nhận giá mới sau khi OWNER cập nhật giá sản phẩm X.
5. **Ảnh 5:** Kết quả chạy `./scripts/lab7-scenario.sh` bước (6): sau `docker compose stop product-service-1 product-service-2`, `GET /api/orders/{A}` và `GET /api/orders/me` vẫn trả HTTP 200 với đầy đủ tên món & đơn giá snapshot, còn gọi tạo đơn mới bị lỗi; sau đó cả 2 instance được khởi động lại và giá gốc được khôi phục.
6. **Ảnh 6:** Kết quả chạy Testcontainers `mvn -B -pl report-service -Dtest=DatabaseIsolationIT test` (I7) khi Docker daemon đang bật.
