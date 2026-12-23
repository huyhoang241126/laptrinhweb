# Hợp đồng API Tầng 2 & Tầng 3 (H1–H8 trích xuất nguyên văn từ nguồn sự thật)

Tài liệu bổ sung phần Tầng 2 và Tầng 3 cho `docs/api-contract.md` (Tầng 1). Mọi quy ước chung H1, vai trò & quyền H2, mã lỗi H4 đều giữ nguyên.

---

## H3. Kiểu dữ liệu Tầng 2 & Tầng 3

### Kho (Inventory — Tầng 2)
- `Ingredient`: `{ id, name, unit: 'g'|'ml'|'piece', onHand, minLevel, avgCost, status: 'OK'|'LOW'|'OUT', nearestExpiry: ISODate|null }`
- `StockBatch`: `{ id, ingredientId, receiptId: number|null, quantityRemaining, unitCost, expiryDate: ISODate|null }`
- `Supplier`: `{ id, name, phone: string|null, email: string|null, note: string|null }`
- `ReceiptLine`: `{ ingredientId, quantity, unitCost, expiryDate: ISODate|null }`
- `StockReceipt`: `{ id, code, supplierId, supplierName, receivedAt, lines: ReceiptLine[], total, note: string|null }`
- `StocktakeLine`: `{ ingredientId, ingredientName, systemQty, countedQty, variance, varianceValue }`
- `Stocktake`: `{ id, code, countedAt, status: 'DRAFT'|'CONFIRMED', lines: StocktakeLine[], note: string|null }`
- `RecipeLine`: `{ ingredientId, quantity }`
- `RecipeAdjustment`: `{ optionId, ingredientId, deltaQuantity }`
- `Recipe`: `{ productId, lines: RecipeLine[], optionAdjustments: RecipeAdjustment[], costPerUnit }`
- `StockMovement`: `{ id, ingredientId, type: 'RECEIPT'|'CONSUME'|'WASTE'|'ADJUST'|'RETURN', quantity, cost, orderId: number|null, createdAt, note: string|null }`
- `InventoryAlert`: `{ id, type: 'LOW_STOCK'|'EXPIRING'|'OUT_OF_STOCK', ingredientId, ingredientName, message, acknowledged, createdAt }`
- `VarianceRow`: `{ ingredientId, name, theoretical, actual, variance, varianceValue }`

### Marketing, Điểm, Voucher, Đánh giá, CRM (Tầng 2 & Chiến dịch Tầng 3)
- `LoyaltyAccount`: `{ points, tier: MemberTier, spend12m, nextTier: MemberTier|null, amountToNextTier: Money|null, multiplier }`
- `PointsEntry`: `{ id, delta, reason: 'EARN'|'REDEEM'|'REFUND'|'ADJUST'|'RELEASE', orderId: number|null, balanceAfter, createdAt }`
- `Reward`: `{ id, name, pointsCost, voucherType: 'PERCENT'|'FIXED', voucherValue, maxDiscount: Money|null, minOrder, validDays, active }`
- `Voucher`: `{ id, code, name, type: 'PERCENT'|'FIXED', value, maxDiscount: Money|null, minOrder, startAt, endAt, timeWindow: {from, to}|null, weekdays: number[]|null, channels: OrderChannel[]|null, minTier: MemberTier|null, usageLimit: number|null, perUserLimit: number|null, usedCount, ownerUserId: number|null, active }`
- `VoucherRejectReason`: `'NOT_FOUND'|'INACTIVE'|'NOT_STARTED'|'EXPIRED'|'MIN_ORDER'|'TIME_WINDOW'|'WEEKDAY'|'CHANNEL'|'TIER'|'USED_UP'|'USER_LIMIT'`
- `VoucherValidation`: `{ valid, discount, reason: VoucherRejectReason|null, voucher: {code, name, type, value}|null }`
- `Review`: `{ id, orderId, productId: number|null, userName, rating: 1..5, comment, photoUrls: string[], ownerReply: string|null, repliedAt: ISODateTime|null, hidden, createdAt }`
- `ReviewCase`: `{ id, reviewId, orderCode, customerName, rating, comment, status: 'OPEN'|'IN_PROGRESS'|'RESOLVED', assigneeName: string|null, resolutionNote: string|null, createdAt }`
- `CustomerStat`: `{ userId, name, phone: string|null, tier: MemberTier, orderCount, totalSpend, lastOrderAt: ISODateTime|null, segment: 'NEW'|'RETURNING'|'INACTIVE' }`
- `Campaign`: `{ id, name, segment: 'NEW'|'RETURNING'|'INACTIVE'|'ALL', voucherId: number|null, message, status: 'DRAFT'|'SENT', sentCount, sentAt: ISODateTime|null }`
- `MarketingSettings`: `{ pointsPerAmount: 10000, pointValue: 100, tierThresholds: {SILVER: 2000000, GOLD: 5000000, DIAMOND: 10000000}, tierMultipliers: {MEMBER: 1.0, SILVER: 1.1, GOLD: 1.2, DIAMOND: 1.5}, inactiveDays: 30 }`

