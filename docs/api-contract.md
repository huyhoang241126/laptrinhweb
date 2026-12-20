# Hợp đồng API Frontend ↔ Backend (Tầng 1)

Nguồn sự thật: mọi kiểu dữ liệu ở `frontend/src/types/api.ts` (H3, nguyên văn). Mâu thuẫn thì hợp đồng thắng. Backend dùng Java record cùng tên trường.

## H1. Quy ước chung
- Gateway `http://localhost:8900`, tiền tố `/api`. JSON UTF-8, camelCase, enum SNAKE_CASE.
- Tiền: số nguyên VND. Thời gian ISO-8601 có múi giờ (`+07:00`); ngày `YYYY-MM-DD`; giờ `HH:mm`; thứ 1 (Hai)..7 (CN).
- `id` số nguyên; mã công khai là chuỗi (code đơn `MC-261218-0007`, qrToken, itemKey).
- `Authorization: Bearer <accessToken>`. Chi nhánh mặc định 1 (header `X-Branch-Id`).
- Phân trang `?page=0&size=20&sort=createdAt,desc` → `Page<T>`, size ≤ 100.
- Request: `Idempotency-Key` (UUID) bắt buộc với tạo đơn, mọi POST thanh toán/hoàn tiền; `X-Correlation-Id` tuỳ chọn.
- Response: `X-Correlation-Id`, `X-Instance-Id`, `X-RateLimit-Remaining`, `Retry-After` khi 429, `Idempotent-Replay: true` khi phát lại.
- Lỗi: luôn `ErrorResponse`, frontend xử lý theo `code`. Danh sách rỗng `[]`; trường không áp dụng `null` (không bỏ khỏi JSON).
- `/internal/**` chỉ service gọi nhau (`X-Internal-Secret`), gateway không route.
- Upload multipart, ≤ 2 MB, jpeg/png/webp. Chỉ được thêm trường mới; URL không đánh phiên bản.

## H2. Vai trò & quyền
Vai trò: GUEST (JWT 4h, gắn tableId+sessionId, không refresh), CUSTOMER, WAITER, BARISTA, CASHIER, SHIFT_MANAGER, OWNER (seed). JWT mang `perms` + `branchId`; backend kiểm theo quyền, frontend ẩn UI theo `perms`.

Quyền mặc định (✓): 
| Quyền | WAITER | BARISTA | CASHIER | SHIFT_MANAGER | OWNER |
|---|---|---|---|---|---|
| MENU_TOGGLE, ORDER_VIEW_ALL, ORDER_HANDOVER, TABLE_VIEW, HR_SELF | ✓ | ✓ | ✓ | ✓ | ✓ |
| MENU_MANAGE, INVENTORY_MANAGE, REPORT_VIEW, REPORT_FINANCE, HR_MANAGE, STAFF_MANAGE, AUDIT_VIEW, CRM_MANAGE, VOUCHER_MANAGE, CONFIG_MANAGE | | | | | ✓ |
| ORDER_POS_CREATE, ORDER_CONFIRM, TABLE_MANAGE, RESERVATION_MANAGE | ✓ | | ✓ | ✓ | ✓ |
| ORDER_KDS | | ✓ | | ✓ | ✓ |
| PAYMENT_TAKE, SHIFT_OPERATE, CASH_DRAWER_OPEN | | | ✓ | ✓ | ✓ |
| REFUND_EXECUTE, APPROVAL_ISSUE, SHIFT_VIEW_ALL, SCHEDULE_MANAGE | | | | ✓ | ✓ |
| REVIEW_MODERATE | | | | ✓ | ✓ |

