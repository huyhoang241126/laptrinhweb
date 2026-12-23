# Đặc tả Kỹ thuật Backend Tầng 2 & Tầng 3 (B6 & B13)

Nguồn kỹ thuật bổ sung cho Tầng 2 (`APP_TIER=2`, profile `extended`) và Tầng 3 (`APP_TIER=3`, profile `full`).

## B6.1 Mở rộng Tầng 2 của các service Tầng 1
- `payment-service` (8816): bảng `refund`, `cash_shift`; thu tiền mặt cần ca mở (`SHIFT_NOT_OPEN`); hoàn tiền kiểm `REFUND_EXCEEDS_PAID`, `approvalCode` qua `user-service /internal/approvals/consume`; phát `REFUND_PROCESSED` (cờ `full`), `SHIFT_CLOSED` (kèm `variance`), `audit.events` (`REFUND`, `SHIFT_VARIANCE`). Nghe `ORDER_STATUS_CHANGED` sang `CANCELLED` của đơn đã PAID để tự hoàn toàn phần.
- `order-service` (8813): kênh `DELIVERY` + `DELIVERING`, gọi `store-service /internal/delivery/quote` chụp `delivery_info`; huỷ đơn PAID kiểm `REFUND_EXECUTE` hoặc `approvalCode` + audit `ORDER_CANCEL_PAID`/`ORDER_CANCEL_AFTER_BILL`; gọi `marketing-service /internal/promotions/preview|reserve|{id}/commit|{id}/release`; nghe `REFUND_PROCESSED` (`full=true`) chuyển đơn chưa `COMPLETED` sang `CANCELLED`.
- `store-service` (8815): `GET /api/store/delivery-quote` & `GET /internal/delivery/quote` (đã có).
- `product-service` (8810): thêm cột `option.stock_unavailable`; nghe `inventory.events` `AVAILABILITY_CHANGE` cập nhật `product.stock_unavailable` & `option.stock_unavailable`, xoá cache `menu`/`product`, phát `PRODUCT_AVAILABILITY_CHANGED`.
- `report-service` (8819): `fact_cogs` từ `CONSUMED`, trả `cogs`/`grossProfit`/`grossMarginPct` khi có `REPORT_FINANCE` (thiếu trả `null`), `retention` & `audit-logs` bật khi `APP_TIER >= 2`.
- `notification-service` (8814): thêm consumer cho `inventory.events`, `payment.events` (`REFUND_*`, `SHIFT_CLOSED`), `review.events` (`LOW_RATING`), và tầng 3: `hr.events`, `campaign.events`.

## B6.2 `inventory-service` (8817, schema `inventory_db`, Tầng 2)
- Bảng: `ingredient`, `ingredient_batch`, `supplier`, `purchase_receipt`, `purchase_receipt_line`, `recipe`, `recipe_line`, `option_adjustment`, `stock_movement`, `stocktake`, `stocktake_line`, `stock_alert`, `consumed_order` (`order_id` PK), `outbox_event`, `processed_event`.
- Nghe `order.events` (`ORDER_STATUS_CHANGED` sang `PREPARING`) -> gọi `GET /internal/orders/{id}` -> trừ FEFO (khoá dòng lô `FOR UPDATE`), ghi `consumed_order` chống trừ 2 lần -> phát `CONSUMED`, `AVAILABILITY_CHANGE`, `STOCK_ALERT`. Job 06:00 VN kiểm lô sắp hết hạn ≤ 3 ngày (khoá Redis). Seed ~15 nguyên liệu, 2 nhà cung cấp, công thức cho các món mẫu.

