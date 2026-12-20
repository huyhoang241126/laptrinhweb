import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Coffee, Inbox, ShoppingCart, ClipboardList, Flame, Grid2X2, ToggleLeft, Settings, LogOut, Wifi, WifiOff } from 'lucide-react';
import { clsx } from 'clsx';
import { useAuthStore } from '@/store/authStore';
import { useAnyPerm, usePerm } from '@/auth/guards';
import { authApi, staffApi } from '@/api/endpoints';
import { useRealtimeState } from '@/realtime/RealtimeProvider';
import { ROLE_LABEL } from '@/lib/labels';
import { BRAND_NAME } from '@/lib/constants';

export function StaffLayout() {
  const user = useAuthStore((s) => s.user);
  const refreshToken = useAuthStore((s) => s.refreshToken);
  const logout = useAuthStore((s) => s.logout);
  const rtState = useRealtimeState();
  const nav = useNavigate();

  const canInbox = usePerm('ORDER_CONFIRM');
  const canPos = usePerm('ORDER_POS_CREATE');
  const canOrders = usePerm('ORDER_VIEW_ALL');
  const canKds = usePerm('ORDER_KDS');
  const canTables = useAnyPerm(['TABLE_VIEW', 'TABLE_MANAGE']);
  const canToggle = usePerm('MENU_TOGGLE');
  const canAdmin = useAnyPerm(['MENU_MANAGE', 'STAFF_MANAGE', 'CONFIG_MANAGE', 'APPROVAL_ISSUE']);

  const inboxQ = useQuery({
    queryKey: ['inbox'],
    queryFn: staffApi.inbox,
    enabled: canInbox,
  });
  const pendingCount = inboxQ.data?.length ?? 0;

  const handleLogout = async () => {
    try { await authApi.logout(refreshToken); } catch { /* ignore */ }
    logout();
    nav('/login');
  };

  const links = [
    canInbox && { to: '/staff/inbox', label: 'Chờ duyệt', icon: Inbox, badge: pendingCount },
    canPos && { to: '/staff/pos', label: 'POS Tại quầy', icon: ShoppingCart },
    canOrders && { to: '/staff/orders', label: 'Đơn hàng', icon: ClipboardList },
    canKds && { to: '/staff/kds', label: 'Bếp (KDS)', icon: Flame },
    canTables && { to: '/staff/tables', label: 'Sơ đồ bàn', icon: Grid2X2 },
    canToggle && { to: '/staff/menu-toggle', label: 'Bật/tắt món', icon: ToggleLeft },
  ].filter(Boolean) as { to: string; label: string; icon: typeof Inbox; badge?: number }[];

  return (
    <div className="min-h-screen flex flex-col lg:flex-row bg-cream text-espresso">
      <aside className="lg:w-60 bg-espresso text-foam flex flex-col shrink-0">
        <div className="p-4 flex items-center justify-between border-b border-foam/10">
          <Link to="/" className="flex items-center gap-2 font-heading font-bold text-lg">
            <Coffee className="w-5 h-5 text-caramel" />
            <span>{BRAND_NAME}</span>
          </Link>
          <span title={`Realtime: ${rtState}`} className="inline-flex items-center gap-1 text-xs">
            {rtState === 'open' ? <Wifi className="w-4 h-4 text-sage" /> : <WifiOff className="w-4 h-4 text-amber-400" />}
          </span>
        </div>

        <nav className="p-2 flex lg:flex-col gap-1 overflow-x-auto flex-1">
          {links.map((l) => {
            const Icon = l.icon;
            return (
              <NavLink
                key={l.to}
                to={l.to}
                className={({ isActive }) =>
                  clsx(
                    'flex items-center justify-between gap-2 px-3 py-2.5 rounded-xl text-sm font-medium whitespace-nowrap transition-colors',
                    isActive ? 'bg-caramel text-white' : 'text-foam/80 hover:bg-foam/10 hover:text-foam',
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
          {canAdmin && (
            <Link to="/admin/menu" className="flex items-center gap-2.5 px-3 py-2.5 rounded-xl text-sm font-medium text-caramel hover:bg-foam/10 whitespace-nowrap lg:mt-4">
              <Settings className="w-4 h-4" />Quản trị
            </Link>
          )}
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