- Chủ quán sửa quyền 4 vai trò nhân viên qua `PUT /api/admin/roles/{role}/permissions`; hiệu lực ở lần refresh token kế tiếp. FE gặp 403 `PERMISSION_DENIED` → refresh token 1 lần, thử lại 1 lần.
- Mã xác nhận 6 số, sống 5 phút, 1 lần, gắn purpose + orderId. Thiếu → 403 `APPROVAL_REQUIRED`; sai/hết hạn/đã dùng → 403 `APPROVAL_INVALID`.
- Khách truy cập tài nguyên người khác → 404 `NOT_FOUND` (không 403).
- GUEST chỉ đặt kênh QR_TABLE cho đúng bàn của mình, chỉ thấy đơn trong phiên bàn, không có điểm/voucher/địa chỉ/đánh giá.

## H4. Mã lỗi (ErrorCode ở `types/api.ts`)
| Mã | HTTP | Khi nào |
|---|---|---|
| VALIDATION_FAILED | 400 | Sai body/tham số (fieldErrors); thiếu Idempotency-Key |
| UNAUTHORIZED | 401 | Thiếu token |
| TOKEN_EXPIRED | 401 | Access token hết hạn → FE refresh rồi thử lại |
| TOKEN_INVALID | 401 | Token hỏng/thu hồi, phiên bàn đã đóng, refresh token dùng lại |
| BAD_CREDENTIALS | 401 | Sai tài khoản/mật khẩu |
| PERMISSION_DENIED | 403 | Thiếu quyền / sai kênh / GUEST sai bàn |
| ACCOUNT_DISABLED | 403 | Tài khoản khoá |
| APPROVAL_REQUIRED / APPROVAL_INVALID | 403 | Xem H2 |
| NOT_FOUND | 404 | Không có hoặc của người khác |
| TABLE_TOKEN_INVALID | 404 | qrToken sai/đã đổi |
| EMAIL_TAKEN, PHONE_TAKEN, CONFLICT | 409 | Trùng email/SĐT; xung đột khác (xoá danh mục còn món) |
| IDEMPOTENCY_KEY_REUSED | 422 | Cùng key khác body |
| RATE_LIMITED | 429 | Có Retry-After |
| INTERNAL_ERROR | 500 | Không lộ stack trace |
| SERVICE_UNAVAILABLE | 503 | Service phụ thuộc không phản hồi |
| FEATURE_UNAVAILABLE | 503 | Module tầng cao chưa chạy |
| PRODUCT_UNAVAILABLE | 409 | `details.productIds` |
| OPTION_UNAVAILABLE | 409 | `details.optionIds` |
| OPTION_INVALID | 422 | Vi phạm required/minSelect/maxSelect/nhóm không thuộc món |
| CART_EMPTY | 422 | Giỏ trống |
| STORE_CLOSED | 409 | Đặt ngoài giờ (trừ POS) |
| SLOT_INVALID 422, SLOT_FULL 409 | | Khung giờ nhận |
| DELIVERY_DISABLED 409, OUT_OF_DELIVERY_RANGE 422 | | Giao hàng |
| VOUCHER_INVALID 422 (`details.reason`), POINTS_INSUFFICIENT 422 | | |
| INVALID_STATUS_TRANSITION | 409 | `details.from/to`; thua race khoá cũng mã này |
| ORDER_CLOSED, ORDER_ALREADY_PAID, ORDER_NOT_PAID, ITEM_NOT_VOIDABLE | 409 | |
| TABLE_BUSY, TABLE_HAS_OPEN_ORDERS | 409 | |
| PAYMENT_AMOUNT_MISMATCH, TENDERED_TOO_LOW | 422 | |
| SHIFT_NOT_OPEN, SHIFT_ALREADY_OPEN | 409 | |
| REFUND_EXCEEDS_PAID | 422 | |
| FILE_TOO_LARGE 413, UNSUPPORTED_MEDIA_TYPE 415 | | |
(Các mã còn lại — INSUFFICIENT_STOCK, GROUP_ORDER_*, RESERVATION_UNAVAILABLE, REVIEW_*, *_CHECKED_IN — thuộc tầng cao.)

