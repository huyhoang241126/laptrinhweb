import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Coffee, Utensils, Users, ShieldCheck, Store, KeyRound, FileSearch,
  Package, BarChart3, HeartHandshake, Ticket, UserCheck, ArrowLeft, LogOut,
} from 'lucide-react';
import { clsx } from 'clsx';
import { useAuthStore } from '@/store/authStore';
import { useBranchStore } from '@/store/branchStore';
import { usePerm } from '@/auth/guards';
import { authApi, storeApi } from '@/api/endpoints';
import { useFeatures } from '@/components/ui/FeatureGate';
import { useInventoryAlertCount } from '@/realtime/RealtimeProvider';
import { ROLE_LABEL } from '@/lib/labels';
import { BRAND_NAME } from '@/lib/constants';

export function AdminLayout() {
  const user = useAuthStore((s) => s.user);
  const refreshToken = useAuthStore((s) => s.refreshToken);
  const logout = useAuthStore((s) => s.logout);
  const branchId = useBranchStore((s) => s.branchId);
  const setBranchId = useBranchStore((s) => s.setBranchId);
  const features = useFeatures().data?.features;
  const invAlertCount = useInventoryAlertCount();
  const qc = useQueryClient();
  const nav = useNavigate();

  const canMenu = usePerm('MENU_MANAGE');
  const canStaff = usePerm('STAFF_MANAGE');
  const canConfig = usePerm('CONFIG_MANAGE');
  const canApproval = usePerm('APPROVAL_ISSUE');
  const canReport = usePerm('REPORT_VIEW');
  const canInventory = usePerm('INVENTORY_MANAGE');
  const canCrm = usePerm('CRM_MANAGE');
  const canVouchers = usePerm('VOUCHER_MANAGE');
  const canAudit = usePerm('AUDIT_VIEW');
  const canHr = usePerm('HR_MANAGE');

  const branchesQ = useQuery({
    queryKey: ['branches'],
    queryFn: storeApi.branches,
    enabled: Boolean(features?.multiBranch),
  });

  const handleLogout = async () => {
    try { await authApi.logout(refreshToken); } catch { /* ignore */ }
    logout();
    nav('/login');
  };

  const handleBranchChange = (nextId: number) => {
    setBranchId(nextId);
    qc.invalidateQueries();
  };

  const coreLinks = [
    canMenu && { to: '/admin/menu', label: 'Thực đơn', icon: Utensils },
    canStaff && { to: '/admin/staff', label: 'Nhân viên', icon: Users },
    canConfig && { to: '/admin/roles', label: 'Phân quyền', icon: ShieldCheck },
    canConfig && { to: '/admin/store', label: 'Cửa hàng & Bàn', icon: Store },
    canApproval && { to: '/admin/approvals', label: 'Mã xác nhận', icon: KeyRound },
    canReport && { to: '/admin/reports', label: 'Báo cáo doanh thu', icon: BarChart3 },
  ].filter(Boolean) as { to: string; label: string; icon: typeof Utensils; badge?: number }[];

  const extLinks = [
    canInventory && features?.inventory && { to: '/admin/ext/inventory', label: 'Kho nguyên liệu', icon: Package, badge: invAlertCount },
    canCrm && features?.crm && { to: '/admin/ext/crm', label: 'CRM & Chiến dịch', icon: HeartHandshake },
    canVouchers && features?.vouchers && { to: '/admin/ext/vouchers', label: 'Voucher & Điểm', icon: Ticket },
    canAudit && features?.audit && { to: '/admin/audit', label: 'Nhật ký Audit', icon: FileSearch },
    canHr && features?.hr && { to: '/admin/ext/hr', label: 'Nhân sự & Lương', icon: UserCheck },
  ].filter(Boolean) as { to: string; label: string; icon: typeof Package; badge?: number }[];

  return (
    <div className="min-h-screen flex flex-col lg:flex-row bg-cream text-espresso">
      <aside className="lg:w-64 bg-espresso text-foam flex flex-col shrink-0">
        <div className="p-4 border-b border-foam/10">
          <Link to="/" className="flex items-center gap-2 font-heading font-bold text-lg">
            <Coffee className="w-5 h-5 text-caramel" />
            <span>{BRAND_NAME} Admin</span>
          </Link>
        </div>

        {features?.multiBranch && branchesQ.data && branchesQ.data.length > 0 && (
          <div className="px-3 pt-3">
            <label className="block text-[11px] text-foam/60 mb-1" htmlFor="admin-branch-select">Chi nhánh làm việc</label>
            <select
              id="admin-branch-select"
              value={branchId}
              onChange={(e) => handleBranchChange(Number(e.target.value))}
              className="w-full rounded-lg bg-foam text-espresso font-medium text-xs px-2.5 py-2 border border-foam/30 focus:outline-none focus:ring-2 focus:ring-caramel"
            >
              {branchesQ.data.map((b) => (
                <option key={b.id} value={b.id} className="bg-foam text-espresso">{b.name}</option>
              ))}
            </select>
          </div>
        )}

        <nav className="p-2 flex lg:flex-col gap-1 overflow-x-auto flex-1">
          {coreLinks.map((l) => {
            const Icon = l.icon;
            return (
              <NavLink
                key={l.to}
                to={l.to}
                className={({ isActive }) =>
                  clsx(
                    'flex items-center gap-2.5 px-3 py-2.5 rounded-xl text-sm font-medium whitespace-nowrap transition-colors',
                    isActive ? 'bg-caramel text-white' : 'text-foam/80 hover:bg-foam/10 hover:text-foam',
                  )
                }
              >
                <Icon className="w-4 h-4" />{l.label}
              </NavLink>
            );
          })}

          {extLinks.length > 0 && (
            <>
              <div className="hidden lg:block px-3 pt-4 pb-1 text-[11px] uppercase tracking-wider text-foam/40 font-semibold">
                Quản trị nâng cao
              </div>
              {extLinks.map((l) => {
                const Icon = l.icon;
                return (
                  <NavLink
                    key={l.to}
                    to={l.to}
                    className={({ isActive }) =>
                      clsx(
                        'flex items-center justify-between gap-2 px-3 py-2.5 rounded-xl text-sm whitespace-nowrap transition-colors',
                        isActive ? 'bg-caramel text-white font-medium' : 'text-foam/80 hover:bg-foam/10 hover:text-foam',
                      )
                    }
                  >
                    <span className="flex items-center gap-2.5"><Icon className="w-4 h-4" />{l.label}</span>
                    {l.badge !== undefined && l.badge > 0 && (
                      <span className="bg-brick text-white text-xs rounded-full px-1.5 py-0.5 tabular-nums">{l.badge}</span>
                    )}
                  </NavLink>
                );
              })}
            </>
          )}

          <Link to="/staff/orders" className="flex items-center gap-2.5 px-3 py-2.5 rounded-xl text-sm font-medium text-caramel hover:bg-foam/10 whitespace-nowrap lg:mt-4">
            <ArrowLeft className="w-4 h-4" />Về vận hành
          </Link>
        </nav>

        <div className="p-3 border-t border-foam/10 flex items-center justify-between gap-2 text-xs">
          <div className="truncate">
            <div className="font-semibold truncate">{user?.fullName}</div>
            <div className="text-foam/60">{user ? ROLE_LABEL[user.role] : ''}</div>
          </div>
          <button onClick={handleLogout} className="p-2 rounded-lg hover:bg-foam/10 text-foam/80" title="Đăng xuất">
            <LogOut className="w-4 h-4" />
          </button>
        </div>
      </aside>

      <main className="flex-1 p-4 sm:p-6 overflow-x-hidden">
        <Outlet />
      </main>
    </div>
  );
}
