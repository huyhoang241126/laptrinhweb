# Báo cáo Lab 8: NoSQL với Redis và MongoDB

Họ và tên: ___ · MSSV: ___

---

## 1. Kiến trúc tổng thể hệ lưu trữ (SQL + Redis + MongoDB)

```mermaid
flowchart LR
    Client["Client (Web / Staff / KDS)"] --> GW["API Gateway (:8900)\nJWT Blacklist & Rate Limiter"]

    subgraph Services["Microservices (Spring Boot 3.3.5 / Java 21)"]
        US["user-service"]
        PS["product-service (x2)\nCACHE_ENABLED toggle"]
        SS["store-service"]
        OS["order-service"]
        PAY["payment-service"]
        INV["inventory-service"]
        MKT["marketing-service"]
        HR["hr-service"]
        REP["report-service"]
        REC["recommendation-service"]
        NS["notification-service\n(MongoDB + SSE)"]
    end

    GW --> US
    GW --> PS
    GW --> SS
    GW --> OS
    GW --> PAY
    GW --> INV
    GW --> MKT
    GW --> HR
    GW --> REP
    GW --> REC
    GW --> NS

    subgraph MySQL["MySQL 8.4 (ACID / Relational)"]
        DB_CORE["user_db · product_db · store_db\norder_db · payment_db · inventory_db\nmarketing_db · hr_db · report_db"]
    end

    subgraph RedisCluster["Redis 7.4 (AOF + Password Auth)"]
        REDIS["Caches (TTL + Fail-Open)\nCart · Idempotency · JWT Blacklist\nRate Limiter · ZSET · Pub/Sub · Locks"]
    end

    subgraph Mongo["MongoDB 7.0 (Document Store)"]
        MDB["notification_db\ncollections: notifications (TTL 90d), counters"]
    end

    US --> DB_CORE
    PS --> DB_CORE
    SS --> DB_CORE
    OS --> DB_CORE
    PAY --> DB_CORE
    INV --> DB_CORE
    MKT --> DB_CORE
    HR --> DB_CORE
    REP --> DB_CORE

    GW --> REDIS
    US --> REDIS
    PS --> REDIS
    SS --> REDIS
    OS --> REDIS
    PAY --> REDIS
    INV --> REDIS
    MKT --> REDIS
    REP --> REDIS
    REC --> REDIS
    NS --> REDIS

    NS --> MDB
```

---

## 2. Nghiên cứu & Lý do lựa chọn lưu trữ

### 2.1 Nguyên tắc lựa chọn SQL / Redis / MongoDB

Chi tiết bảng đối chiếu đầy đủ từng loại dữ liệu và đường dẫn mã nguồn được trình bày tại [chon-luu-tru.md](../lab8/chon-luu-tru.md). Tóm lược 3 trụ cột chính:

1. **MySQL 8.4 (SQL / ACID)**: Lưu toàn bộ dữ liệu tài chính và nghiệp vụ lõi (`order_db`, `payment_db`, `product_db`, `inventory_db`, `user_db`, `store_db`, `marketing_db`, `hr_db`, `report_db`). Đảm bảo giao dịch ACID, Optimistic Locking, và Transactional Outbox. Đặc biệt, luồng tính giá thanh toán (`PriceCheckService.resolve()`) **không bao giờ đọc từ cache** mà luôn truy vấn trực tiếp MySQL.
2. **Redis 7.4 (In-Memory + AOF + Auth)**: Lưu dữ liệu tạm thời, tái tạo được hoặc cần tốc độ O(1) kèm **TTL dương** bắt buộc:
   - Spring Cache (fail-open qua `FailOpenCacheErrorHandler`): `menu` (60s), `product` (5m), `rolePerms` (5m), `permHolders` (60s), `branchConfig` (5m), `reportOverview` (60s), `rec` (120s).
   - Phiên & điều phối phân tán: giỏ hàng (`cart:*`, giữ qua restart nhờ AOF), khóa `Idempotency-Key`, `jwt:blacklist:*`, API Gateway `RequestRateLimiter`, Redis Pub/Sub (`rt:fanout`, `group-order:fanout`), pickup slots, đơn nhóm (`group:*`), hồ sơ quiz (`quiz:profile:*`), ZSET gợi ý (`rec:popular:*`, `rec:user:*`), và distributed locks.
3. **MongoDB 7.0 (`notification_db`)**: Lưu trữ thông báo cho `notification-service`.

