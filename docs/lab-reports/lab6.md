# Báo cáo Lab 6: API Gateway với Spring Cloud Gateway

**Họ và tên:** ___ · **MSSV:** ___  
**Dự án:** Mộc Coffee Microservices (`cafe-system`)  
**Stack:** Java 21 · Spring Boot 3.3.5 · Spring Cloud 2023.0.3 (Spring Cloud Gateway WebFlux + Netflix Eureka + Spring Cloud LoadBalancer + Reactive Redis)

---

## Phần 1: Kiến trúc dự án và luồng xử lý qua API Gateway

### 1.1. Cấu trúc thư mục `backend`

Kết quả thực tế từ lệnh `find backend -maxdepth 2 -not -path '*/target*' -not -path '*/.*' | sort`:

```text
backend
backend/api-gateway
backend/api-gateway/Dockerfile
backend/api-gateway/pom.xml
backend/api-gateway/src
backend/cafe-common
backend/cafe-common/pom.xml
backend/cafe-common/src
backend/cafe-events
backend/cafe-events/pom.xml
backend/cafe-events/src
backend/eureka-server
backend/eureka-server/Dockerfile
backend/eureka-server/pom.xml
backend/eureka-server/src
backend/hr-service
backend/hr-service/pom.xml
backend/hr-service/src
backend/inventory-service
backend/inventory-service/Dockerfile
backend/inventory-service/pom.xml
backend/inventory-service/src
backend/marketing-service
backend/marketing-service/pom.xml
backend/marketing-service/src
backend/notification-service
backend/notification-service/Dockerfile
backend/notification-service/pom.xml
backend/notification-service/src
backend/order-service
backend/order-service/Dockerfile
backend/order-service/pom.xml
backend/order-service/src
backend/payment-service
backend/payment-service/Dockerfile
backend/payment-service/pom.xml
backend/payment-service/src
backend/pom.xml
backend/product-service
backend/product-service/Dockerfile
backend/product-service/pom.xml
backend/product-service/src
backend/recommendation-service
backend/recommendation-service/Dockerfile
backend/recommendation-service/pom.xml
backend/recommendation-service/src
backend/report-service
backend/report-service/pom.xml
backend/report-service/src
backend/store-service
backend/store-service/Dockerfile
backend/store-service/pom.xml
backend/store-service/src
backend/user-service
backend/user-service/Dockerfile
backend/user-service/pom.xml
backend/user-service/src
```

### 1.2. Biểu đồ tuần tự luồng request qua API Gateway

```mermaid
sequenceDiagram
    autonumber
    participant C as Client / Postman / Browser
    participant N as Nginx (Frontend :8080)
    participant GW as API Gateway (:8900)
    participant R as Redis (JWT Blacklist & RateLimit)
    participant E as Eureka Server (:8761)
    participant LB as Spring Cloud LoadBalancer
    participant S as Downstream Service (cafe-net)

    C->>N: HTTP Request /api/...
    N->>GW: Proxy pass (X-Forwarded-For, Authorization, X-Correlation-Id)
    Note over GW: WebFilter 1: CorrelationIdFilter (HIGHEST_PRECEDENCE)<br/>Sinh/giữ X-Correlation-Id & gắn X-Instance-Id
    Note over GW: WebFilter 2: FeatureUnavailableFilter (HIGHEST_PRECEDENCE + 1)<br/>Chặn /internal/** và /actuator/** không hợp lệ -> 404
    Note over GW: Route Predicate Matching (Path + Method)
    GW->>E: ServiceAvailabilityFilter (HIGHEST_PRECEDENCE + 1)<br/>Kiểm tra instance UP của serviceId
    alt Không có instance UP
        GW-->>C: 503 SERVICE_UNAVAILABLE / FEATURE_UNAVAILABLE
    end
    GW->>R: JwtAuthFilter (HIGHEST_PRECEDENCE + 2)<br/>Strip X-User-*, verify HS256 JWT, check jwt:bl / guest:session
    alt Thiếu hoặc sai JWT trên protected path
        GW-->>C: 401 UNAUTHORIZED / TOKEN_EXPIRED / TOKEN_INVALID
    end
    GW->>R: RequestRateLimiter + RateLimitResponseFilter (HIGHEST_PRECEDENCE + 5)<br/>Lua token-bucket theo ipKeyResolver / userOrIpKeyResolver
    alt Vượt ngưỡng burstCapacity
        GW-->>C: 429 RATE_LIMITED (Retry-After, X-RateLimit-Remaining)
    end
    GW->>LB: Resolve lb://service-id (Round-Robin từ cache Eureka)
    LB->>E: Fetch registry định kỳ (5s)
    GW->>S: Forward request + X-User-Id, X-User-Role, X-User-Perms, X-Internal-Secret, X-Correlation-Id
    S-->>GW: HTTP Response + X-Instance-Id
    Note over GW: Default & Route Filters:<br/>AddResponseHeader X-Gateway, X-Route-Group<br/>RequestLogFilter (HIGHEST_PRECEDENCE + 10) ghi access log
    GW-->>N: HTTP Response
    N-->>C: HTTP Response
```