## H5. Nghiệp vụ cốt lõi
### H5.1 Vòng đời đơn
| # | Từ | Sang | Ai | Ghi chú |
|---|---|---|---|---|
|1|—|PENDING|Khách QR_TABLE/PICKUP/DELIVERY|phát order.new tới ORDER_CONFIRM; hẹn giờ tự huỷ|
|2|—|CONFIRMED|Nhân viên POS|vào KDS ngay|
|3|PENDING|CONFIRMED|ORDER_CONFIRM|etaMinutes tuỳ chọn; vào KDS|
|4|PENDING|REJECTED|ORDER_CONFIRM|reason 3–200 ký tự|
|5|PENDING|CANCELLED|Khách (đơn mình) hoặc hệ thống sau acceptTimeoutMinutes (10)|reason=`TIMEOUT` khi hệ thống huỷ|
|6|CONFIRMED|PREPARING|Tự động|món đầu tiên sang MAKING|
|7|PREPARING|READY|Tự động|mọi món DONE|
|8|READY|DELIVERING|ORDER_HANDOVER|chỉ DELIVERY|
|9|READY/DELIVERING|COMPLETED|ORDER_HANDOVER|phải PAID, nếu không 409 ORDER_NOT_PAID|
|10|CONFIRMED/PREPARING/READY/DELIVERING|CANCELLED|ORDER_CONFIRM|reason bắt buộc; chưa trả: huỷ ngay; đã PAID cần REFUND_EXECUTE hoặc approvalCode, tự hoàn toàn phần|
Trạng thái cuối: COMPLETED, CANCELLED, REJECTED; chuyển khác → 409 INVALID_STATUS_TRANSITION. Khách huỷ đơn không còn PENDING bị từ chối bằng mã này; dùng `POST /api/orders/{id}/cancel-request`. paymentStatus độc lập với status.

### H5.2 Tính tiền (server luôn tự tính)
1. unitPrice = basePrice + Σ extraPrice lựa chọn; lineTotal = unitPrice × quantity; subtotal = Σ lineTotal.
2. Voucher (1 mã/đơn, chỉ áp subtotal): PERCENT = min(maxDiscount, floor(subtotal×value/100)); FIXED = min(value, subtotal). Thứ tự kiểm tra: tồn tại, active, startAt, endAt, minOrder, timeWindow, weekdays, channels, minTier, usedCount<usageLimit, perUserLimit. Voucher có ownerUserId chỉ chủ dùng.
3. Điểm: pointsDiscount = usePoints × pointValue (100); ≤ số dư và ≤ 50% của (subtotal − voucherDiscount), sai → 422 POINTS_INSUFFICIENT.
4. Phí giao (DELIVERY): Haversine, làm tròn lên 0,1 km; fee của bậc uptoKm nhỏ nhất ≥ distanceKm; vượt maxRadiusKm → 422 OUT_OF_DELIVERY_RANGE; (subtotal − voucherDiscount) ≥ freeShipThreshold → 0. Seed: ≤2km 15.000; ≤4km 25.000; ≤6km 35.000; maxRadius 6; free ≥200.000.
5. total = subtotal − voucherDiscount − pointsDiscount + deliveryFee (≥0). Chia làm tròn xuống.
6. pointsToEarn = floor(floor((subtotal − voucherDiscount − pointsDiscount)/pointsPerAmount) × multiplier); pointsPerAmount mặc định 10000.
Test: cà phê sữa 29.000 + L 6.000 + yến mạch 10.000 + trân châu 8.000, ×2, giao 3,2km, voucher 10% max 20.000, 50 điểm, MEMBER → unitPrice 53.000; subtotal 106.000; voucher 10.600; points 5.000; fee 25.000; total 115.400; pointsToEarn 9.