### 2.2 Kiểm toán `@CacheEvict` trên `product-service`

Toàn bộ các phương thức ghi (write) trong `product-service` đã được kiểm toán để bảo đảm không giữ dữ liệu cũ trong Redis cache:

| Lớp / Thành phần | Phương thức ghi | Cache bị xoá (`@CacheEvict` / programmatic) | Đánh giá |
|---|---|---|---|
| `ProductService` | `create(ProductInput)` | `@CacheEvict(menu, allEntries=true)` | Đạt — món mới chưa có trong `product`, làm mới danh sách `menu` |
| `ProductService` | `update(id, input, actor)` | `@Caching`: `menu` (`allEntries=true`) + `product` (`key=#id`) | Đạt — xoá cả danh sách và chi tiết món ngay khi đổi giá/thông tin |
| `ProductService` | `softDelete(id, actor)` | `@Caching`: `menu` (`allEntries=true`) + `product` (`key=#id`) | Đạt — ẩn món khỏi thực đơn và chi tiết ngay lập tức |
| `ProductService` | `uploadImage(id, file)` | `@Caching`: `menu` (`allEntries=true`) + `product` (`key=#id`) | Đạt — cập nhật `imageUrl` mới ở cả danh sách và chi tiết |
| `ProductService` | `toggleAvailability(id, available)` | `@Caching`: `menu` (`allEntries=true`) + `product` (`key=#id`) | Đạt — phản ánh trạng thái còn/hết món tức thời |
| `CategoryService` | `create(CategoryInput)` | `@CacheEvict(menu, allEntries=true)` | Đạt — làm mới `categories:*` và `search:*` trong cache `menu` |
| `CategoryService` | `update(id, input)` | `@CacheEvict(menu, allEntries=true)` | Đạt — `ProductDto` chỉ chứa `categoryId` (không nhúng tên danh mục) |
| `CategoryService` | `delete(id)` | `@CacheEvict(menu, allEntries=true)` | Đạt — dọn cache danh mục và tìm kiếm |
| `OptionGroupService` | `create(OptionGroupInput)` | `@CacheEvict(menu, allEntries=true)` | Đạt — nhóm mới chưa gắn vào món nào |
| `OptionGroupService` | `update(id, input)` | `@Caching`: `menu` (`allEntries=true`) + `product` (`allEntries=true`) | Đạt — đổi giá/tên tuỳ chọn ảnh hưởng chi tiết nhiều món |
| `OptionGroupService` | `delete(id)` | `@Caching`: `menu` (`allEntries=true`) + `product` (`allEntries=true`) | Đạt |
| `OptionGroupService` | `toggleOptionAvailability(optionId, available)` | `@Caching`: `menu` (`allEntries=true`) + `product` (`allEntries=true`) | Đạt — cập nhật trạng thái tuỳ chọn và khả dụng của món liên quan |
| `InventoryAndReviewConsumer` | `onInventoryEvent` / `onReviewEvent` | `evictCaches(productIds)`: `menu.clear()` + `product.evict(pid)` | Đạt — bọc `try/catch` fail-open khi Redis gián đoạn |

Ngoài ra, bổ sung biến môi trường `CACHE_ENABLED` (`app.cache.enabled`, mặc định `true`) trong `CacheConfig`: khi đặt `CACHE_ENABLED=false`, Spring đăng ký `NoOpCacheManager` làm `@Primary` để phục vụ benchmark A/B công bằng giữa tắt/bật cache mà không thay đổi code nghiệp vụ.

### 2.3 Tại sao chuyển `notification-service` sang MongoDB?