---

## Phần 2: Nghiên cứu lý thuyết và giải thích cấu hình API Gateway

### 2.1. Phiên bản và lựa chọn WebFlux vs Gateway Server MVC

- **Phiên bản nền tảng** (khai báo tại [backend/pom.xml](file:///home/hoangclt/Downloads/laptrinhweb/backend/pom.xml#L11-L23)):
  - Spring Boot: `3.3.5`
  - Spring Cloud BOM: `2023.0.3`
  - Java: `21`
- **Lựa chọn `spring-cloud-starter-gateway` (Reactive / WebFlux)** tại [backend/api-gateway/pom.xml](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/pom.xml#L18-L33) thay vì `spring-cloud-starter-gateway-mvc`:
  - **Gateway WebFlux** chạy trên Netty non-blocking event-loop (Project Reactor), phù hợp cho I/O-bound reverse proxy và các kết nối giữ mở dài như SSE (`GET /api/realtime/stream`, `GET /api/group-orders/*/stream` với `response-timeout: -1`) mà không khóa thread pool như Servlet blocking trên Gateway Server MVC.
  - **Tương thích trực tiếp với Reactive Redis Rate Limiter:** `RequestRateLimiter` tích hợp sẵn `RedisRateLimiter` sử dụng `spring-boot-starter-data-redis-reactive` (Lettuce non-blocking) để thực thi Lua script token-bucket và kiểm tra JWT blacklist trong `JwtAuthFilter` hoàn toàn bất đồng bộ.

### 2.2. Bảng định tuyến (`application.yml`)

Nguồn cấu hình: [backend/api-gateway/src/main/resources/application.yml](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml).

| Route ID | Dòng (`application.yml`) | URI đích (`lb://`) | Path Predicate | Method Predicate | Filter bổ sung & Rate Limit (`replenish/burst`, key) |
|---|---|---|---|---|---|
| `order-group-stream` | [L37–L42](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L37-L42) | `lb://order-service` | `/api/group-orders/*/stream` | Tất cả | `metadata.response-timeout: -1` (SSE) |
| `realtime-stream` | [L44–L49](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L44-L49) | `lb://notification-service` | `/api/realtime/stream` | Tất cả | `metadata.response-timeout: -1` (SSE) |
| `auth-service` | [L52–L62](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L52-L62) | `lb://user-service` | `/api/auth/**` | Tất cả | `5/10`, `ipKeyResolver` |
| `payment-service` | [L65–L75](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L65-L75) | `lb://payment-service` | `/api/payments/**,/api/refunds/**,/api/shifts/**` | Tất cả | `15/30`, `userOrIpKeyResolver` |
| `product-service-read` | [L78–L90](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L78-L90) | `lb://product-service` | `/api/categories/**,/api/products/**,/api/option-groups/**,/api/options/**` | `GET,HEAD,OPTIONS` | `AddResponseHeader=X-Route-Group, catalog`; `40/80`, `userOrIpKeyResolver` |
| `product-service-write` | [L92–L104](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L92-L104) | `lb://product-service` | `/api/categories/**,/api/products/**,/api/option-groups/**,/api/options/**` | `POST,PUT,PATCH,DELETE` | `AddResponseHeader=X-Route-Group, catalog`; `40/80`, `userOrIpKeyResolver` |
| `recommendation-service` | [L106–L116](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L106-L116) | `lb://recommendation-service` | `/api/recommendations/**,/api/quiz/**` | Tất cả | `40/80`, `userOrIpKeyResolver` |
| `store-service-read` | [L118–L129](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L118-L129) | `lb://store-service` | `/api/store/**` | `GET,HEAD,OPTIONS` | `40/80`, `userOrIpKeyResolver` |
| `store-service-write` | [L131–L142](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L131-L142) | `lb://store-service` | `/api/store/**` | `POST,PUT,PATCH,DELETE` | `40/80`, `userOrIpKeyResolver` |
| `order-service` | [L145–L155](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L145-L155) | `lb://order-service` | `/api/cart/**,/api/orders/**,/api/staff/orders/**,/api/kds/**,/api/group-orders/**` | Tất cả | `30/60`, `userOrIpKeyResolver` |
| `user-service` | [L158–L168](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L158-L168) | `lb://user-service` | `/api/users/**,/api/staff/customers/**,/api/admin/staff/**,/api/admin/permissions/**,/api/admin/roles/**,/api/approvals/**` | Tất cả | `25/50`, `userOrIpKeyResolver` |
| `notification-service` | [L170–L180](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L170-L180) | `lb://notification-service` | `/api/notifications/**` | Tất cả | `25/50`, `userOrIpKeyResolver` |
| `report-service` | [L183–L193](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L183-L193) | `lb://report-service` | `/api/reports/**,/api/audit-logs/**` | Tất cả | `10/20`, `userOrIpKeyResolver` |
| `inventory-service` | [L195–L205](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L195-L205) | `lb://inventory-service` | `/api/inventory/**` | Tất cả | `20/40`, `userOrIpKeyResolver` |
| `marketing-service` | [L207–L217](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L207-L217) | `lb://marketing-service` | `/api/loyalty/**,/api/vouchers/**,/api/reviews/**,/api/crm/**,/api/admin/rewards/**,/api/admin/reviews/**,/api/admin/review-cases/**` | Tất cả | `20/40`, `userOrIpKeyResolver` |
| `hr-service` | [L219–L229](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L219-L229) | `lb://hr-service` | `/api/hr/**` | Tất cả | `20/40`, `userOrIpKeyResolver` |

### 2.3. `default-filters`, `globalcors`, `RequestRateLimiter` và hệ quả của Method Predicate

- **`default-filters`** ([application.yml L33–L34](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L33-L34)):
  - Gắn `AddResponseHeader=X-Gateway, cafe-api-gateway` cho mọi route đi qua Gateway, giúp client/DevTools nhận biết nhanh phản hồi đi qua lớp Gateway.
- **`globalcors`** ([application.yml L24–L32](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L24-L32)):
  - Cấu hình `add-to-simple-url-handler-mapping: true`, `allow-credentials: true`, `allowed-origins` mặc định `http://localhost:3000,http://localhost:5173`.
  - `exposed-headers` ([L31](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L31)) mở rộng để frontend đọc được các header tùy biến: `X-Correlation-Id, X-Instance-Id, X-RateLimit-Remaining, Retry-After, Idempotent-Replay, X-Gateway, X-Route-Group`.
- **`RequestRateLimiter` & Key Resolvers** ([RateLimiterConfig.java](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/java/com/example/cafe/gateway/config/RateLimiterConfig.java#L49-L90)):
  - `userOrIpKeyResolver` (`@Primary`): lấy `user:<userId>` từ attribute do `JwtAuthFilter` nạp sau xác thực, fallback về `ip:<clientIp>` nếu là request ẩn danh.
  - `ipKeyResolver`: dùng riêng cho `auth-service` (`5 req/s`, `burst 10`) để chống brute-force đăng nhập theo IP.
  - `extractClientIp`: chỉ tin cậy `X-Forwarded-For` khi địa chỉ TCP trực tiếp nằm trong CIDR `gateway.trusted-proxies` hoặc host `frontend` (chống giả mạo header để vượt rate limit).
  - `failOpenRedisRateLimiter`: khi Redis tạm mất kết nối, tự động fail-open (`allowed=true`) và tăng metric `gateway_redis_failopen` thay vì làm sập toàn bộ API.
- **Cấu hình Eureka Client** ([application.yml L231–L238](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L231-L238)):
  - `eureka.client.registry-fetch-interval-seconds: 5` giúp Gateway làm mới danh sách instance từ Eureka mỗi 5 giây thay vì mặc định 30 giây.
- **Hệ quả của `Method` Predicate:**
  - Việc tách `product-service` và `store-service` thành hai cặp route `-read` (`GET,HEAD,OPTIONS`) và `-write` (`POST,PUT,PATCH,DELETE`) giúp tách biệt chính sách đọc/ghi (ví dụ có thể gắn rate limit, header hoặc cache policy riêng sau này).
  - Các HTTP method không nằm trong whitelist như `TRACE /api/products` sẽ **không khớp bất kỳ route nào** tại Gateway và bị trả về `404 NOT_FOUND` ngay từ lớp Gateway (không chạm xuống `product-service`), giảm bề mặt tấn công Cross-Site Tracing (XST).

### 2.4. Thứ tự thực thi 6 Filter của API Gateway

| Thứ tự | Lớp Filter | Giao diện | Độ ưu tiên (`getOrder()` / `@Order`) | Vai trò chính |
|---|---|---|---|---|
| 1 | [CorrelationIdFilter.java](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/java/com/example/cafe/gateway/filter/CorrelationIdFilter.java#L16-L51) | `WebFilter` | `Ordered.HIGHEST_PRECEDENCE` (`-2147483648`) | Đọc hoặc sinh mới `X-Correlation-Id`, gắn vào request chuyển tiếp và response; bổ sung `X-Instance-Id` nếu downstream chưa gắn. |
| 2 | [FeatureUnavailableFilter.java](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/java/com/example/cafe/gateway/filter/FeatureUnavailableFilter.java#L19-L55) | `WebFilter` | `Ordered.HIGHEST_PRECEDENCE + 1` (`-2147483647`) | Chặn mọi truy cập từ bên ngoài vào `/internal/**` và `/actuator/**` (ngoại trừ `/actuator/health/**`, `/actuator/info`, `/actuator/metrics`) với `404 NOT_FOUND` trước khi vào Gateway route handler. |
| 3 | [ServiceAvailabilityFilter.java](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/java/com/example/cafe/gateway/filter/ServiceAvailabilityFilter.java#L27-L82) | `GlobalFilter, Ordered` | `Ordered.HIGHEST_PRECEDENCE + 1` (`-2147483647`) | Sau khi khớp route `lb://serviceId`, kiểm tra `DiscoveryClient.getInstances(serviceId)`. Nếu không có instance UP: trả `503 FEATURE_UNAVAILABLE` cho service tùy chọn (`inventory`, `marketing`, `hr`) hoặc `503 SERVICE_UNAVAILABLE` cho service lõi. |
| 4 | [JwtAuthFilter.java](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/java/com/example/cafe/gateway/filter/JwtAuthFilter.java#L35-L271) | `GlobalFilter, Ordered` | `Ordered.HIGHEST_PRECEDENCE + 2` (`-2147483646`) | Gỡ mọi header giả mạo (`X-User-*`, `X-Internal-Secret`, `X-Branch-Id`, `X-Table-Id`, `X-Session-Id`), xác thực JWT HS256 + kiểm tra Redis blacklist/guest session (fail-open khi Redis lỗi), rồi bơm header danh tính đáng tin cậy xuống service đích. |
| 5 | [RateLimitResponseFilter.java](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/java/com/example/cafe/gateway/filter/RateLimitResponseFilter.java#L23-L59) | `GlobalFilter, Ordered` | `Ordered.HIGHEST_PRECEDENCE + 5` (`-2147483643`) | Bọc phản hồi `429 Too Many Requests` rỗng của `RequestRateLimiter` thành JSON `ErrorResponse` chuẩn (`code: "RATE_LIMITED"`) kèm `Retry-After` và `X-RateLimit-Remaining`. |
| 6 | [RequestLogFilter.java](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/java/com/example/cafe/gateway/filter/RequestLogFilter.java#L19-L48) | `GlobalFilter, Ordered` | `Ordered.HIGHEST_PRECEDENCE + 10` (`-2147483638`) | Ghi access log cấu trúc gồm `method`, `path` (không ghi query string để tránh rò rỉ dữ liệu nhạy cảm), `status`, `durationMs`, `correlationId`, `userId`. |

### 2.5. Tài liệu tham khảo chính thức

- Spring Cloud Gateway (WebFlux): https://docs.spring.io/spring-cloud-gateway/reference/spring-cloud-gateway/
- Spring Cloud LoadBalancer: https://docs.spring.io/spring-cloud-commons/reference/spring-cloud-commons/loadbalancer.html
- Spring Cloud Netflix Eureka: https://docs.spring.io/spring-cloud-netflix/reference/spring-cloud-netflix.html

---

## Phần 3: Triển khai, kiểm thử và phân tích vận hành

### 3.1. Các thay đổi đã thực hiện

1. **Cập nhật định tuyến & filter trong [application.yml](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml):**
   - Tách `product-service` thành `product-service-read` (`Method=GET,HEAD,OPTIONS`) và `product-service-write` (`Method=POST,PUT,PATCH,DELETE`), gắn `AddResponseHeader=X-Route-Group, catalog` và giữ nguyên `RequestRateLimiter` (`40/80`).
   - Tách `store-service` thành `store-service-read` (`Method=GET,HEAD,OPTIONS`) và `store-service-write` (`Method=POST,PUT,PATCH,DELETE`), giữ nguyên `RequestRateLimiter` (`40/80`).
   - Thêm `default-filters` (`AddResponseHeader=X-Gateway, cafe-api-gateway`) và bổ sung `X-Gateway, X-Route-Group` vào `globalcors.exposed-headers`.
2. **Viết unit test [GatewayRoutesTest.java](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/test/java/com/example/cafe/gateway/route/GatewayRoutesTest.java):**
   - Kiểm chứng khớp route cho `(GET, /api/products)` -> `product-service-read`, `(POST, /api/products)` -> `product-service-write`, `(GET, /api/store/branches)` -> `store-service-read`, `(PUT, /api/store/config)` -> `store-service-write`, và `(TRACE, /api/products)` -> không khớp route nào.
   - Kiểm chứng `default-filters` có `X-Gateway=cafe-api-gateway` và cả hai route `product-service-*` có `X-Route-Group=catalog`.
   - Kết quả chạy `mvn -B -pl api-gateway -am test`: **33/33 test PASS** (bao gồm `PermissionMatrixTest` 4, `JwtAuthFilterTest` 14, `FeatureUnavailableFilterTest` 3, `RateLimiterConfigTest` 4, `RouteCoverageTest` 1, `GatewayRoutesTest` 5, `SystemFeaturesControllerTest` 2).
3. **Tạo bộ Postman Collection & Environment:**
   - [cafe-local.postman_environment.json](file:///home/hoangclt/Downloads/laptrinhweb/postman/cafe-local.postman_environment.json) (giữ trống toàn bộ biến email/mật khẩu, không hardcode secret).
   - [cafe-gateway.postman_collection.json](file:///home/hoangclt/Downloads/laptrinhweb/postman/cafe-gateway.postman_collection.json) (schema v2.1, đủ 9 thư mục từ Xác thực đến Lab 8 Cache Benchmark, mọi request đều có `pm.test(...)`).
   - Đã kiểm tra cú pháp JSON bằng `python3 -m json.tool`.
4. **Tạo bộ script kiểm thử tự động (`chmod +x`, đã kiểm tra `bash -n`):**
   - [scripts/lab6-ports-check.sh](file:///home/hoangclt/Downloads/laptrinhweb/scripts/lab6-ports-check.sh) -> xuất bằng chứng [docs/evidence/lab6-ports.txt](file:///home/hoangclt/Downloads/laptrinhweb/docs/evidence/lab6-ports.txt)
   - [scripts/run-postman.sh](file:///home/hoangclt/Downloads/laptrinhweb/scripts/run-postman.sh) -> xuất bằng chứng [docs/evidence/lab6-newman-all.txt](file:///home/hoangclt/Downloads/laptrinhweb/docs/evidence/lab6-newman-all.txt) và [docs/evidence/lab6-newman-lb.json](file:///home/hoangclt/Downloads/laptrinhweb/docs/evidence/lab6-newman-lb.json)
   - [scripts/lab6-failure-check.sh](file:///home/hoangclt/Downloads/laptrinhweb/scripts/lab6-failure-check.sh) -> xuất bằng chứng [docs/evidence/lab6-failure.txt](file:///home/hoangclt/Downloads/laptrinhweb/docs/evidence/lab6-failure.txt)

### 3.2. Cấu hình ẩn cổng trong `docker-compose.yml`

Trong [docker-compose.yml](file:///home/hoangclt/Downloads/laptrinhweb/docker-compose.yml), toàn bộ các business service (`product-service-1`, `product-service-2`, `user-service`, `order-service`, `store-service`, `payment-service`, `notification-service`, `recommendation-service`, `report-service`, `inventory-service`, `marketing-service`, `hr-service`) và hạ tầng (`mysql`, `redis`, `kafka`) đều **không khai báo `ports:`** ra host, chỉ giao tiếp nội bộ trong mạng `cafe-net`. Chỉ các điểm vào cần thiết mới mở cổng:

```yaml
services:
  eureka-server:
    # Lưu ý: nên bind 127.0.0.1:8761:8761 để chỉ truy cập dashboard Eureka từ máy local
    ports: ['127.0.0.1:8761:8761']
    networks: [cafe-net]

  api-gateway:
    ports: ['8900:8900']
    environment:
      EUREKA_CLIENT_SERVICEURL_DEFAULTZONE: http://eureka-server:8761/eureka
      EUREKA_INSTANCE_LEASE_RENEWAL_INTERVAL_IN_SECONDS: '5'
      EUREKA_INSTANCE_LEASE_EXPIRATION_DURATION_IN_SECONDS: '15'
      SPRING_CLOUD_LOADBALANCER_CACHE_TTL: 5s
    networks: [cafe-net]

  frontend:
    ports: ['8080:8080']
    networks: [cafe-net]
```

### 3.3. Phân biệt vai trò: API Gateway vs Eureka vs Spring Cloud LoadBalancer

- **API Gateway (`api-gateway`, cổng 8900):** Điểm vào duy nhất (Single Entry Point) cho mọi client; chịu trách nhiệm định tuyến theo `Path`/`Method`, xác thực JWT tập trung, giới hạn tốc độ (`RequestRateLimiter`), CORS, gắn `X-Correlation-Id`/`X-Gateway`/`X-Route-Group`, và ẩn topo dịch vụ bên trong `cafe-net`.
- **Eureka Server (`eureka-server`, cổng 8761):** Service Registry lưu trữ danh sách động các instance đang chạy (`serviceId` -> `ip:port`, trạng thái `UP/DOWN`) thông qua cơ chế heartbeat định kỳ.
- **Spring Cloud LoadBalancer (chạy bên trong `api-gateway`):** Client-side load balancer đọc danh sách instance từ `DiscoveryClient` (Eureka) khi gặp URI `lb://<service-id>`, cache tạm danh sách này trong bộ nhớ và phân phối request theo thuật toán mặc định Round-Robin (ví dụ xoay vòng giữa `product-service-1` và `product-service-2`).

### 3.4. Phân tích cửa sổ Failover (Failover Window Math)

Các tham số ảnh hưởng trực tiếp tới thời gian phát hiện sự cố và phục hồi:
- `eureka.client.registry-fetch-interval-seconds: 5` ([application.yml L235](file:///home/hoangclt/Downloads/laptrinhweb/backend/api-gateway/src/main/resources/application.yml#L235)): Gateway kéo registry mới từ Eureka mỗi `5s`.
- `EUREKA_INSTANCE_LEASE_RENEWAL_INTERVAL_IN_SECONDS: 5` và `EUREKA_INSTANCE_LEASE_EXPIRATION_DURATION_IN_SECONDS: 15` ([docker-compose.yml L25–L26](file:///home/hoangclt/Downloads/laptrinhweb/docker-compose.yml#L25-L26)): Service gửi heartbeat mỗi `5s`; nếu mất heartbeat quá `15s`, Eureka đánh dấu lease hết hạn.
- `spring.cloud.loadbalancer.cache.ttl`: Giá trị mặc định của Spring Cloud LoadBalancer `4.1.x` là **`35s`**. Trong dự án này, `docker-compose.yml` ([L27](file:///home/hoangclt/Downloads/laptrinhweb/docker-compose.yml#L27)) đã tối ưu xuống **`5s`** (`SPRING_CLOUD_LOADBALANCER_CACHE_TTL: 5s`).

**So sánh `docker compose stop` (SIGTERM) vs `docker compose kill` (SIGKILL):**
- **Tắt êm (`docker compose stop`, SIGTERM):** Spring Boot chạy `server.shutdown: graceful`, Eureka Client gọi `DELETE /eureka/apps/{app}/{id}` hủy đăng ký ngay lập tức. Thời gian Gateway nhận biết tối đa khoảng `T_fetch (≤ 5s) + T_lb_cache (≤ 5s)` ≈ **5–10 giây** (nếu dùng mặc định `cache.ttl=35s` thì lên tới **40 giây**).
- **Chết đột ngột (`docker compose kill`, SIGKILL):** Container không kịp hủy đăng ký. Thời gian phát hiện tối đa là `T_lease_expire (15s) + T_eviction (mặc định 60s ở Eureka server nếu không hạ) + T_fetch (5s) + T_lb_cache (5s)` — có thể lên tới **25–85 giây** tùy chu kỳ eviction và trạng thái Self-Preservation của Eureka.

**Đề xuất tinh chỉnh thêm (chỉ ở mức tài liệu thiết kế):**
1. Thêm `com.github.ben-manes.caffeine:caffeine` vào `api-gateway` để thay default LoadBalancer cache (khắc phục cảnh báo `LoadBalancerCaffeineWarnLogger` trong log test).
2. Bật `spring.cloud.loadbalancer.health-check` hoặc cấu hình Retry có kiểm soát cho các route `GET` idempotent (`product-service-read`, `store-service-read`) để chuyển sang instance còn lại ngay khi gặp `ConnectException` trong cửa sổ failover.
3. Trên môi trường dev/lab có ít instance, cân nhắc hạ `eureka.server.eviction-interval-timer-in-ms` xuống `5000` để rút ngắn thời gian loại bỏ instance chết do SIGKILL.

### 3.5. Ghi chú trung thực về trạng thái thực thi Docker

> [!NOTE]
> Tại thời điểm hoàn thiện mã nguồn và tài liệu báo cáo này, **Docker daemon trên máy đang dừng (STOPPED)** nên các bước kiểm thử phụ thuộc Docker (`scripts/lab6-ports-check.sh`, `scripts/run-postman.sh`, `scripts/lab6-failure-check.sh`) **chưa được thực thi** và chưa có tệp bằng chứng thực tế trong `docs/evidence/lab6-*.txt`.  
> Các kiểm chứng không cần Docker đã chạy và đạt 100%:
> - `cd backend && mvn -B -pl api-gateway -am test`: **33/33 test PASS** (không lỗi, không bỏ qua).
> - `bash -n scripts/lab6-ports-check.sh scripts/run-postman.sh scripts/lab6-failure-check.sh`: hợp lệ.
> - `python3 -m json.tool postman/cafe-local.postman_environment.json postman/cafe-gateway.postman_collection.json`: hợp lệ.

Khi khởi động Docker daemon, chạy lần lượt các lệnh sau để thu thập đầy đủ bằng chứng:

```bash
docker compose up -d --build
./scripts/lab6-ports-check.sh
./scripts/run-postman.sh
./scripts/lab6-failure-check.sh
```

### 3.6. Danh sách ảnh chụp màn hình cần bổ sung vào báo cáo

- **Ảnh 1:** Kết quả chạy `mvn -B -pl api-gateway -am test` hiển thị `Tests run: 33, Failures: 0, Errors: 0` (bao gồm `GatewayRoutesTest`, `RouteCoverageTest`, `PermissionMatrixTest`).
- **Ảnh 2:** Giao diện Eureka Dashboard (`http://127.0.0.1:8761`) hiển thị `API-GATEWAY`, `PRODUCT-SERVICE` (2 instance), `ORDER-SERVICE`, `STORE-SERVICE`, `USER-SERVICE`, `PAYMENT-SERVICE`, `NOTIFICATION-SERVICE` ở trạng thái `UP`.
- **Ảnh 3:** Kết quả thực thi `./scripts/lab6-ports-check.sh` (`docs/evidence/lab6-ports.txt`) chứng minh các cổng `8810..8820`, `3306`, `6379`, `9092` bị từ chối trên localhost nhưng giao tiếp nội bộ `cafe-net` thành công.
- **Ảnh 4:** Postman / Newman chạy thành công toàn bộ 9 thư mục trong `cafe-gateway.postman_collection.json` (`docs/evidence/lab6-newman-all.txt`), làm nổi bật header `X-Gateway: cafe-api-gateway`, `X-Route-Group: catalog`, `X-Instance-Id`.
- **Ảnh 5:** Kết quả chạy 100 lượt thư mục `Cân bằng tải (Lab 5)` (`docs/evidence/lab6-newman-lb.json`) cho thấy phân bổ request giữa `product-1` và `product-2`.
- **Ảnh 6:** Kết quả `./scripts/lab6-failure-check.sh` (`docs/evidence/lab6-failure.txt`) gồm: 404 Gateway vs Service, `TRACE /api/products` bị chặn, stop/start `order-service` (503 -> 200 kèm số giây phục hồi), và log truy vết cùng một `X-Correlation-Id` trên cả `api-gateway` và `order-service`.