### H5.3 Kênh đặt
- QR_TABLE (GUEST, CUSTOMER): bắt buộc tableToken; serviceType DINE_IN; chỉ khi quán mở; GUEST sai bàn → 403 PERMISSION_DENIED; đơn đầu tiên đưa bàn sang OCCUPIED; trả tiền sau.
- PICKUP (CUSTOMER): pickupSlotStart; TAKE_AWAY; slot dài slotMinutes từ giờ mở cửa; start ≥ now + leadMinutes; end ≤ giờ đóng; chỉ hôm nay; vượt maxOrdersPerSlot → 409 SLOT_FULL; giữ chỗ bằng khoá Redis.
- DELIVERY (CUSTOMER, tầng 2).
- POS (ORDER_POS_CREATE): serviceType + items; tạo ở CONFIRMED; được tạo khi đóng cửa; DINE_IN kèm tableId gắn phiên bàn (mở phiên nếu trống).
Giờ mở cửa theo `Branch.openingHours`, múi giờ Asia/Ho_Chi_Minh; isOpenNow do server tính.

### H5.4 Bếp/KDS
- Món QUEUED → MAKING → DONE; lùi 1 bước chỉ khi đơn CONFIRMED/PREPARING. Ticket từ CONFIRMED đến trước READY.
- dueAt: PICKUP = pickupAt; khác = confirmedAt + 8 phút (`kds.target-minutes`). Sắp tăng theo dueAt. priority RUSH khi còn ≤ 5 phút hoặc quá hạn.
- KdsItem.options từ chosen theo thứ tự nhóm, vd `['L','30% đường','Ít đá','Sữa yến mạch','+Trân châu']`. Ghi chú món/orderNote phải nổi bật.
- Tem ly: mỗi ly một tem `1/3, 2/3, 3/3`. `label`: 'Bàn 5', 'Mang đi · Lan', 'Giao · Minh'.

### H5.5 Bàn
- EMPTY → OCCUPIED (đơn đầu hoặc seat) → AWAITING_PAYMENT (request-bill) → EMPTY (release). Có đơn mới thì AWAITING_PAYMENT → OCCUPIED. RESERVED chỉ tầng 3.
- release chỉ khi mọi đơn của phiên đều PAID và ở trạng thái cuối, nếu không 409 TABLE_HAS_OPEN_ORDERS. Release đóng phiên: JWT GUEST → TOKEN_INVALID.
- Phiên (sessionId) đi theo đơn; sau chuyển bàn GUEST vẫn thấy đơn của mình.
- Move: đích phải EMPTY (409 TABLE_BUSY), đơn mở+phiên sang đích. Merge: bàn phụ có mergedIntoId, chính có mergedWithIds; release chính giải phóng cả nhóm; unmerge tách mà không trả đơn.
- amountDue = Σ total các đơn chưa PAID. Thu cả bàn = thu từng đơn.

### H5.6 Idempotency & đồng thời
- Idempotency-Key lưu 24h trong Redis theo (user, key): cùng key+body → trả lại phản hồi cũ + `Idempotent-Replay: true`; khác body → 422; thiếu → 400 VALIDATION_FAILED.
- Chuyển trạng thái và giữ slot an toàn đồng thời (khoá Redis theo orderId hoặc `version`); thua → 409 INVALID_STATUS_TRANSITION.
- Phát Kafka sau commit.

