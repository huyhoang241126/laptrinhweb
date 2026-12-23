import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { RequireAuth, RouteGuard } from '@/auth/guards';
import { CustomerLayout } from '@/components/layout/CustomerLayout';
import { StaffLayout } from '@/components/layout/StaffLayout';
import { AdminLayout } from '@/components/layout/AdminLayout';
import { TableLandingPage } from '@/features/guest/TableLandingPage';
import { LoginPage } from '@/features/auth/LoginPage';
import { RegisterPage } from '@/features/auth/RegisterPage';
import { ProfilePage } from '@/features/auth/ProfilePage';
import { HomePage } from '@/features/menu/HomePage';
import { MenuPage } from '@/features/menu/MenuPage';
import { ProductDetailPage } from '@/features/menu/ProductDetailPage';
import { CartPage } from '@/features/cart/CartPage';
import { OrdersPage } from '@/features/orders/OrdersPage';
import { OrderDetailPage } from '@/features/orders/OrderDetailPage';
import { OrderReviewPage } from '@/features/orders/OrderReviewPage';
import { LoyaltyPage } from '@/features/account/LoyaltyPage';
import { GroupOrderPage } from '@/features/group/GroupOrderPage';
import { QuizPage } from '@/features/quiz/QuizPage';
import { ReservationNewPage } from '@/features/reservations/ReservationNewPage';
import { ReservationsPage } from '@/features/reservations/ReservationsPage';
import { InboxPage } from '@/features/staff/InboxPage';
import { PosPage } from '@/features/staff/PosPage';
import { StaffOrdersPage } from '@/features/staff/StaffOrdersPage';
import { KdsPage } from '@/features/staff/KdsPage';
import { TablesPage } from '@/features/staff/TablesPage';
import { MenuTogglePage } from '@/features/staff/MenuTogglePage';
import { ShiftPage } from '@/features/staff/ShiftPage';
import { ShiftsHistoryPage } from '@/features/staff/ShiftsHistoryPage';
import { RefundsPage } from '@/features/staff/RefundsPage';
import { ReviewsModerationPage } from '@/features/staff/ReviewsModerationPage';
import { StaffReservationsPage } from '@/features/staff/StaffReservationsPage';
import { StaffSchedulePage } from '@/features/staff/StaffSchedulePage';
import { AdminMenuPage } from '@/features/admin/AdminMenuPage';
import { AdminStaffPage } from '@/features/admin/AdminStaffPage';
import { AdminRolesPage } from '@/features/admin/AdminRolesPage';
import { AdminStorePage } from '@/features/admin/AdminStorePage';
import { AdminApprovalsPage } from '@/features/admin/AdminApprovalsPage';
import { AdminReportsPage } from '@/features/admin/AdminReportsPage';
import { AdminInventoryPage } from '@/features/admin/AdminInventoryPage';
import { AdminCrmPage } from '@/features/admin/AdminCrmPage';
import { AdminVouchersPage } from '@/features/admin/AdminVouchersPage';
import { AdminAuditPage } from '@/features/admin/AdminAuditPage';
import { AdminHrPage } from '@/features/admin/AdminHrPage';