1. **Schema linh hoạt theo 8 nguồn sự kiện**: Thông báo phát sinh từ `order.events`, `payment.events`, `inventory.events`, `review.events`, `hr.events`, `campaign.events`, `table.events`, `menu.events`. Mỗi loại mang metadata mở rộng khác nhau trong trường `data: Map<String, Object>` (`orderId`, `orderCode`, `refundId`, `amount`, `ingredientName`, `rating`, `swapRequestId`, `campaignId`, `voucherId`...) — lưu tự nhiên trong Document mà không cần cột JSON/EAV hay `ALTER TABLE`.
2. **Tự động hết hạn bằng TTL Index**: Trường `expireAt = createdAt + retentionDays` (mặc định 90 ngày, cấu hình qua `NOTIFICATION_RETENTION_DAYS`) kết hợp index `{ expireAt: 1 }` với `expireAfterSeconds: 0` giúp MongoDB tự dọn tài liệu cũ ở nền.
3. **Idempotency không cần Transaction**: Partial unique index `{ eventId: 1, userId: 1, type: 1 }` với bộ lọc `PartialIndexFilter.of(Criteria.where("eventId").exists(true))` cho phép `NotificationService` chèn bằng `repo.insert(doc)` và bắt `DuplicateKeyException` để bỏ qua sự kiện Kafka lặp lại một cách an toàn trên MongoDB standalone (không cần replica set/transaction, không cần bảng phụ `processed_event` và cron job dọn dẹp).
4. **Chiến lược giữ nguyên `AppNotification.id: Long` (không phá vỡ API Contract)**: Frontend và `docs/api-contract.md` yêu cầu `id` là số nguyên (`Long`). `SequenceGeneratorService` sử dụng collection `counters` (`{ _id: "notifications", seq }`) với thao tác nguyên tử `MongoTemplate.findAndModify` (`$inc: { seq: 1 }`, `upsert: true`, `returnNew: true`) để cấp phát ID số nguyên tuần tự, an toàn đồng thời.
5. **Lý do không di trú (migrate) dữ liệu thông báo cũ từ MySQL**: Thông báo là dữ liệu vận hành ngắn hạn (vòng đời 90 ngày, không chứa dữ liệu tài chính hay kế toán). Trong môi trường thực hành/dev khởi tạo sạch qua Docker Compose, việc chuyển thẳng sang `notification_db` trên MongoDB với đầy đủ index mới giúp tránh độ phức tạp không cần thiết của script ETL hai chiều và giảm rủi ro xung đột sequence ID.
6. **Xử lý lỗi chịu tải (Resilience)**: `NotificationExceptionHandler` bắt `DataAccessException` và `MongoException`, trả về HTTP `503 SERVICE_UNAVAILABLE` (thay vì 500) khi MongoDB gián đoạn; trong khi đó luồng tạo đơn (`order-service` + MySQL + Kafka) vẫn hoạt động bình thường (`201 Created`) và consumer tự xử lý bù khi MongoDB bật lại.

---

## 3. Quá trình thực hiện, Kết quả kiểm thử & Bằng chứng

### 3.1 Các bước đã thực hiện

1. **Tài liệu thiết kế lưu trữ**: Tạo [docs/lab8/chon-luu-tru.md](../lab8/chon-luu-tru.md) đối chiếu toàn bộ dữ liệu SQL/Redis/MongoDB trong mã nguồn.
2. **Cải tiến Redis Cache (`product-service`)**:
   - Kiểm toán toàn bộ `@CacheEvict` trên `ProductService`, `CategoryService`, `OptionGroupService`, `InventoryAndReviewConsumer`.
   - Thêm `CACHE_ENABLED` (`app.cache.enabled`) + `NoOpCacheManager` vào `CacheConfig.java` và `application.yml` (kèm `spring.data.redis.password`).
   - Viết unit test `PriceCheckNoCacheTest.java` chứng minh `PriceCheckService.resolve()` luôn đọc giá mới từ DB, bỏ qua giá cũ đang nằm trong cache `product`/`menu`.
3. **Di trú `notification-service` sang MongoDB**:
   - Cập nhật `pom.xml`: thay `spring-boot-starter-data-jpa`, `mysql-connector-j`, `flyway-*`, `testcontainers:mysql` bằng `spring-boot-starter-data-mongodb` và `testcontainers:mongodb`.
   - Cập nhật `application.yml`: bỏ `datasource`/`jpa`/`flyway`, thêm `spring.data.mongodb.uri`, `auto-index-creation: true`, `app.notification.retention-days`, `spring.data.redis.password`, và actuator readiness group `mongo`.
   - Xoá migration Flyway cũ (`db/migration/*`), các JPA entity (`NotificationEntity`, `ProcessedEventEntity`, `ProcessedEventId`) và `ProcessedEventRepository`.
   - Tạo `NotificationDocument`, `CounterDocument`, `SequenceGeneratorService`, `MongoIndexConfig` (compound index `{userId:1, read:1, createdAt:-1}`, TTL index `expireAt` 0s, partial unique index `{eventId:1, userId:1, type:1}`).
   - Cập nhật `NotificationRepository` (`MongoRepository`), `NotificationService` (`updateMulti` cho `markAllRead`, `insert` + bắt `DuplicateKeyException`), `RealtimeKafkaConsumer` (giữ đủ 8 listener Kafka, đính kèm `eventId` và `data` linh hoạt), `NotificationExceptionHandler` (map `DataAccessException`/`MongoException` -> `503 SERVICE_UNAVAILABLE`).
   - Cập nhật `RealtimeConsumerTest`, `RealtimeSseIT`, thêm `NotificationServiceTest` và `NotificationMongoIT` (Testcontainers `mongo:7.0`).
