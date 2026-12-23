# Lab 7 — Quyền sở hữu dữ liệu (Data Ownership), Sơ đồ DB và Luồng dữ liệu

Tài liệu này mô tả chi tiết mô hình **Database per Service** của hệ thống **Mộc Coffee** dựa trực tiếp trên các file Flyway migration, cấu hình `deploy/mysql/init.sql`, `docker-compose.yml` và mã nguồn Java thực tế.

---

## 1. Bảng phân quyền sở hữu dữ liệu (Data Ownership Matrix)

### 1.1. Các service lõi (Tier 1)

| Service | Schema / DB | DB User | Các bảng / collection chính | Dữ liệu sở hữu | Cột ID tham chiếu chéo (không có FK) | Cột Snapshot (phi chuẩn hoá có chủ đích) |
|---|---|---|---|---|---|---|
| `user-service` | `user_db` (MySQL) | `user_user` | `users`, `permissions`, `role_permissions`, `addresses` | Tài khoản người dùng, mật khẩu hash, vai trò, quyền RBAC, địa chỉ giao hàng | `users.branch_id` → `store_db.branches.id` | — |
| `store-service` | `store_db` (MySQL) | `store_user` | `branches`, `dining_tables`, `reservation` | Thông tin chi nhánh, giờ mở cửa, cấu hình VietQR/ship/pickup, sơ đồ bàn, đặt bàn | `reservation.customer_id` → `user_db.users.id`; `dining_tables.open_order_ids_json` → `order_db.orders.id` | `reservation.customer_name`, `reservation.phone` |
| `product-service` | `product_db` (MySQL) | `product_user` | `categories`, `products`, `option_groups`, `options`, `product_option_groups`, `processed_event` | Danh mục, thực đơn đồ uống, giá gốc, nhóm tuỳ chọn/topping, trạng thái còn hàng | — (chỉ cập nhật projection `rating_avg`, `out_of_stock` qua Kafka) | — |
| `order-service` | `order_db` (MySQL) | `order_user` | `orders`, `order_items`, `order_code_seq`, `order_status_history`, `outbox_event`, `processed_event` | Đơn hàng, chi tiết món, lịch sử trạng thái, chuỗi mã đơn, outbox sự kiện | `orders.branch_id`, `orders.customer_id`, `orders.table_id`, `orders.created_by_id`, `orders.promo_reservation_id`; `order_items.product_id`; `order_status_history.actor_id` | `orders.customer_name`, `orders.customer_phone`, `orders.table_name`, `orders.created_by_name`, `orders.delivery_*`; `order_items.product_name`, `order_items.unit_price`, `order_items.line_total`, `order_items.chosen_json` |
| `payment-service` | `payment_db` (MySQL) | `payment_user` | `payments`, `invoice_seq`, `ewallet_session`, `cash_shift`, `refund`, `bill`, `bill_item`, `outbox_event`, `processed_event` | Giao dịch thanh toán, số hoá đơn, phiên ví điện tử, ca thu ngân, hoàn tiền, tách hoá đơn | `payments.order_id`, `payments.cashier_id`; `ewallet_session.order_id`; `cash_shift.branch_id`, `cash_shift.cashier_id`; `refund.order_id`, `refund.requested_by_id`, `refund.decided_by_id`; `bill.order_id`; `bill_item.order_item_id` | `payments.cashier_name`; `cash_shift.cashier_name`; `refund.order_code`, `refund.requested_by_name`, `refund.decided_by_name` |
| `notification-service` | `notification_db` (MongoDB trong `docker-compose.yml`; MySQL `notification_db` cũng được khởi tạo sẵn trong `init.sql`) | `notification_app` (MongoDB) / `notification_user` (MySQL) | `notifications`, `processed_event` | Thông báo in-app cho người dùng, dấu vết sự kiện đã xử lý (chống trùng) | `notifications.user_id` → `user_db.users.id` | `notifications.title`, `notifications.body`, `notifications.link` |
| `report-service` | `report_db` (MySQL) | `report_migrator` (Flyway DDL) & `report_app` (DML tối thiểu; `audit_log` chỉ `SELECT, INSERT`) | `fact_order`, `fact_order_item`, `fact_payment`, `fact_cogs`, `audit_log`, `processed_event` | Dữ liệu tổng hợp đọc (CQRS read model): doanh thu, số lượng bán, giá vốn COGS, nhật ký kiểm toán bất biến | `fact_order.order_id`, `branch_id`, `customer_id`; `fact_order_item.order_id`, `product_id`; `fact_payment.payment_id`, `order_id`; `fact_cogs.order_id`, `product_id`; `audit_log.actor_id`, `entity_id` | `fact_order.order_code`, `fact_order_item.product_name`, `audit_log.actor_name`, `audit_log.actor_role` |
| `recommendation-service` | Hiện **chưa dùng datasource/Flyway** (lưu state gợi ý trên Redis + đọc Kafka `order.events`); `recommendation_db` đã được cấp phát sẵn trong `deploy/mysql/init.sql` cho Tier 3 quiz | `recommendation_user` (pre-provisioned) | — (Redis keys + in-memory/Redis co-occurrence) | Gợi ý đồ uống, xu hướng phổ biến, ghép cặp mua cùng | `productId`, `userId` trong Redis | — |