## H6. Điểm cuối Tầng 1 ("auth" = bất kỳ ai đã đăng nhập kể cả GUEST)
### Xác thực, tài khoản
| Điểm cuối | Quyền | Yêu cầu → Phản hồi |
|---|---|---|
|GET /api/system/features|public|→ SystemFeatures (dựng từ Eureka, cache 10s)|
|POST /api/auth/register|public|{fullName,email,phone,password(≥8, chữ+số)} → AuthResponse CUSTOMER|
|POST /api/auth/login|public|{identifier,password} → AuthResponse|
|POST /api/auth/guest|public|{tableToken} → AuthResponse GUEST; sai → TABLE_TOKEN_INVALID|
|POST /api/auth/refresh|public|{refreshToken} → AuthTokens; xoay vòng|
|POST /api/auth/logout|auth|{refreshToken} → 204; blacklist access token|
|GET/PUT /api/users/me|CUSTOMER|PUT {fullName,phone,birthday,dietaryPrefs} → UserProfile|
|PUT /api/users/me/password|trừ GUEST|{oldPassword,newPassword} → 204|
|GET/POST /api/users/me/addresses, PUT/DELETE /{id}, PUT /{id}/default|CUSTOMER|Address / Address[] / 204|
|GET /api/staff/customers/lookup?phone=|ORDER_POS_CREATE|→ CustomerLookup; 404 NOT_FOUND|
|GET/POST /api/admin/staff, PUT /{id}|STAFF_MANAGE|StaffAccount (role chỉ 4 vai trò nhân viên)|
|GET /api/admin/permissions, GET /api/admin/roles, PUT /api/admin/roles/{role}/permissions|CONFIG_MANAGE|cấm sửa OWNER/GUEST/CUSTOMER|
|POST /api/approvals|APPROVAL_ISSUE|{purpose,orderId} → ApprovalCode|

### Thực đơn
| Điểm cuối | Quyền | Ghi chú |
|---|---|---|
|GET /api/categories?includeInactive=false|public|→ Category[]; true cần MENU_MANAGE|
|POST/PUT/DELETE /api/categories[/{id}]|MENU_MANAGE|DELETE còn món → 409 CONFLICT|
|GET /api/products?categoryId&q&minPrice&maxPrice&tags&flavors&availableOnly&sort&page&size|public|Page<ProductSummary>; tags/flavors CSV lọc AND; q không dấu; sort=name,asc/price,asc/price,desc/rating,desc; mặc định món còn hàng trước; active=false không xuất hiện|
|GET /api/products/{id}|public|→ Product|
|POST/PUT/DELETE /api/products[/{id}]|MENU_MANAGE|ProductInput → Product; đổi giá audit PRICE_CHANGE; xoá mềm|
|POST /api/products/{id}/image|MENU_MANAGE|multipart → {imageUrl}|
|PATCH /api/products/{id}/availability|MENU_TOGGLE|{available} → ProductSummary; phát menu.availability|
|GET/POST/PUT/DELETE /api/option-groups[/{id}]|MENU_MANAGE|DELETE đang gắn món → 409|
|PATCH /api/options/{id}/availability|MENU_TOGGLE|{available} → Option|
|GET /api/recommendations/popular?limit=8&categoryId|public|ProductSummary[] bán 30 ngày|
|GET /api/recommendations/for-you?limit=8|CUSTOMER|ProductSummary[]|
|GET /api/recommendations/similar/{productId}?limit=4|public|ProductSummary[]|
`available` = active && không tắt thủ công && không hết nguyên liệu. Món có nhóm bắt buộc mà mọi lựa chọn đều hết → available=false, reason OUT_OF_STOCK.

### Giỏ hàng & đơn khách
| Điểm cuối | Quyền | Ghi chú |
|---|---|---|
|GET /api/cart|GUEST,CUSTOMER|→ Cart|
|POST /api/cart/items|GUEST,CUSTOMER|CartLineInput → Cart; dòng giống hệt cộng dồn; món hết → 409 PRODUCT_UNAVAILABLE|
|PUT /api/cart/items/{itemKey}|GUEST,CUSTOMER|{quantity,selections,note} → Cart; quantity 0 = xoá|
|DELETE /api/cart/items/{itemKey}, DELETE /api/cart|GUEST,CUSTOMER|→ Cart|
|POST /api/orders/quote|GUEST,CUSTOMER (POS cần ORDER_POS_CREATE)|CreateOrderRequest → PriceQuote; lỗi nghiệp vụ nằm trong `problems`, không ném HTTP|
|POST /api/orders|GUEST,CUSTOMER|Idempotency-Key. → 201 Order; lấy món từ giỏ server, xoá giỏ sau lưu|
|GET /api/orders/me?status&page&size|GUEST,CUSTOMER|Page<OrderSummary>; GUEST nhận đơn của phiên bàn|
|GET /api/orders/{id}|chủ đơn hoặc ORDER_VIEW_ALL|→ Order|
|POST /api/orders/{id}/cancel|chủ đơn|{reason} → Order; chỉ PENDING|
|POST /api/orders/{id}/cancel-request|chủ đơn|{reason} → 202; thông báo CANCEL_REQUEST|
|POST /api/orders/{id}/reorder|CUSTOMER|→ ReorderResult|

