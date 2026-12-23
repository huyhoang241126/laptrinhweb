# Kiến trúc Hệ thống — Mộc Coffee Microservices

## 1. Sơ đồ kiến trúc tổng thể

```mermaid
flowchart LR
    Client["Trình duyệt / Điện thoại QR"] --> Nginx["frontend (Nginx :8080)"]
    Nginx -->|"/ (SPA React)"| Client
    Nginx -->|"/api/** & SSE"| GW["api-gateway (:8900)\nJWT · RateLimit · CORS · Features"]

    GW --> EUREKA["eureka-server (:8761)"]
    GW -->|"lb://"| US["user-service (:8811)"]
    GW -->|"lb://"| SS["store-service (:8815)"]
    GW -->|"lb:// (x2)"| PS["product-service-1/2 (:8810)"]
    GW -->|"lb://"| OS["order-service (:8813)"]
    GW -->|"lb://"| PAY["payment-service (:8816)"]
    GW -->|"lb://"| NS["notification-service (:8814)\nSSE + rt:fanout"]
    GW -->|"lb://"| RS["recommendation-service (:8812)"]
    GW -->|"lb://"| RPT["report-service (:8819)"]

    US & SS & PS & OS & PAY & NS & RPT --> MYSQL[("MySQL 8.4\n1 schema / service")]
    GW & US & SS & PS & OS & PAY & NS & RS & RPT --> REDIS[("Redis 7.4\nCache · Cart · Idem · Lock · Pub/Sub")]
    US & SS & PS & OS & PAY --> KAFKA(("Kafka KRaft 3.8.1\n10 topics + 10 .DLT"))
    KAFKA --> NS & OS & RS & RPT
```

---

## 2. Cách chia 3 tầng (`APP_TIER` & Compose profiles)

```mermaid
flowchart TD
    T1["Tầng 1 (APP_TIER=1, mặc định)\n10 service + 2x product-service + frontend\n(~6 GB RAM)"]
    T2["Tầng 2 (APP_TIER=2, profile: extended)\n+ inventory-service (8817)\n+ marketing-service (8818)\n+ delivery, refunds, shifts, finance, audit"]
    T3["Tầng 3 (APP_TIER=3, profile: full)\n+ hr-service (8820)\n+ groupOrder, reservations, multiBranch, split bill, quiz"]
    T1 --> T2 --> T3
```

Mỗi service công bố danh sách cờ tính năng trong Eureka metadata (`eureka.instance.metadata-map.features`). `api-gateway` tổng hợp danh sách 13 service (`UP`/`DOWN`) và 18 cờ tính năng tại `GET /api/system/features` (cache 10 giây). Mọi yêu cầu gọi tới đường dẫn của tầng chưa bật đều nhận `503 FEATURE_UNAVAILABLE`.

---

## 3. Chuỗi tạo đơn (`POST /api/orders` — B5.6)

```mermaid
sequenceDiagram
    participant C as Khách (QR/Pickup)
    participant GW as api-gateway
    participant OS as order-service
    participant R as Redis
    participant SS as store-service
    participant PS as product-service
    participant DB as order_db
    participant K as Kafka (order.events)

    C->>GW: POST /api/orders (Bearer + Idempotency-Key)
    GW->>OS: Forward + X-User-* + X-Internal-Secret
    OS->>R: SET NX idem:{userKey}:{key} (SHA-256, TTL 24h)
    OS->>SS: GET /internal/branches/{id}/order-context & /tables/by-token
    OS->>R: Lua INCR pickup:slot:... (nếu PICKUP, chặn trần SLOT_FULL)
    OS->>PS: POST /internal/products/resolve (giá & kiểm tra tuỳ chọn)
    OS->>DB: TX: Lưu orders + order_items + status_history + outbox_event
    OS->>R: Xoá giỏ cart:{ownerKey}, lưu response idempotency (DONE)
    OS-->>C: 201 Order
    Note over OS,K: OutboxRelay (500ms, SKIP LOCKED) gửi EventEnvelope ORDER_CREATED
    OS->>K: order.events (ORDER_CREATED)
```

---

## 4. Chuỗi thanh toán VietQR & Ví điện tử giả lập

```mermaid
sequenceDiagram
    participant U as Thu ngân / Khách
    participant GW as api-gateway
    participant PAY as payment-service
    participant OS as order-service
    participant SS as store-service
    participant DB as payment_db
    participant K as Kafka (payment.events)

    U->>GW: GET /api/payments/orders/{id}/vietqr
    GW->>PAY: Forward
    PAY->>OS: GET /internal/orders/{id}
    PAY->>SS: GET /internal/branches/{id}/payment-config (cache 10p)
    PAY-->>U: VietQrPayload (EMVCo TLV + CRC16/CCITT-FALSE)

    U->>GW: POST /api/payments/orders/{id}/vietqr/confirm (hoặc /pay CASH)
    GW->>PAY: Forward + Idempotency-Key
    PAY->>DB: TX: Lưu Payment + Invoice (HD-yyMMdd-NNNN) + outbox_event
    PAY->>OS: POST /internal/orders/{id}/payment-status (kèm version)
    PAY-->>U: 200 Payment (invoiceNumber)
    PAY->>K: OutboxRelay -> payment.events (PAYMENT_COMPLETED)
    K->>OS: Consumer idempotent cập nhật paymentStatus (bù nếu gọi đồng bộ lỗi)
    K->>RPT: report-service upsert fact_payment & fact_order
```