4. **Script khởi tạo & kiểm chứng**:
   - Tạo `deploy/mongo/init-mongo.js` tạo user `notification_app` quyền `readWrite` trên `notification_db`.
   - Tạo `scripts/lab8-mongo-check.sh` và `scripts/lab8-cache-benchmark.sh` (đã `chmod +x` và kiểm tra cú pháp `bash -n`).

### 3.2 Kết quả kiểm thử thực tế

#### A. Unit Tests (Maven — đã chạy thực tế)

1. **`product-service`**: `cd backend && mvn -B -pl product-service -am test` -> **BUILD SUCCESS**
   - `cafe-events`: 2/2 passed
   - `cafe-common`: 21/21 passed
   - `product-service`: **19/19 passed** (`ProductServiceTest`: 5, `PriceCheckServiceTest`: 5, `PriceCheckNoCacheTest`: 1, `ResolveServiceTest`: 5, `InventoryAvailabilityConsumerTest`: 3; Failures: 0, Errors: 0, Skipped: 0).

2. **`notification-service`**: `cd backend && mvn -B -pl notification-service -am test` -> **BUILD SUCCESS**
   - `cafe-events`: 2/2 passed
   - `cafe-common`: 21/21 passed
   - `notification-service`: **25/25 passed** (`SseHubTest`: 8, `RealtimeConsumerTest`: 13, `NotificationServiceTest`: 4; Failures: 0, Errors: 0, Skipped: 0).

3. **Kiểm tra cú pháp Shell Script**:
   - `bash -n scripts/lab8-mongo-check.sh && bash -n scripts/lab8-cache-benchmark.sh` -> **SYNTAX_OK** (exit code 0).

#### B. Kết quả Benchmark & Kiểm chứng thực tế trên Docker Compose

- **Benchmark 100 GET `/api/products?size=20` (delay 30ms, thực đo tại [docs/evidence/lab8-cache-benchmark.txt](../evidence/lab8-cache-benchmark.txt))**:

| Chế độ đo | Avg (ms) | p50 (ms) | p95 (ms) | MySQL `Com_select` (delta) | Non-200 |
|---|---:|---:|---:|---:|---:|
| **Tắt Cache** (`CACHE_ENABLED=false`, `NoOpCacheManager`) | **22.88 ms** | **21.00 ms** | **32.86 ms** | **878** (`13548 → 14426`) | 0 / 100 |
| **Bật Cache** (`CACHE_ENABLED=true`, `RedisCacheManager`) | **10.09 ms** | **9.28 ms** | **14.39 ms** | **66** (`15095 → 15161`) | 0 / 100 |
| **Cải thiện** | **Giảm 55.9% (2.27x)** | **Giảm 55.8%** | **Giảm 56.2%** | **Giảm 92.5% (-812 SELECT)** | 100% OK |

- **Cache Eviction thực tế**: `cache::product::1` (`TTL=300s`) → Owner `PUT /api/products/1` đổi giá `29000 → 30000` → `EXISTS cache::product::1 = 0`, `GET /api/products/1` trả ngay `30000`.
- **Redis Cart & TTL thực tế** ([docs/evidence/lab8-redis.txt](../evidence/lab8-redis.txt)): thêm món #1 vào giỏ → `cart:u:6 (TTL=604799s)`.
- **Giữ nguyên Lab 7**: `lab7-fk-check.sh` (**PASS**, 26 FK nội bộ, 0 vi phạm), `lab7-isolation-check.sh` (**PASS**, 80/80 cặp bị từ chối), `lab7-scenario.sh` (**PASS** toàn chuỗi).
- **Chưa chạy lại ở lần cuối** (do Docker đang tắt ở phiên sau): truy vấn `mongosh` & thử nghiệm dừng `mongodb` trong `scripts/lab8-mongo-check.sh` và Testcontainers `NotificationMongoIT` (`cd backend && mvn -B -pl notification-service -Dit.test=NotificationMongoIT failsafe:integration-test failsafe:verify`).

### 3.3 Danh sách tệp tạo mới / chỉnh sửa