### 1.2. Các service mở rộng (Tier 2 / Tier 3 — tóm tắt)

| Service | Tier | Schema | DB User | Các bảng chính | Cột ID tham chiếu chéo (không FK) |
|---|---|---|---|---|---|
| `inventory-service` | Tier 2 | `inventory_db` | `inventory_user` | `ingredient`, `supplier`, `purchase_receipt`, `purchase_receipt_line`, `ingredient_batch`, `recipe`, `recipe_line`, `option_adjustment`, `stock_movement`, `stocktake`, `stocktake_line`, `stock_alert`, `consumed_order`, `outbox_event`, `processed_event` | `recipe.product_id`, `option_adjustment.option_id`, `stock_movement.order_id`, `consumed_order.order_id`, `purchase_receipt.created_by`, `stocktake.created_by/confirmed_by`, `stock_alert.acknowledged_by` |
| `marketing-service` | Tier 2 | `marketing_db` | `marketing_user` | `loyalty_account`, `points_ledger`, `loyalty_order`, `voucher`, `voucher_redemption`, `promotion_reservation`, `reward`, `review`, `review_photo`, `review_case`, `marketing_settings`, `campaign`, `campaign_delivery`, `outbox_event`, `processed_event` | `user_id`, `owner_user_id`, `order_id`, `product_id` (snapshot: `customer_name`, `customer_phone`, `user_name`, `order_code`) |
| `hr-service` | Tier 3 | `hr_db` | `hr_user` | `staff_profile`, `schedule_slot`, `swap_request`, `attendance`, `payroll_line`, `outbox_event`, `processed_event` | `user_id`, `from_user_id`, `to_user_id`, `decided_by` (snapshot: `staff_profile.full_name`, `role`, `phone`) |

---

## 2. Sơ đồ ER theo từng Service (strictly from Flyway SQL)

> Quy ước: Mọi quan hệ (đường nối) chỉ tồn tại giữa các bảng **trong cùng một schema**. Các cột ID trỏ sang service khác đều được chú thích `"id tham chiếu, không có khoá ngoại"`.

### 2.1. `user-service` (`user_db`)

```mermaid
erDiagram
    users {
        BIGINT id PK
        VARCHAR full_name
        VARCHAR email UK
        VARCHAR password_hash
        VARCHAR phone UK
        VARCHAR role
        VARCHAR status
        DATE birthday
        VARCHAR dietary_prefs
        BIGINT hourly_rate
        VARCHAR tier
        INT points
        BIGINT branch_id "id tham chiếu, không có khoá ngoại"
        DATETIME created_at
        DATETIME updated_at
    }
    permissions {
        VARCHAR code PK
        VARCHAR description
    }
    role_permissions {
        VARCHAR role PK
        VARCHAR permission PK
    }
    addresses {
        BIGINT id PK
        BIGINT user_id "FK logic tới users.id"
        VARCHAR label
        VARCHAR recipient
        VARCHAR phone
        VARCHAR line1
        VARCHAR ward
        VARCHAR district
        VARCHAR city
        DOUBLE lat
        DOUBLE lng
        BOOLEAN is_default
    }
    users ||--o{ addresses : "sở hữu (cùng schema)"
```

### 2.2. `store-service` (`store_db`)

