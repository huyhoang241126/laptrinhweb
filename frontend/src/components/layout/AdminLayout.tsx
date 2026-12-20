import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom';
import {
  Coffee, Utensils, Users, ShieldCheck, Store, KeyRound,
  Package, BarChart3, HeartHandshake, Ticket, UserCheck, ArrowLeft, LogOut,
} from 'lucide-react';
import { clsx } from 'clsx';
import { useAuthStore } from '@/store/authStore';
import { usePerm } from '@/auth/guards';
import { authApi } from '@/api/endpoints';
import { ROLE_LABEL } from '@/lib/labels';
import { BRAND_NAME } from '@/lib/constants';

export function AdminLayout() {
  const user = useAuthStore((s) => s.user);
  const refreshToken = useAuthStore((s) => s.refreshToken);
  const logout = useAuthStore((s) => s.logout);
  const nav = useNavigate();

  const canMenu = usePerm('MENU_MANAGE');
  const canStaff = usePerm('STAFF_MANAGE');
  const canConfig = usePerm('CONFIG_MANAGE');
  const canApproval = usePerm('APPROVAL_ISSUE');

  const handleLogout = async () => {
    try { await authApi.logout(refreshToken); } catch { /* ignore */ }
    logout();
    nav('/login');
  };

  const coreLinks = [
    canMenu && { to: '/admin/menu', label: 'Thực đơn', icon: Utensils },
    canStaff && { to: '/admin/staff', label: 'Nhân viên', icon: Users },
    canConfig && { to: '/admin/roles', label: 'Phân quyền', icon: ShieldCheck },
    canConfig && { to: '/admin/store', label: 'Cửa hàng & Bàn', icon: Store },
    canApproval && { to: '/admin/approvals', label: 'Mã xác nhận', icon: KeyRound },
  ].filter(Boolean) as { to: string; label: string; icon: typeof Utensils }[];

  const extLinks = [
    { to: '/admin/ext/inventory', label: 'Kho nguyên liệu', icon: Package },
    { to: '/admin/ext/reports', label: 'Báo cáo', icon: BarChart3 },
    { to: '/admin/ext/crm', label: 'CRM Khách hàng', icon: HeartHandshake },
    { to: '/admin/ext/vouchers', label: 'Voucher & Điểm', icon: Ticket },
    { to: '/admin/ext/hr', label: 'Nhân sự & Ca', icon: UserCheck },
  ];

  return (
    <div className="min-h-screen flex flex-col lg:flex-row bg-cream text-espresso">
      <aside className="lg:w-64 bg-espresso text-foam flex flex-col shrink-0">
        <div className="p-4 border-b border-foam/10">
          <Link to="/" className="flex items-center gap-2 font-heading font-bold text-lg">
            <Coffee className="w-5 h-5 text-caramel" />
            <span>{BRAND_NAME} Admin</span>
          </Link>
        </div>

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

          <div className="hidden lg:block px-3 pt-4 pb-1 text-[11px] uppercase tracking-wider text-foam/40 font-semibold">
            Tầng mở rộng (2 / 3)
          </div>
          {extLinks.map((l) => {
            const Icon = l.icon;
            return (
              <NavLink
                key={l.to}
                to={l.to}
                className={({ isActive }) =>
                  clsx(
                    'flex items-center gap-2.5 px-3 py-2 rounded-xl text-sm whitespace-nowrap transition-colors',
                    isActive ? 'bg-foam/20 text-foam' : 'text-foam/60 hover:bg-foam/10 hover:text-foam',
                  )
                }
              >
                <Icon className="w-4 h-4" />{l.label}
              </NavLink>
            );
          })}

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