### Thanh toán mở rộng (Hoàn tiền & Ca Tầng 2, Tách bill Tầng 3)
- `Refund`: `{ id, orderId, orderCode, amount, reason, status: 'REQUESTED'|'APPROVED'|'REJECTED'|'PROCESSED', method, requestedBy: {id,name}, decidedBy: {id,name}|null, decisionNote: string|null, createdAt, decidedAt: ISODateTime|null }`
- `CashShift`: `{ id, cashierId, cashierName, status: 'OPEN'|'CLOSED', openedAt, closedAt: ISODateTime|null, openingFloat, cashIn, cashRefunded, expectedCash, countedCash: Money|null, variance: Money|null, totalsByMethod: Record<PaymentMethod,Money>, orderCount, note: string|null }`
- `Bill`: `{ id, orderId, label, orderItemIds: number[], amount, paid }`

### Tầng 3: Đơn nhóm, Đặt bàn, Quiz, Nhân sự
- `GroupOrder`: `{ code, status: 'OPEN'|'LOCKED'|'CHECKED_OUT'|'EXPIRED', channel, tableToken: string|null, participants: GroupParticipant[], items: GroupLine[], subtotal, expiresAt, orderId: number|null, shareUrl }`
- `Reservation`: `{ id, code, branchId, tableId: number|null, customerName, phone, partySize, startAt, durationMinutes, status: 'PENDING'|'CONFIRMED'|'SEATED'|'CANCELLED'|'NO_SHOW', note: string|null, createdAt }`
- `ReservationSlot`: `{ start, available, tablesLeft }`
- `QuizQuestion`: `{ id, text, options: {id, label}[] }`
- `TasteProfile`: `{ flavors: FlavorTag[], caffeine: 'NONE'|'LOW'|'HIGH', sweetness: 'LOW'|'MEDIUM'|'HIGH', milk: boolean }`
- `QuizResult`: `{ profile: TasteProfile, products: ProductSummary[] }`
- `StaffProfile`: `{ userId, fullName, role, phone: string|null, hourlyRate, active }`
- `ScheduleSlot`: `{ id, userId, userName, date, start, end, position: Role, status: 'SCHEDULED'|'CANCELLED' }`
- `SwapRequest`: `{ id, slot: ScheduleSlot, fromUserId, toUserId: number|null, reason, status: 'PENDING'|'ACCEPTED'|'APPROVED'|'REJECTED'|'CANCELLED' }`
- `Attendance`: `{ id, userId, date, checkIn, checkOut: ISODateTime|null, workedMinutes, late }`
- `PayrollLine`: `{ userId, name, month: 'YYYY-MM', regularMinutes, overtimeMinutes, hourlyRate, gross, net, finalized }`

---

## H6. Điểm cuối Tầng 2 & Tầng 3

### H6.5 Đơn nhóm (Tầng 3 — `order-service`)
- `POST /api/group-orders` (`GUEST`, `CUSTOMER`) `{channel, tableToken}` → `GroupOrder`
- `GET /api/group-orders/{code}` (public) → `GroupOrder`
- `POST /api/group-orders/{code}/join` (public) `{displayName}` → `{participantToken, group}`
- `PUT /api/group-orders/{code}/items` (public, header `X-Participant-Token`) `CartLineInput` → `GroupOrder` (409 `GROUP_ORDER_LOCKED`, 410 `GROUP_ORDER_EXPIRED`)
- `DELETE /api/group-orders/{code}/items/{itemKey}` (public, header `X-Participant-Token`) → `GroupOrder`
- `POST /api/group-orders/{code}/lock` (host) → `GroupOrder`
- `POST /api/group-orders/{code}/checkout` (host, `Idempotency-Key`) → `201 Order`
- `GET /api/group-orders/{code}/stream` (public, SSE `group-order.updated`)