```mermaid
erDiagram
    branches {
        BIGINT id PK
        VARCHAR name
        VARCHAR address
        VARCHAR phone
        DOUBLE lat
        DOUBLE lng
        TEXT opening_hours_json
        TEXT viet_qr_json
        TEXT shipping_json
        TEXT pickup_json
        INT accept_timeout_minutes
        DATETIME updated_at
    }
    dining_tables {
        BIGINT id PK
        BIGINT branch_id FK
        VARCHAR name
        VARCHAR zone
        INT seats
        VARCHAR status
        INT x
        INT y
        VARCHAR qr_token UK
        BIGINT merged_into_id
        VARCHAR session_id
        TEXT open_order_ids_json "id tham chiếu, không có khoá ngoại"
        BIGINT amount_due
        DATETIME opened_at
        DATETIME created_at
        DATETIME updated_at
    }
    reservation {
        BIGINT id PK
        VARCHAR code UK
        BIGINT branch_id FK
        BIGINT table_id FK
        BIGINT customer_id "id tham chiếu, không có khoá ngoại"
        VARCHAR customer_name "snapshot"
        VARCHAR phone "snapshot"
        INT party_size
        DATETIME start_at
        INT duration_minutes
        VARCHAR status
        VARCHAR note
        DATETIME created_at
    }
    branches ||--o{ dining_tables : "fk_table_branch"
    branches ||--o{ reservation : "fk_reservation_branch"
    dining_tables ||--o{ reservation : "fk_reservation_table"
```

### 2.3. `product-service` (`product_db`)

```mermaid
erDiagram
    categories {
        BIGINT id PK
        VARCHAR name UK
        VARCHAR slug UK
        INT sort_order
        BOOLEAN active
    }
    products {
        BIGINT id PK
        VARCHAR name
        VARCHAR name_search
        VARCHAR slug UK
        VARCHAR short_description
        TEXT description
        VARCHAR image_url
        BIGINT category_id FK
        BIGINT base_price
        VARCHAR dietary_tags
        VARCHAR flavor_tags
        INT caffeine_mg
        INT prep_seconds
        BOOLEAN manual_available
        BOOLEAN out_of_stock
        DOUBLE rating_avg
        INT rating_count
        INT popularity_score
        BOOLEAN active
        DATETIME created_at
        DATETIME updated_at
    }
    option_groups {
        BIGINT id PK
        VARCHAR code UK
        VARCHAR name
        VARCHAR selection_type
        BOOLEAN required
        INT min_select
        INT max_select
        INT sort_order
    }
    options {
        BIGINT id PK
        BIGINT group_id FK
        VARCHAR name
        BIGINT extra_price
        BOOLEAN available
        BOOLEAN stock_unavailable
        BOOLEAN is_default
        INT sort_order
    }
    product_option_groups {
        BIGINT product_id PK, FK
        BIGINT group_id PK, FK
        INT sort_order
    }
    processed_event {
        VARCHAR event_id PK
        VARCHAR consumer PK
        DATETIME processed_at
    }
    categories ||--o{ products : "fk_product_category"
    option_groups ||--o{ options : "fk_option_group"
    products ||--o{ product_option_groups : "fk_pog_product"
    option_groups ||--o{ product_option_groups : "fk_pog_group"
```

### 2.4. `order-service` (`order_db`)