- `docs/lab8/chon-luu-tru.md` (tạo mới)
- `docs/lab-reports/lab8.md` (tạo mới)
- `backend/product-service/src/main/resources/application.yml` (cập nhật: `app.cache.enabled`, `spring.data.redis.password`)
- `backend/product-service/src/main/java/com/example/cafe/product/config/CacheConfig.java` (cập nhật: `CACHE_ENABLED` toggle với `NoOpCacheManager`)
- `backend/product-service/src/test/java/com/example/cafe/product/PriceCheckNoCacheTest.java` (tạo mới)
- `backend/notification-service/pom.xml` (cập nhật: chuyển từ JPA/MySQL/Flyway sang MongoDB)
- `backend/notification-service/src/main/resources/application.yml` (cập nhật: cấu hình MongoDB & Redis auth)
- `backend/notification-service/src/main/java/com/example/cafe/notification/document/NotificationDocument.java` (tạo mới)
- `backend/notification-service/src/main/java/com/example/cafe/notification/document/CounterDocument.java` (tạo mới)
- `backend/notification-service/src/main/java/com/example/cafe/notification/service/SequenceGeneratorService.java` (tạo mới)
- `backend/notification-service/src/main/java/com/example/cafe/notification/config/MongoIndexConfig.java` (tạo mới)
- `backend/notification-service/src/main/java/com/example/cafe/notification/config/NotificationExceptionHandler.java` (cập nhật: 503 khi MongoDB lỗi)
- `backend/notification-service/src/main/java/com/example/cafe/notification/repository/NotificationRepository.java` (cập nhật: `MongoRepository`)
- `backend/notification-service/src/main/java/com/example/cafe/notification/service/NotificationService.java` (cập nhật: MongoDB + `updateMulti` + `DuplicateKeyException`)
- `backend/notification-service/src/main/java/com/example/cafe/notification/service/RealtimeKafkaConsumer.java` (cập nhật: truyền `eventId` & `data`, bỏ `ProcessedEventRepository`)
- `backend/notification-service/src/test/java/com/example/cafe/notification/service/RealtimeConsumerTest.java` (cập nhật)
- `backend/notification-service/src/test/java/com/example/cafe/notification/service/NotificationServiceTest.java` (tạo mới)
- `backend/notification-service/src/test/java/com/example/cafe/notification/RealtimeSseIT.java` (cập nhật: `MongoDBContainer`)
- `backend/notification-service/src/test/java/com/example/cafe/notification/NotificationMongoIT.java` (tạo mới)
- `deploy/mongo/init-mongo.js` (tạo mới)
- `scripts/lab8-mongo-check.sh` (tạo mới)
- `scripts/lab8-cache-benchmark.sh` (tạo mới)
- Đã xoá: `backend/notification-service/src/main/resources/db/migration/*`, `backend/notification-service/src/main/java/com/example/cafe/notification/entity/*`, `backend/notification-service/src/main/java/com/example/cafe/notification/repository/ProcessedEventRepository.java`.

### 3.4 Danh sách ảnh chụp màn hình cần bổ sung khi chạy thực tế

1. Ảnh chụp kết quả chạy `mvn -B -pl product-service,notification-service -am test` (tất cả unit test PASS).
2. Ảnh chụp kết quả chạy `NotificationMongoIT` (Testcontainers `mongo:7.0` PASS).
3. Ảnh chụp kết quả `scripts/lab8-cache-benchmark.sh` so sánh `CACHE_ENABLED=false` vs `CACHE_ENABLED=true` (latency `avg`/`p50`/`p95` và `Com_select` delta).
4. Ảnh chụp kiểm chứng Cache Eviction khi Owner cập nhật giá món #1 (`redis-cli` key + TTL, giá mới sau `PUT`).
5. Ảnh chụp kết quả `scripts/lab8-mongo-check.sh` hiển thị document thực tế trong `notifications`, `counters`, và kết quả `db.notifications.getIndexes()` (compound, TTL, partial unique).
6. Ảnh chụp thử nghiệm chịu lỗi khi dừng `mongodb`: `GET /api/notifications` trả `503 SERVICE_UNAVAILABLE`, `POST /api/orders` vẫn trả `201 Created`, và consumer tự xử lý bù sau khi bật lại `mongodb`.
7. Ảnh chụp `redis-cli` kiểm tra key `cart:*` kèm TTL dương và xác thực bằng `REDIS_PASSWORD`.

