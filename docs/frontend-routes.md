# Bảng Đối chiếu Route Frontend (Repo ↔ Đặc tả F5)

Mọi tính năng Tầng 2/3 được bảo vệ bởi `<FeatureGate>` (dựa trên `GET /api/system/features`, hiển thị "Cần bật tầng 2" / "Cần bật tầng 3" khi tắt) và `<RouteGuard perm="...">` (ẩn trên menu nếu thiếu quyền). `ExtensionFeaturePage` đã bị xoá hoàn toàn.

| Đường dẫn trong Repo | Nhóm | Tầng | Component | Quyền / Vai trò | Cờ Feature |
|---|---|---|---|---|---|
| `/t/:qrToken` | Khách | 1 | `TableLandingPage` | Public | — |
| `/`, `/menu`, `/login`, `/register` | Khách | 1 | `HomePage`, `MenuPage`, `LoginPage`, `RegisterPage` | Public | — |
| `/profile` | Khách | 1 | `ProfilePage` | Auth (trừ GUEST) | — |
| `/cart`, `/checkout` | Khách | 1–3 | `CartPage` (+ delivery, voucher/điểm, `?group=code`) | `GUEST`, `CUSTOMER` | `delivery`, `vouchers`, `loyalty`, `groupOrder` |
| `/orders`, `/orders/:id` | Khách | 1 | `OrdersPage`, `OrderDetailPage` | `GUEST`, `CUSTOMER` | — |
| `/account/loyalty` | Khách | 2 | `LoyaltyPage` | `CUSTOMER` | `loyalty` |
| `/orders/:id/review` | Khách | 2 | `OrderReviewPage` | `CUSTOMER` | `reviews` |
| `/g/:code` | Khách | 3 | `GroupOrderPage` | Public (`participantToken`) | `groupOrder` |
| `/quiz` | Khách | 3 | `QuizPage` | Public | `quiz` |
| `/reservations`, `/reservations/new` | Khách | 3 | `ReservationsPage`, `ReservationNewPage` | `CUSTOMER` | `reservations` |
| `/staff/inbox` | Nhân viên | 1 | `InboxPage` | `ORDER_CONFIRM` | — |
| `/staff/pos` | Nhân viên | 1–2 | `PosPage` (+ cảnh báo ca tiền mặt) | `ORDER_POS_CREATE` | `shifts` |
| `/staff/orders` | Nhân viên | 1–3 | `StaffOrdersPage` (+ `ApprovalCodeModal`, `SplitBillModal`) | `ORDER_VIEW_ALL` | `payments` |
| `/staff/kds` | Nhân viên | 1 | `KdsPage` | `ORDER_KDS` | `kds` |
| `/staff/tables` | Nhân viên | 1 | `TablesPage` | `TABLE_VIEW` / `TABLE_MANAGE` | — |
| `/staff/menu-toggle` | Nhân viên | 1 | `MenuTogglePage` | `MENU_TOGGLE` | — |
| `/staff/shift` | Nhân viên | 2 | `ShiftPage` | `SHIFT_OPERATE` | `shifts` |
| `/staff/shifts` | Nhân viên | 2 | `ShiftsHistoryPage` | `SHIFT_VIEW_ALL` | `shifts` |
| `/staff/refunds` | Nhân viên | 2 | `RefundsPage` | `REFUND_EXECUTE` | `refunds` |
| `/staff/reviews` | Nhân viên | 2 | `ReviewsModerationPage` | `REVIEW_MODERATE` | `reviews` |
| `/staff/reservations` | Nhân viên | 3 | `StaffReservationsPage` | `RESERVATION_MANAGE` | `reservations` |
| `/staff/schedule` | Nhân viên | 3 | `StaffSchedulePage` | `HR_SELF` | `hr` |
| `/admin/menu` | Chủ quán | 1 | `AdminMenuPage` | `MENU_MANAGE` | — |
| `/admin/staff` | Chủ quán | 1 | `AdminStaffPage` | `STAFF_MANAGE` | — |
| `/admin/roles` | Chủ quán | 1 | `AdminRolesPage` | `CONFIG_MANAGE` | — |
| `/admin/store` | Chủ quán | 1–3 | `AdminStorePage` (+ thêm chi nhánh) | `CONFIG_MANAGE` | `multiBranch` |
| `/admin/approvals` | Chủ quán | 1 | `AdminApprovalsPage` | `APPROVAL_ISSUE` | — |
| `/admin/reports` (`ext/reports` redirect) | Chủ quán | 1–2 | `AdminReportsPage` (+ lợi nhuận, khách quay lại, ca tiền mặt) | `REPORT_VIEW` | `reports`, `finance` |
| `/admin/ext/inventory` | Chủ quán | 2 | `AdminInventoryPage` (8 tab đầy đủ) | `INVENTORY_MANAGE` | `inventory` |
| `/admin/ext/crm` | Chủ quán | 2–3 | `AdminCrmPage` (+ Chiến dịch) | `CRM_MANAGE` | `crm` |
| `/admin/ext/vouchers` | Chủ quán | 2 | `AdminVouchersPage` (+ Phần thưởng) | `VOUCHER_MANAGE` | `vouchers` |
| `/admin/audit` | Chủ quán | 2 | `AdminAuditPage` (chỉ đọc + diff) | `AUDIT_VIEW` | `audit` |
| `/admin/ext/hr` | Chủ quán | 3 | `AdminHrPage` (hồ sơ, lịch, đổi ca, chấm công, bảng lương + CSV) | `HR_MANAGE` | `hr` |