```mermaid
erDiagram
    orders {
        BIGINT id PK
        VARCHAR code UK
        BIGINT branch_id "id tham chiếu, không có khoá ngoại"
        VARCHAR channel
        VARCHAR service_type
        VARCHAR status
        VARCHAR payment_status
        VARCHAR payment_method
        BIGINT customer_id "id tham chiếu, không có khoá ngoại"
        VARCHAR customer_name "snapshot từ user-service"
        VARCHAR customer_phone "snapshot từ user-service"
        BIGINT table_id "id tham chiếu, không có khoá ngoại"
        VARCHAR table_name "snapshot từ store-service"
        VARCHAR session_id
        DATETIME pickup_at
        TEXT delivery_json "snapshot địa chỉ giao"
        VARCHAR delivery_recipient "snapshot"
        VARCHAR delivery_phone "snapshot"
        VARCHAR delivery_address "snapshot"
        DOUBLE delivery_lat
        DOUBLE delivery_lng
        DOUBLE delivery_distance_km
        VARCHAR promo_reservation_id "id tham chiếu, không có khoá ngoại"
        BIGINT subtotal
        VARCHAR voucher_code
        BIGINT voucher_discount
        INT points_used
        BIGINT points_discount
        BIGINT delivery_fee
        BIGINT total
        BIGINT refunded_total
        TEXT note
        INT eta_minutes
        VARCHAR reason
        BIGINT created_by_id "id tham chiếu, không có khoá ngoại"
        VARCHAR created_by_name "snapshot"
        BIGINT payment_version
        BIGINT version
        DATETIME created_at
        DATETIME confirmed_at
        DATETIME ready_at
        DATETIME completed_at
        DATETIME updated_at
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
        VARCHAR note
        VARCHAR prep_status
    }
    order_status_history {
        BIGINT id PK
        BIGINT order_id "cùng schema orders.id"
        VARCHAR from_status
        VARCHAR to_status
        VARCHAR reason
        BIGINT actor_id "id tham chiếu, không có khoá ngoại"
        DATETIME created_at
    }
    order_code_seq {
        DATE seq_date PK
        INT last_seq
    }
    outbox_event {
        BIGINT id PK
        VARCHAR event_id UK
        VARCHAR topic
        VARCHAR partition_key
        VARCHAR event_type
        JSON payload_json
        DATETIME created_at
        DATETIME sent_at
    }
    processed_event {
        VARCHAR event_id PK
        VARCHAR consumer PK
        DATETIME processed_at
    }
    orders ||--o{ order_items : "fk_order_items_order"
    orders ||--o{ order_status_history : "lịch sử trạng thái"
```

### 2.5. `payment-service` (`payment_db`)

```mermaid
erDiagram
    payments {
        BIGINT id PK
        BIGINT order_id "id tham chiếu, không có khoá ngoại"
        BIGINT bill_id "cùng schema bill.id"
        VARCHAR method
        BIGINT amount
        BIGINT tendered
        BIGINT change_amount
        VARCHAR status
        VARCHAR reference
        DATETIME paid_at
        BIGINT cashier_id "id tham chiếu, không có khoá ngoại"
        VARCHAR cashier_name "snapshot"
        BIGINT shift_id "cùng schema cash_shift.id"
        VARCHAR invoice_number UK
        BIGINT payment_version
        DATETIME created_at
    }
    ewallet_session {
        BIGINT id PK
        BIGINT payment_id "cùng schema payments.id"
        BIGINT order_id "id tham chiếu, không có khoá ngoại"
        VARCHAR provider
        VARCHAR checkout_path
        VARCHAR status
        DATETIME expires_at
        DATETIME created_at
    }
    cash_shift {
        BIGINT id PK
        BIGINT branch_id "id tham chiếu, không có khoá ngoại"
        BIGINT cashier_id "id tham chiếu, không có khoá ngoại"
        VARCHAR cashier_name "snapshot"
        VARCHAR status
        DATETIME opened_at
        DATETIME closed_at
        BIGINT opening_float
        BIGINT cash_in
        BIGINT cash_refunded
        BIGINT expected_cash
        BIGINT counted_cash
        BIGINT variance
        INT order_count
        VARCHAR note
    }
    refund {
        BIGINT id PK
        BIGINT order_id "id tham chiếu, không có khoá ngoại"
        VARCHAR order_code "snapshot"
        BIGINT amount
        VARCHAR reason
        VARCHAR status
        VARCHAR method
        BIGINT requested_by_id "id tham chiếu, không có khoá ngoại"
        VARCHAR requested_by_name "snapshot"
        BIGINT decided_by_id "id tham chiếu, không có khoá ngoại"
        VARCHAR decided_by_name "snapshot"
        VARCHAR decision_note
        DATETIME created_at
        DATETIME decided_at
    }
    bill {
        BIGINT id PK
        BIGINT order_id "id tham chiếu, không có khoá ngoại"
        VARCHAR label
        BIGINT amount
        BOOLEAN paid
        DATETIME created_at
    }
    bill_item {
        BIGINT id PK
        BIGINT bill_id FK
        BIGINT order_item_id "id tham chiếu, không có khoá ngoại"
    }
    invoice_seq {
        DATE seq_date PK
        INT last_seq
    }
    outbox_event {
        BIGINT id PK
        VARCHAR event_id UK
        VARCHAR topic
        VARCHAR partition_key
        VARCHAR event_type
        JSON payload_json
        DATETIME created_at
        DATETIME sent_at
    }
    processed_event {
        VARCHAR event_id PK
        VARCHAR consumer PK
        DATETIME processed_at
    }
    bill ||--o{ bill_item : "fk_bill_item_bill"
```