## B6.3 `marketing-service` (8818, schema `marketing_db`, Tầng 2 + Chiến dịch Tầng 3)
- Bảng: `loyalty_account`, `points_ledger` (unique `(reason, ref_id)`), `loyalty_order`, `voucher`, `voucher_redemption`, `reward`, `review`, `review_photo`, `review_case`, `campaign`, `campaign_delivery`, `outbox_event`, `processed_event`.
- Internal `/internal/promotions/preview|reserve|{id}/commit|{id}/release`.
- Nghe `order.events` (`REJECTED`/`CANCELLED` -> `RELEASE`; `COMPLETED` -> `EARN` + tính hạng), `payment.events` (`REFUND_PROCESSED` `full=true` -> `REVERSE`). Job 02:00 VN tính lại hạng.
- Đánh giá + lưu ảnh `/data/review-photos/{uuid}.{ext}` kiểm magic bytes, phát `review.events`.
- Tầng 3 Chiến dịch: phân khúc `NEW`/`RETURNING`/`INACTIVE`, cập nhật trạng thái `DRAFT -> SENT` có điều kiện chống gửi trùng, cấp voucher cá nhân + phát `campaign.events` `CAMPAIGN_DELIVERY`.

## B6.4 `hr-service` (8820, schema `hr_db`, Tầng 3)
- Bảng: `staff_profile` (đồng bộ từ `user-service GET /internal/users/staff` khi khởi động + nghe `user.events` `STAFF_CHANGED`), `schedule_slot`, `swap_request`, `attendance`, `payroll_line`, `outbox_event`, `processed_event`.
- Kiểm trùng lịch, chấm công (`late > 10m`, `ALREADY_CHECKED_IN`, `NOT_CHECKED_IN`), đổi ca (`SWAP_REQUESTED`, `SWAP_DECIDED`), bảng lương tách 8h đầu/ngày VN & `finalize`.

## B6.5 Mở rộng Tầng 3 của các service khác
- `order-service`: Đơn nhóm trong Redis `group:{code}` (TTL `expiresAt`), `participantToken`, `GROUP_ORDER_LOCKED` (409), `GROUP_ORDER_EXPIRED` (410), SSE `/api/group-orders/{code}/stream` + Redis pub/sub `rt:group`.
- `store-service`: Đặt bàn (`reservation`), `RESERVATION_UNAVAILABLE`, job mỗi phút chuyển `RESERVED` 30p trước giờ hẹn & trả `EMPTY` khi no-show; nhiều chi nhánh (`POST /api/store/branches`, lọc theo `X-Branch-Id`).
- `payment-service`: Tách bill (`bill`, `bill_item`) theo phương pháp Largest Remainder để tổng bill = `order.total`.
- `recommendation-service`: Quiz khẩu vị (`recommendation_db`: `quiz_question`, `quiz_option`, `quiz_option_weight`, `taste_profile`), gọi `product-service POST /internal/products/query`, trả tối đa 6 món.

## B6.6 Lời gọi nội bộ Tầng 2 & 3
- `order -> marketing`: `POST /internal/promotions/preview|reserve|{id}/commit|{id}/release`
- `order, payment -> user`: `POST /internal/approvals/consume`
- `order -> store`: `GET /internal/delivery/quote?branchId&lat&lng&subtotal`
- `inventory, marketing -> order`: `GET /internal/orders/{id}`
- `recommendation -> product`: `POST /internal/products/query`
- `hr -> user`: `GET /internal/users/staff`

## B13.1 & B13.2 Kiểm thử Tầng 2 & 3
- **U5**: Tách bill largest remainder (1..20 người, JaCoCo ≥ 90% LINE).
- **U6**: Ca tiền mặt (`expectedCash`, `variance`, > 50.000 bắt buộc note) & hoàn tiền (`REFUND_EXCEEDS_PAID`).
- **U8**: Điểm thưởng, hạng thành viên, không âm.
- **U9**: Kho FEFO, `option_adjustment`, `INSUFFICIENT_STOCK`.
- **U10**: Bảng lương H8.7, ca qua nửa đêm, ranh giới 8 giờ, dòng đã `finalize` không tính lại.
- **I5**: Hoàn tiền từng phần & đóng ca.
- **I13**: Đơn nhóm (`GROUP_ORDER_LOCKED`, `GROUP_ORDER_EXPIRED`), đặt bàn (`RESERVATION_UNAVAILABLE`), tách bill.