export function AppRouter() {
  return (
    <BrowserRouter>
      <Routes>
        {/* QR Table Landing */}
        <Route path="/t/:qrToken" element={<TableLandingPage />} />

        {/* Customer & Public Routes */}
        <Route element={<CustomerLayout />}>
          <Route path="/" element={<HomePage />} />
          <Route path="/menu" element={<MenuPage />} />
          <Route path="/menu/:id" element={<ProductDetailPage />} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route path="/quiz" element={<QuizPage />} />
          <Route path="/g/:code" element={<GroupOrderPage />} />
          <Route
            path="/profile"
            element={
              <RequireAuth allowGuest={false}>
                <ProfilePage />
              </RequireAuth>
            }
          />
          <Route
            path="/account/loyalty"
            element={
              <RequireAuth roles={['CUSTOMER']}>
                <LoyaltyPage />
              </RequireAuth>
            }
          />
          <Route
            path="/cart"
            element={
              <RequireAuth roles={['GUEST', 'CUSTOMER']}>
                <CartPage />
              </RequireAuth>
            }
          />
          <Route
            path="/checkout"
            element={
              <RequireAuth roles={['GUEST', 'CUSTOMER']}>
                <CartPage />
              </RequireAuth>
            }
          />
          <Route
            path="/orders"
            element={
              <RequireAuth roles={['GUEST', 'CUSTOMER']}>
                <OrdersPage />
              </RequireAuth>
            }
          />
          <Route
            path="/orders/:id"
            element={
              <RequireAuth roles={['GUEST', 'CUSTOMER']}>
                <OrderDetailPage />
              </RequireAuth>
            }
          />
          <Route
            path="/orders/:id/review"
            element={
              <RequireAuth roles={['CUSTOMER']}>
                <OrderReviewPage />
              </RequireAuth>
            }
          />
          <Route
            path="/reservations"
            element={
              <RequireAuth roles={['CUSTOMER']}>
                <ReservationsPage />
              </RequireAuth>
            }
          />
          <Route
            path="/reservations/new"
            element={
              <RequireAuth roles={['CUSTOMER']}>
                <ReservationNewPage />
              </RequireAuth>
            }
          />
        </Route>

        {/* Staff Routes */}
        <Route
          path="/staff"
          element={
            <RequireAuth allowGuest={false}>
              <StaffLayout />
            </RequireAuth>
          }
        >
          <Route index element={<Navigate to="/staff/orders" replace />} />
          <Route path="inbox" element={<RouteGuard perm="ORDER_CONFIRM"><InboxPage /></RouteGuard>} />
          <Route path="pos" element={<RouteGuard perm="ORDER_POS_CREATE"><PosPage /></RouteGuard>} />
          <Route path="orders" element={<RouteGuard perm="ORDER_VIEW_ALL"><StaffOrdersPage /></RouteGuard>} />
          <Route path="kds" element={<RouteGuard perm="ORDER_KDS"><KdsPage /></RouteGuard>} />
          <Route path="tables" element={<RouteGuard any={['TABLE_VIEW', 'TABLE_MANAGE']}><TablesPage /></RouteGuard>} />
          <Route path="menu-toggle" element={<RouteGuard perm="MENU_TOGGLE"><MenuTogglePage /></RouteGuard>} />
          <Route path="shift" element={<RouteGuard perm="SHIFT_OPERATE"><ShiftPage /></RouteGuard>} />
          <Route path="shifts" element={<RouteGuard perm="SHIFT_VIEW_ALL"><ShiftsHistoryPage /></RouteGuard>} />
          <Route path="refunds" element={<RouteGuard perm="REFUND_EXECUTE"><RefundsPage /></RouteGuard>} />
          <Route path="reviews" element={<RouteGuard perm="REVIEW_MODERATE"><ReviewsModerationPage /></RouteGuard>} />
          <Route path="reservations" element={<RouteGuard perm="RESERVATION_MANAGE"><StaffReservationsPage /></RouteGuard>} />
          <Route path="schedule" element={<RouteGuard perm="HR_SELF"><StaffSchedulePage /></RouteGuard>} />
        </Route>

        {/* Admin Routes */}
        <Route
          path="/admin"
          element={
            <RequireAuth allowGuest={false}>
              <AdminLayout />
            </RequireAuth>
          }
        >
          <Route index element={<Navigate to="/admin/menu" replace />} />
          <Route path="menu" element={<RouteGuard perm="MENU_MANAGE"><AdminMenuPage /></RouteGuard>} />
          <Route path="staff" element={<RouteGuard perm="STAFF_MANAGE"><AdminStaffPage /></RouteGuard>} />
          <Route path="roles" element={<RouteGuard perm="CONFIG_MANAGE"><AdminRolesPage /></RouteGuard>} />
          <Route path="store" element={<RouteGuard perm="CONFIG_MANAGE"><AdminStorePage /></RouteGuard>} />
          <Route path="approvals" element={<RouteGuard perm="APPROVAL_ISSUE"><AdminApprovalsPage /></RouteGuard>} />
          <Route path="reports" element={<RouteGuard perm="REPORT_VIEW"><AdminReportsPage /></RouteGuard>} />
          <Route path="audit" element={<RouteGuard perm="AUDIT_VIEW"><AdminAuditPage /></RouteGuard>} />

          {/* Keep existing ext/* paths mapped directly to real Tier 2 & 3 pages */}
          <Route path="ext/reports" element={<Navigate to="/admin/reports" replace />} />
          <Route path="ext/inventory" element={<RouteGuard perm="INVENTORY_MANAGE"><AdminInventoryPage /></RouteGuard>} />
          <Route path="ext/crm" element={<RouteGuard perm="CRM_MANAGE"><AdminCrmPage /></RouteGuard>} />
          <Route path="ext/vouchers" element={<RouteGuard perm="VOUCHER_MANAGE"><AdminVouchersPage /></RouteGuard>} />
          <Route path="ext/hr" element={<RouteGuard perm="HR_MANAGE"><AdminHrPage /></RouteGuard>} />
        </Route>

        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </BrowserRouter>
  );
}