### 2.6. `notification-service` (`notification_db`)

> Lưu ý: Trong `docker-compose.yml`, `notification-service` dùng MongoDB (`notification_db`, user `notification_app`) theo hướng Polyglot Persistence; đồng thời `deploy/mysql/init.sql` vẫn cấp phát sẵn `notification_db` / `notification_user`. Cấu trúc dữ liệu logic gồm 2 collection/bảng:

```mermaid
erDiagram
    notifications {
        STRING_OR_BIGINT id PK
        BIGINT user_id "id tham chiếu, không có khoá ngoại"
        VARCHAR type
        VARCHAR title
        TEXT body
        VARCHAR link
        BOOLEAN is_read
        DATETIME created_at
    }
    processed_event {
        VARCHAR event_id PK
        VARCHAR consumer PK
        DATETIME processed_at
    }
```

### 2.7. `report-service` (`report_db`)

```mermaid
erDiagram
    fact_order {
        BIGINT order_id PK "id tham chiếu, không có khoá ngoại"
        VARCHAR order_code
        BIGINT branch_id "id tham chiếu, không có khoá ngoại"
        VARCHAR channel
        VARCHAR payment_method
        VARCHAR status
        VARCHAR payment_status
        BIGINT customer_id "id tham chiếu, không có khoá ngoại"
        BIGINT subtotal
        BIGINT voucher_discount
        BIGINT points_discount
        BIGINT delivery_fee
        BIGINT total
        BIGINT refunded_total
        DATETIME completed_at
        DATE order_date
        INT order_hour
        DATETIME last_event_at
    }
    fact_order_item {
        BIGINT id PK
        BIGINT order_id "id tham chiếu, không có khoá ngoại"
        BIGINT product_id "id tham chiếu, không có khoá ngoại"
        VARCHAR product_name "snapshot"
        INT quantity
        BIGINT line_total
    }
    fact_payment {
        BIGINT payment_id PK "id tham chiếu, không có khoá ngoại"
        BIGINT order_id "id tham chiếu, không có khoá ngoại"
        VARCHAR method
        BIGINT amount
        DATETIME paid_at
    }
    fact_cogs {
        BIGINT id PK
        BIGINT order_id "id tham chiếu, không có khoá ngoại"
        BIGINT product_id "id tham chiếu, không có khoá ngoại"
        BIGINT cost
        DATETIME consumed_at
    }
    audit_log {
        BIGINT id PK
        DATETIME at
        BIGINT actor_id "id tham chiếu, không có khoá ngoại"
        VARCHAR actor_name "snapshot"
        VARCHAR actor_role
        VARCHAR action
        VARCHAR entity_type
        VARCHAR entity_id "id tham chiếu, không có khoá ngoại"
        JSON before_json
        JSON after_json
        VARCHAR reason
        VARCHAR trace_id
    }
    processed_event {
        VARCHAR event_id PK
        VARCHAR consumer PK
        DATETIME processed_at
    }
```

---

## 3. Sơ đồ luồng dữ liệu liên service (strictly from Java code)

### 3.1. Luồng đồng bộ qua `@FeignClient` (HTTP nội bộ `/internal/**`)