---

## 5. Luồng sự kiện Kafka (B9)

```mermaid
flowchart LR
    OS["order-service\n(Outbox)"] -->|"order.events"| NS["notification-service\n(SSE + hộp thư)"]
    OS -->|"order.events"| RS["recommendation-service\n(Redis ZSET)"]
    OS -->|"order.events"| RPT["report-service\n(fact_order)"]

    PAY["payment-service\n(Outbox)"] -->|"payment.events"| OS2["order-service\n(paymentStatus)"]
    PAY -->|"payment.events"| RPT
    PAY -->|"payment.events"| NS

    SS["store-service"] -->|"table.events"| NS
    PS["product-service"] -->|"menu.events"| NS
    US["user-service"] -->|"user.events"| RPT
    US & SS & PS & PAY -->|"audit.events"| RPT

    NS & OS2 & RS & RPT -.->|"Retry 1s/2s/4s thất bại"| DLT[("*.events.DLT\n(14 ngày)")]
```

---

## 6. Bảng mô tả các service (Tầng 1 đã triển khai)

| Service | Cổng | Schema MySQL | Topic phát | Topic nhận | Feign gọi đi | Feign nhận vào (`/internal/**`) |
|---|---|---|---|---|---|---|
| `eureka-server` | 8761 | — | — | — | — | — |
| `api-gateway` | 8900 | — | — | — | — (route `lb://`) | — (chặn `/internal/**`) |
| `user-service` | 8811 | `user_db` (`user_user`) | `user.events`, `audit.events` | — | `store-service`: `POST /internal/tables/session` | `/internal/approvals/consume`, `/internal/users/{id}`, `/by-phone`, `/by-permission`, `/staff` |
| `store-service` | 8815 | `store_db` (`store_user`) | `table.events`, `audit.events` | — | `order-service`: `reassign`, `table-summaries`, `pickup-load` | `/internal/tables/session`, `/by-token/{qr}`, `/{id}`, `/branches/{id}/order-context`, `/payment-config`, `/delivery/quote` |
| `product-service` (x2) | 8810 | `product_db` (`product_user`) | `menu.events`, `audit.events` | — | — | `/internal/products/resolve`, `/summaries`, `/query` |
| `order-service` | 8813 | `order_db` (`order_user`) | `order.events` (Outbox) | `payment.events` | `product-service` (`resolve`, `summaries`), `store-service` (`order-context`, `tables`), `user-service` (`approvals/consume`) | `/internal/orders/{id}`, `/kds-ticket`, `/by-session/{id}`, `/tables/reassign`, `/table-summaries`, `/pickup-load`, `/{id}/payment-status` |
| `payment-service` | 8816 | `payment_db` (`payment_user`) | `payment.events`, `audit.events` (Outbox) | — | `order-service` (`GET /{id}`, `POST /{id}/payment-status`), `store-service` (`payment-config`) | — |
| `notification-service` | 8814 | MongoDB `notification_db` (`notification_app`, từ Lab 8) | — | `order.events`, `table.events`, `menu.events`, `payment.events`, `inventory.events`, `review.events`, `hr.events`, `campaign.events` | `order-service` (`kds-ticket`), `user-service` (`by-permission`) | `/internal/admin/consumers/{id}/pause\|resume`, `/internal/admin/dlt` (khi `DEMO_ENDPOINTS=true`) |
| `recommendation-service` | 8812 | — (Redis) | — | `order.events` | `product-service` (`summaries`, fallback `[]`) | — |
| `report-service` | 8819 | `report_db` (`report_migrator` + `report_app`) | — | `order.events`, `payment.events`, `inventory.events`, `audit.events` | — (chỉ đọc từ bảng fact) | `/internal/reports/rebuild` |
| `inventory-service` (Tầng 2) | 8817 | `inventory_db` (`inventory_user`) | `inventory.events`, `audit.events` (Outbox) | `order.events` | `order-service`: `GET /internal/orders/{id}` | — |
| `marketing-service` (Tầng 2 & 3) | 8818 | `marketing_db` (`marketing_user`) | `review.events`, `campaign.events` (Outbox) | `order.events`, `payment.events` | `order-service`: `GET /internal/orders/{id}` | `/internal/promotions/preview`, `/reserve`, `/{id}/commit`, `/{id}/release` |
| `hr-service` (Tầng 3) | 8820 | `hr_db` (`hr_user`) | `hr.events` (Outbox) | `user.events` | `user-service`: `GET /internal/users/staff` | — |