### H6.6 Cửa hàng mở rộng (`store-service`)
- `GET /api/store/delivery-quote?lat&lng&subtotal` (auth, Tầng 2) → `DeliveryQuote`
- `POST /api/store/branches` (`CONFIG_MANAGE`, Tầng 3) `BranchInput` → `Branch`
- `GET /api/store/reservations/availability?date&partySize` (public, Tầng 3) → `ReservationSlot[]`
- `POST /api/store/reservations` (`CUSTOMER`, Tầng 3) → `Reservation`
- `GET /api/store/reservations/mine` (`CUSTOMER`, Tầng 3) → `Reservation[]`
- `DELETE /api/store/reservations/{id}` (chủ lịch hẹn, Tầng 3) → `204`
- `GET /api/store/reservations?date&status` (`RESERVATION_MANAGE`, Tầng 3) → `Reservation[]`
- `POST /api/store/reservations/{id}/confirm|seat|cancel|no-show` (`RESERVATION_MANAGE`, Tầng 3) → `Reservation`

### H6.7 Thanh toán mở rộng (`payment-service`)
- Tầng 2 Hoàn tiền: `POST /api/refunds/request` (`CUSTOMER`, đơn PAID ≤ 7 ngày), `GET /api/refunds/mine` (`CUSTOMER`), `GET /api/refunds?status&page&size` (`REFUND_EXECUTE`), `POST /api/refunds` (`PAYMENT_TAKE`, `Idempotency-Key`, cần `REFUND_EXECUTE` hoặc `approvalCode`), `POST /api/refunds/{id}/approve|reject` (`REFUND_EXECUTE`).
- Tầng 2 Ca tiền mặt: `POST /api/shifts/open`, `GET /api/shifts/current`, `POST /api/shifts/current/close` (lệch > 50.000 bắt buộc `note`), `POST /api/shifts/current/drawer-open` (`CASH_DRAWER_OPEN`), `GET /api/shifts?cashierId&from&to&page&size`, `GET /api/shifts/{id}`.
- Tầng 3 Tách bill: `GET /api/payments/orders/{orderId}/bills` (`PAYMENT_TAKE`), `POST /api/payments/orders/{orderId}/split` (`PAYMENT_TAKE`, `{groups: {label, orderItemIds}[]}`).

### H6.8 Kho (Tầng 2 — `inventory-service`, mọi endpoint cần `INVENTORY_MANAGE`)
- `GET/POST/PUT/DELETE /api/inventory/ingredients[/{id}]`, `GET /api/inventory/ingredients/{id}/batches`
- `GET/POST/PUT /api/inventory/suppliers[/{id}]`
- `GET/POST /api/inventory/receipts`
- `GET/POST /api/inventory/stocktakes`, `POST /api/inventory/stocktakes/{id}/confirm`
- `POST /api/inventory/waste` (`EXPIRED|SPILLED|DAMAGED|OTHER`, vượt tồn → 409 `INSUFFICIENT_STOCK`)
- `GET/PUT /api/inventory/recipes/{productId}`
- `GET /api/inventory/movements?ingredientId&type&from&to&page&size`
- `GET /api/inventory/alerts?acknowledged=false`, `POST /api/inventory/alerts/{id}/ack`
- `GET /api/inventory/variance?from&to`

### H6.9 Marketing, Đánh giá, CRM (`marketing-service`)
- Điểm (Tầng 2): `GET /api/loyalty/me`, `GET /api/loyalty/me/history`, `GET /api/loyalty/rewards`, `POST /api/loyalty/rewards/{id}/redeem`
- Voucher (Tầng 2): `GET /api/vouchers/mine`, `POST /api/vouchers/validate`, `GET/POST/PUT /api/vouchers[/{id}]`, `PATCH /api/vouchers/{id}/active`, `GET/POST/PUT /api/admin/rewards[/{id}]`
- Đánh giá (Tầng 2): `POST /api/reviews` (multipart ≤ 3 ảnh, ≤ 2 MB/ảnh, kiểm magic bytes), `GET /api/reviews?productId`, `GET /api/reviews/mine`, `GET /api/reviews/photos/{filename}`, `GET /api/admin/reviews`, `POST /api/admin/reviews/{id}/reply`, `PATCH /api/admin/reviews/{id}/hidden`, `GET /api/admin/review-cases`, `PATCH /api/admin/review-cases/{id}`
- CRM (Tầng 2) & Chiến dịch (Tầng 3): `GET /api/crm/customers`, `GET /api/crm/segments`, `GET/PUT /api/crm/settings`, `GET/POST /api/crm/campaigns`, `POST /api/crm/campaigns/{id}/send`

