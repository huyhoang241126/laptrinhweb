# Quy ước backend (đọc trước khi viết service)

Nguồn sự thật API: `docs/api-contract.md` + `frontend/src/types/api.ts`. Java 21, Spring Boot 3.3.5, Maven đa module (`backend/pom.xml`). Package gốc: `com.example.cafe.<service>`.

## 1. Gateway → service: header tin cậy
Gateway xác thực JWT, **xoá** mọi `X-User-*`, `X-Branch-Id`, `X-Table-Id`, `X-Session-Id` do client gửi rồi chèn lại:

| Header | Nội dung | Ghi chú |
|---|---|---|
| `X-User-Id` | `sub` của JWT (số) | không có nếu request ẩn danh (endpoint public) |
| `X-User-Role` | `GUEST/CUSTOMER/WAITER/BARISTA/CASHIER/SHIFT_MANAGER/OWNER` | |
| `X-User-Perms` | CSV quyền, vd `MENU_TOGGLE,TABLE_VIEW` | rỗng nếu không có |
| `X-Branch-Id` | `branchId` trong JWT; nếu ẩn danh: lấy header client hoặc `1` | luôn có |
| `X-Table-Id` | `tableId` (GUEST) | chỉ GUEST |
| `X-Session-Id` | `sessionId` bàn (GUEST) | chỉ GUEST |
| `X-Correlation-Id` | tự sinh nếu thiếu; trả lại ở response | dùng làm `traceId` |

Service **không** tự parse JWT; chỉ tin các header trên (service chỉ truy cập được trong mạng `cafe-net`). Endpoint `/internal/**` không đi qua gateway, bảo vệ bằng header `X-Internal-Secret: ${INTERNAL_SECRET}` (env, mặc định trong `.env`).

### JWT chuẩn (HS256, secret = `JWT_SECRET` base64)
Claim: `sub`=userId, `role`, `perms[]`, `branchId`, `tableId`, `sessionId`, `jti`, `exp`. Access 30 phút (user-service cấp), GUEST 4h không refresh. Refresh token là chuỗi ngẫu nhiên lưu Redis, xoay vòng.

Redis dùng chung: `session:closed:{sessionId}` (store-service SET khi release bàn, TTL ≥ 4h; gateway kiểm → `TOKEN_INVALID`), `auth:blacklist:{jti}` (logout), `auth:refresh:{token}`.

## 2. Lấy principal trong service (copy `CurrentUser` + `HeaderAuthFilter`)
Mẫu tại `backend/user-service/src/main/java/com/example/cafe/user/common/`:
- `CurrentUser` (record: `id, role, perms, branchId, tableId, sessionId`, `has(perm)`, `isGuest()`), `CurrentUser.from(HttpServletRequest)` hoặc `CurrentUserResolver` (inject `CurrentUser` làm tham số controller).
- Kiểm quyền: `user.require("MENU_MANAGE")` ném `ApiException(PERMISSION_DENIED, 403)`; chưa đăng nhập → `UNAUTHORIZED 401`. Không dùng Spring Security trong service khác nếu không cần — chỉ cần `permitAll` + kiểm trong code.
- Khách xem tài nguyên người khác → `ApiException.notFound()` (404, không 403).

## 3. Lỗi: ErrorResponse H3
Mẫu: `common/ApiException.java`, `common/ErrorResponse.java`, `common/GlobalExceptionHandler.java` (copy 3 file này, đổi package).
```java
throw new ApiException("PRODUCT_UNAVAILABLE", 409, "Món hết hàng", Map.of("productIds", ids));
// ApiException(String code, int status, String message, Map<String,Object> details)
ApiException.notFound(); ApiException.validation("msg");  // tiện ích
```
JSON: `{timestamp (ISO có +07:00), status, code, message, path, traceId, fieldErrors:[{field,message}], details|null}` — luôn đủ trường, `[]`/`null` không bỏ. Handler đã xử lý: `ApiException`, `MethodArgumentNotValidException`/`ConstraintViolation`/JSON hỏng → `VALIDATION_FAILED 400`, thiếu `Idempotency-Key` → 400, `Exception` → `INTERNAL_ERROR 500` (không lộ stack). `traceId` = header `X-Correlation-Id`.

## 4. Gọi service khác
- Feign/RestClient qua Eureka (`lb://<service>`), thêm `X-Internal-Secret` và chuyển tiếp `X-Correlation-Id`.
- Đích không phản hồi → `SERVICE_UNAVAILABLE 503`.
- Lỗi từ service đích (ErrorResponse) chuyển nguyên `code/status`.