### Nhân viên, POS, KDS
| Điểm cuối | Quyền | Ghi chú |
|---|---|---|
|GET /api/staff/orders?status&channel&paymentStatus&tableId&from&to&q&page&size|ORDER_VIEW_ALL|Page<OrderSummary>|
|GET /api/staff/orders/inbox|ORDER_CONFIRM|Order[] PENDING, cũ nhất trước|
|POST /api/staff/orders|ORDER_POS_CREATE|Idempotency-Key; channel=POS → 201 Order CONFIRMED|
|POST /api/staff/orders/{id}/items|ORDER_POS_CREATE|{items} → Order; PAID → ORDER_ALREADY_PAID; đã đóng → ORDER_CLOSED|
|DELETE /api/staff/orders/{id}/items/{orderItemId}|ORDER_POS_CREATE|{reason} → Order; chỉ QUEUED else ITEM_NOT_VOIDABLE|
|POST /api/staff/orders/{id}/confirm|ORDER_CONFIRM|{etaMinutes} → Order|
|POST /api/staff/orders/{id}/reject|ORDER_CONFIRM|{reason} → Order|
|POST /api/staff/orders/{id}/cancel|ORDER_CONFIRM|{reason,approvalCode} → Order|
|POST /api/staff/orders/{id}/status|ORDER_HANDOVER|{to: DELIVERING|COMPLETED} → Order|
|GET /api/staff/orders/{id}/labels|ORDER_POS_CREATE hoặc ORDER_KDS|→ CupLabel[]|
|GET /api/kds/tickets|ORDER_KDS|KdsTicket[] theo dueAt tăng|
|POST /api/kds/items/{orderItemId}/status|ORDER_KDS|{to: PrepStatus} → KdsTicket|
|POST /api/kds/orders/{orderId}/bump|ORDER_KDS|→ KdsTicket (mọi món DONE)|

### Cửa hàng & bàn
| Điểm cuối | Quyền | Ghi chú |
|---|---|---|
|GET /api/store/branches[/{id}]|public|Branch(es)|
|PUT /api/store/branches/{id}|CONFIG_MANAGE|BranchInput → Branch|
|GET /api/store/pickup-slots?date|public|PickupSlot[]; ngày khác hôm nay → []|
|GET /api/store/tables/by-token/{qrToken}|public|TableLanding; sai → 404 TABLE_TOKEN_INVALID|
|GET /api/store/tables/mine|GUEST|DiningTable của phiên|
|GET /api/store/tables|TABLE_VIEW|DiningTable[]|
|POST/PUT/DELETE /api/store/tables[/{id}]|CONFIG_MANAGE|{name,zone,seats,x,y}; DELETE chỉ bàn EMPTY|
|PUT /api/store/tables/layout|CONFIG_MANAGE|{positions:{id,x,y}[]} → DiningTable[]|
|GET /api/store/tables/{id}/qr, POST …/qr/rotate|CONFIG_MANAGE|TableQr; rotate vô hiệu token cũ|
|POST /api/store/tables/{id}/seat|TABLE_MANAGE|EMPTY → OCCUPIED|
|POST /api/store/tables/{id}/request-bill|TABLE_MANAGE hoặc GUEST của bàn|→ AWAITING_PAYMENT; thông báo PAYMENT_TAKE|
|POST /api/store/tables/{id}/release|TABLE_MANAGE|409 TABLE_HAS_OPEN_ORDERS|
|POST /api/store/tables/{id}/move|TABLE_MANAGE|{toTableId} → bàn đích|
|POST /api/store/tables/{id}/merge|TABLE_MANAGE|{withTableIds} → bàn chính|
|POST /api/store/tables/{id}/unmerge|TABLE_MANAGE|→ DiningTable[]|