```mermaid
flowchart LR
    subgraph Core["Tier 1 — Core Services"]
        US["user-service"]
        SS["store-service"]
        PS["product-service"]
        OS["order-service"]
        PYS["payment-service"]
        NS["notification-service"]
        RCS["recommendation-service"]
    end

    subgraph Ext["Tier 2/3 — Extended Services"]
        IS["inventory-service"]
        MS["marketing-service"]
        HS["hr-service"]
    end

    US -->|"POST /internal/tables/session"| SS

    SS -->|"POST /internal/orders/tables/reassign\nGET /internal/orders/table-summaries\nGET /internal/orders/pickup-load"| OS

    OS -->|"POST /internal/products/resolve\nPOST /internal/products/summaries"| PS
    OS -->|"GET /internal/branches/{id}/order-context\nGET /internal/delivery/quote\nGET /internal/tables/by-token/{qrToken}\nGET /internal/tables/{id}\nPOST /internal/tables/{id}/order-attached\nPOST /internal/tables/{id}/order-updated"| SS
    OS -->|"GET /internal/users/{id}\nGET /internal/users/by-phone\nPOST /internal/approvals/consume"| US
    OS -->|"POST /internal/promotions/preview|reserve\nPOST /internal/promotions/{id}/commit|release"| MS

    PYS -->|"GET /internal/orders/{id}\nPOST /internal/orders/{id}/payment-status"| OS
    PYS -->|"GET /internal/branches/{id}/payment-config"| SS
    PYS -->|"GET /internal/users/{id}\nPOST /internal/approvals/consume"| US

    NS -->|"GET /internal/orders/{id}/kds-ticket"| OS
    NS -->|"GET /internal/users/by-permission"| US

    RCS -->|"POST /internal/products/summaries\nPOST /internal/products/query"| PS

    IS -->|"GET /internal/orders/{id}"| OS
    MS -->|"GET /internal/orders/{id}"| OS
    MS -->|"GET /internal/users/{id}"| US
    HS -->|"GET /internal/users/staff"| US
```

### 3.2. Luồng bất đồng bộ qua Apache Kafka (`com.cafe.events.Topics`)

Tất cả 10 topic nghiệp vụ trong `backend/cafe-events/src/main/java/com/cafe/events/Topics.java` (mỗi topic đều có `.DLT` đi kèm):

```mermaid
flowchart LR
    subgraph Publishers["Producers / Outbox Publishers"]
        P_OS["order-service"]
        P_PYS["payment-service"]
        P_PS["product-service"]
        P_SS["store-service"]
        P_US["user-service"]
        P_IS["inventory-service"]
        P_MS["marketing-service"]
        P_HS["hr-service"]
    end

    subgraph Kafka["Kafka Topics (cafe-events)"]
        T_ORD[["order.events"]]
        T_PAY[["payment.events"]]
        T_INV[["inventory.events"]]
        T_TBL[["table.events"]]
        T_MENU[["menu.events"]]
        T_USR[["user.events"]]
        T_REV[["review.events"]]
        T_CMP[["campaign.events"]]
        T_HR[["hr.events"]]
        T_AUD[["audit.events"]]
    end

    subgraph Consumers["@KafkaListener Consumers"]
        C_OS["order-service\n(PaymentEventConsumer)"]
        C_PYS["payment-service\n(OrderEventConsumer)"]
        C_PS["product-service\n(InventoryAndReviewConsumer)"]
        C_NS["notification-service\n(RealtimeKafkaConsumer)"]
        C_RS["report-service\n(ReportEventConsumer)"]
        C_RCS["recommendation-service\n(RecommendationKafkaListener)"]
        C_IS["inventory-service\n(OrderEventConsumer)"]
        C_MS["marketing-service\n(MarketingEventConsumer)"]
        C_HS["hr-service\n(UserEventConsumer)"]
    end

    %% Publishing
    P_OS --> T_ORD
    P_OS --> T_AUD
    P_PYS --> T_PAY
    P_PYS --> T_AUD
    P_PS --> T_MENU
    P_PS --> T_AUD
    P_SS --> T_TBL
    P_SS --> T_AUD
    P_US --> T_USR
    P_US --> T_AUD
    P_IS --> T_INV
    P_IS --> T_AUD
    P_MS --> T_REV
    P_MS --> T_CMP
    P_HS --> T_HR

    %% Consuming
    T_ORD --> C_PYS
    T_ORD --> C_NS
    T_ORD --> C_RS
    T_ORD --> C_RCS
    T_ORD --> C_IS
    T_ORD --> C_MS

    T_PAY --> C_OS
    T_PAY --> C_NS
    T_PAY --> C_RS
    T_PAY --> C_MS

    T_INV --> C_PS
    T_INV --> C_NS
    T_INV --> C_RS

    T_TBL --> C_NS
    T_MENU --> C_NS
    T_USR --> C_HS

    T_REV --> C_PS
    T_REV --> C_NS

    T_CMP --> C_NS
    T_HR --> C_NS
    T_AUD --> C_RS
```