### H6.11 Nhân sự (Tầng 3 — `hr-service`)
- `GET/PUT /api/hr/staff[/{userId}]` (`HR_MANAGE`)
- `GET/POST/PUT/DELETE /api/hr/schedule[/{id}]` (`HR_SELF` của mình, `SCHEDULE_MANAGE` mọi người)
- `GET/POST /api/hr/swap-requests`, `POST /api/hr/swap-requests/{id}/respond` (`HR_SELF`), `POST /api/hr/swap-requests/{id}/decide` (`SCHEDULE_MANAGE`)
- `POST /api/hr/attendance/check-in|check-out` (`HR_SELF`), `GET /api/hr/attendance?userId&from&to`
- `GET /api/hr/payroll?month`, `POST /api/hr/payroll/{month}/finalize` (`HR_MANAGE`), `GET /api/hr/payroll/mine?month` (`HR_SELF`)

---

## H8. Quy tắc nghiệp vụ Tầng 2 & Tầng 3
- **H8.1 Thanh toán/Hoàn tiền/Ca**: Ca mở bắt buộc khi thu tiền mặt từ tầng 2 (`409 SHIFT_NOT_OPEN`). `expectedCash = openingFloat + cashIn - cashRefunded`; `variance = countedCash - expectedCash`; `|variance| > 50000` bắt buộc `note`, ghi audit `SHIFT_VARIANCE` & thông báo `SHIFT`. Hoàn tiền `amount <= total - refundedTotal` (`422 REFUND_EXCEEDS_PAID`). Hoàn toàn phần cho đơn chưa `COMPLETED` → `CANCELLED`, trả điểm dùng & thu hồi điểm thưởng.
- **H8.2 Kho**: Trừ kho theo FEFO khi đơn sang `PREPARING` (idempotent theo `order_id`), không chặn đơn khi thiếu kho (cho `onHand` âm và cảnh báo). `OUT` khi `onHand <= 0`, `LOW` khi `onHand <= minLevel`, `EXPIRING` khi lô còn ≤ 3 ngày. Phát `CONSUMED`, `AVAILABILITY_CHANGE`, `STOCK_ALERT`. Hao hụt: `theoretical = CONSUME`, `actual = CONSUME + WASTE + negative(ADJUST)`, `variance = actual - theoretical`, `varianceValue = variance * avgCost`.
- **H8.3 Điểm/Hạng/Voucher**: `SILVER >= 2.000.000` (1.1x), `GOLD >= 5.000.000` (1.2x), `DIAMOND >= 10.000.000` (1.5x), `MEMBER` (1.0x). Điểm cộng 1 lần khi `COMPLETED` & `PAID`. Voucher giữ chỗ nguyên tử `UPDATE ... WHERE used_count < usage_limit`.
- **H8.4 Đánh giá**: Chỉ chủ đơn `COMPLETED` trong 14 ngày, 1 lần/đơn, rating 1–5, comment ≤ 500 ký tự, ≤ 3 ảnh, ≤ 2 MB, kiểm magic bytes (`FF D8 FF`, `89 50 4E 47`, `RIFF....WEBP`). Rating ≤ 2 tạo `ReviewCase` `OPEN` & thông báo `SYSTEM`.
- **H8.5 CRM**: `NEW` (0–1 đơn COMPLETED), `RETURNING` (≥ 2 đơn & đơn gần nhất ≤ `inactiveDays`), `INACTIVE` (đơn gần nhất > `inactiveDays`). Chiến dịch đã `SENT` không gửi lại.
- **H8.6 Báo cáo/Audit**: `grossProfit = revenue - cogs`, `grossMarginPct = grossProfit / revenue`; thiếu `REPORT_FINANCE` trả `null`, không trả 403.
- **H8.7 Nhân sự**: `regularMinutes` trong 8 giờ đầu/ngày (giờ VN), `overtimeMinutes` phần vượt; `gross = floor(hourlyRate * (regularMinutes + 1.5 * overtimeMinutes) / 60)`; `net = gross`; `finalize` khoá tháng. Chấm công muộn > 10 phút → `late = true`. Đổi ca `PENDING -> ACCEPTED -> APPROVED|REJECTED` (hoặc `CANCELLED`), không đổi ca đã bắt đầu.

