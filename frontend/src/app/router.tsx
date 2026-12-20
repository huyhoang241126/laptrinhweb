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
import { CartPage } from '@/features/cart/CartPage';
import { OrdersPage } from '@/features/orders/OrdersPage';
import { OrderDetailPage } from '@/features/orders/OrderDetailPage';
import { InboxPage } from '@/features/staff/InboxPage';
import { PosPage } from '@/features/staff/PosPage';
import { StaffOrdersPage } from '@/features/staff/StaffOrdersPage';
import { KdsPage } from '@/features/staff/KdsPage';
import { TablesPage } from '@/features/staff/TablesPage';
import { MenuTogglePage } from '@/features/staff/MenuTogglePage';
import { AdminMenuPage } from '@/features/admin/AdminMenuPage';
import { AdminStaffPage } from '@/features/admin/AdminStaffPage';
import { AdminRolesPage } from '@/features/admin/AdminRolesPage';
import { AdminStorePage } from '@/features/admin/AdminStorePage';
import { AdminApprovalsPage } from '@/features/admin/AdminApprovalsPage';
import { ExtensionFeaturePage } from '@/features/admin/ExtensionFeaturePage';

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
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route
            path="/profile"
            element={
              <RequireAuth allowGuest={false}>
                <ProfilePage />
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

          {/* Tier 2/3 Extension Modules */}
          <Route path="ext/inventory" element={<ExtensionFeaturePage title="Kho nguyên liệu" featureKey="inventory" />} />
          <Route path="ext/reports" element={<ExtensionFeaturePage title="Báo cáo doanh thu" featureKey="reports" />} />
          <Route path="ext/crm" element={<ExtensionFeaturePage title="CRM Khách hàng" featureKey="crm" />} />
          <Route path="ext/vouchers" element={<ExtensionFeaturePage title="Voucher & Điểm thưởng" featureKey="vouchers" />} />
          <Route path="ext/hr" element={<ExtensionFeaturePage title="Nhân sự & Lịch ca" featureKey="hr" />} />
        </Route>

        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </BrowserRouter>
  );
}