### Thanh toán (tầng 1: tiền mặt + VietQR)
| Điểm cuối | Quyền | Ghi chú |
|---|---|---|
|POST /api/payments/orders/{orderId}/pay|PAYMENT_TAKE|Idempotency-Key. PayRequest → Payment; tiền mặt tendered ≥ cần thu else 422 TENDERED_TOO_LOW; amount phải bằng phần còn thu; đơn → PAID, sinh hoá đơn `HD-yyMMdd-0001`|
|GET /api/payments/orders/{orderId}|chủ đơn hoặc ORDER_VIEW_ALL|Payment[]|
|GET /api/payments/orders/{orderId}/vietqr|chủ đơn hoặc PAYMENT_TAKE|VietQrPayload|
|POST /api/payments/orders/{orderId}/vietqr/confirm|PAYMENT_TAKE|{reference} → Payment|
|GET /api/payments/orders/{orderId}/invoice|chủ đơn hoặc PAYMENT_TAKE|Invoice; chỉ khi PAID|
|POST /api/payments/mock/vietqr/{orderId}/simulate|profile dev|tự xác nhận|
VietQR qrString EMVCo: TLV 00(01), 01(12), 38 (GUI A000000727, bankBin, accountNo, QRIBFTTA), 53(704), 54(amount), 58(VN), 62→08 (mã đơn), 63 CRC16/CCITT-FALSE. Unit test: CRC("123456789") = `29B1`.

## H7. Realtime
`GET /api/realtime/stream` (SSE, auth): Bearer + `Accept: text/event-stream`; `id:` tăng dần, `event:` tên, `data:` JSON một dòng; `: keepalive` mỗi 20s; Nginx `proxy_buffering off`, `proxy_read_timeout 1h`; gateway không timeout. Token hết hạn giữa chừng → server đóng luồng, FE refresh rồi nối lại (backoff 1,2,4…30s), tải lại dữ liệu màn hình sau mỗi lần nối lại; sau 3 lần lỗi liên tiếp → polling 5s. Thông báo giả lập bằng Browser Notification + âm thanh. `RealtimeEvent` ở `types/api.ts`.
| Sự kiện | Gửi tới | Khi nào |
|---|---|---|
|order.new|ORDER_CONFIRM|Có đơn PENDING mới (POS không gửi)|
|order.status|Chủ đơn (cả GUEST cùng phiên) + ORDER_VIEW_ALL|status/paymentStatus đổi|
|kds.ticket|ORDER_KDS|ADD khi CONFIRMED; UPDATE khi món đổi/thêm; REMOVE khi READY/CANCELLED|
|table.status|TABLE_VIEW + GUEST của bàn|trạng thái/vị trí/gộp/amountDue đổi|
|notification|người nhận|khi tạo AppNotification|
|menu.availability|mọi kết nối|món/lựa chọn đổi available|
Thông báo ORDER_STATUS tạo khi đơn sang CONFIRMED, READY, DELIVERING, COMPLETED, REJECTED, CANCELLED (không gửi GUEST); ORDER_NEW và CANCEL_REQUEST gửi người có ORDER_CONFIRM.

## Ghi chú
Phần tầng 2/3 (kho, hoàn tiền, ca tiền mặt, voucher/điểm, đánh giá, CRM, báo cáo, audit, nhân sự, đơn nhóm, đặt bàn, quiz) giữ nguyên bản hợp đồng gốc, chưa nằm trong phạm vi đợt này; gọi tới trả `503 FEATURE_UNAVAILABLE`.