## 5. Khác
- Phân trang `Page<T>` JSON: `{content,page,size,totalElements,totalPages}` (`common/PageResponse`), size ≤ 100.
- Thời gian trả ra: `OffsetDateTime` múi `+07:00`; DB lưu UTC. Jackson: `write-dates-as-timestamps=false`, `default-property-inclusion=always`.
- Cổng: eureka 8761, gateway 8900, product 8810, user 8811, recommendation 8812, order 8813, notification 8814, store 8815, payment 8816.
- Gateway route theo tiền tố: user (auth, users, admin/staff, admin/permissions, admin/roles, approvals, staff/customers), product (categories, products, option-groups, options, recommendations), order (cart, orders, staff/orders, kds), store (store/**), payment (payments/**), notification (notifications, realtime/stream). Service phải khai báo `spring.application.name` đúng: `user-service`, `product-service`, `order-service`, `store-service`, `payment-service`, `notification-service`.
- `GET /api/staff/orders/**/labels` thuộc order-service.
- Quyền (H2) lưu bảng `role_permissions` của user-service; JWT mang `perms` — service khác chỉ đọc `X-User-Perms`.

## 6. Hợp đồng nội bộ `/internal/**` (đều kiểm `X-Internal-Secret`)
- `user-service`:
  - `POST /internal/approvals/consume` body `{code, purpose, orderId}` → `204` hoặc `403 APPROVAL_INVALID`.
  - `GET /internal/users/{id}` → `{id, fullName, email, phone, role, active}`.
  - `GET /internal/users/by-phone?phone=` → `{id, fullName, phone}` hoặc `404`.
  - `GET /internal/users/by-perm?perm=ORDER_CONFIRM` → `List<Long>` userIds có quyền đó (cho notification-service).
- `product-service`:
  - `POST /internal/products/price-check` body `List<CartLineInput>` → `List<CheckedLine>` (`productId, productName, imageUrl, chosen, quantity, unitPrice, lineTotal, note, available, issue`); nếu sai option ném `422 OPTION_INVALID`, món hết ném `409 PRODUCT_UNAVAILABLE` (details.productIds), option hết ném `409 OPTION_UNAVAILABLE` (details.optionIds). Có query `?strict=true` (mặc định true cho đặt đơn; false cho giỏ hàng trả về `available/issue`).
- `store-service`:
  - `GET /internal/tables/by-token/{qrToken}` → `{tableId, tableName, branchId, sessionId}` (mở phiên nếu bàn chưa có sessionId).
  - `GET /internal/tables/{id}` → `{tableId, tableName, branchId, status, sessionId, mergedIntoId}`.
  - `POST /internal/tables/{id}/order-attached` body `{orderId, sessionId, amountDelta}` → `{tableId, tableName, sessionId}` (chuyển EMPTY/AWAITING_PAYMENT → OCCUPIED, cập nhật openOrderIds & amountDue).
  - `POST /internal/tables/{id}/order-updated` body `{orderId, amountDueDelta, closed}` → `204`.
  - `GET /internal/branches/{id}` → `Branch` (để order-service/payment-service kiểm `isOpenNow`, `vietQr`, `pickup`, `acceptTimeoutMinutes`, địa chỉ/SĐT hoá đơn).
- `order-service`:
  - `GET /internal/orders/{id}` → `Order` (để payment-service lấy số tiền, mã đơn, items in hoá đơn, customerId, tableId).
  - `GET /internal/orders/by-session/{sessionId}` → `List<{id, status, paymentStatus, total}>` (để store-service kiểm release bàn).
  - `POST /internal/orders/move-session` body `{sessionId, toTableId, toTableName}` → `204` (store-service gọi khi chuyển bàn).
  - `POST /internal/orders/{id}/payment-status` body `{paymentStatus, paymentMethod, refundedTotal}` → `204` (payment-service gọi đồng bộ khi thu tiền).

## 7. Kafka Topics (JSON payload dạng `{"type": "...", "data": ..., "meta": {...}}`)
- `order.events`:
  - `order.new`: `data` = `Order` (chỉ đơn PENDING).
  - `order.status`: `data` = `{orderId, code, status, paymentStatus, etaMinutes, reason, updatedAt}`, `meta` = `{customerId, sessionId, tableId}`.
  - `kds.ticket`: `data` = `{action: "ADD"|"UPDATE"|"REMOVE", ticket: KdsTicket}`.
  - `order.cancel_request`: `data` = `{orderId, orderCode, customerId, reason}`.
- `table.events`:
  - `table.status`: `data` = `DiningTable`, `meta` = `{sessionId}`.
  - `table.request_bill`: `data` = `DiningTable`.
- `menu.events`:
  - `menu.availability`: `data` = `{productId, available, unavailableReason}`.
- `payment.events`:
  - `payment.succeeded`: `data` = `Payment`, `meta` = `{orderCode, customerId, sessionId}`.
