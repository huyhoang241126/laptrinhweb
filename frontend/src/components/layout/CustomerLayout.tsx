import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Coffee, Home, UtensilsCrossed, ShoppingBag, ReceiptText, User, LogIn, Briefcase, LogOut } from 'lucide-react';
import { clsx } from 'clsx';
import { useAuthStore, isStaffRole, isGuest } from '@/store/authStore';
import { authApi, cartApi } from '@/api/endpoints';
import { BRAND_NAME } from '@/lib/constants';
import { Badge } from '@/components/ui/kit';
import { useFeatures } from '@/components/ui/FeatureGate';

export function CustomerLayout() {
  const user = useAuthStore((s) => s.user);
  const refreshToken = useAuthStore((s) => s.refreshToken);
  const tableName = useAuthStore((s) => s.tableName);
  const logout = useAuthStore((s) => s.logout);
  const features = useFeatures().data?.features;
  const nav = useNavigate();

  const canCart = !!user && (user.role === 'GUEST' || user.role === 'CUSTOMER');
  const isCustomer = user?.role === 'CUSTOMER';
  const cartQ = useQuery({
    queryKey: ['cart'],
    queryFn: cartApi.get,
    enabled: canCart,
  });
  const count = cartQ.data?.itemCount ?? 0;

  const handleLogout = async () => {
    try { await authApi.logout(refreshToken); } catch { /* ignore */ }
    logout();
    nav('/');
  };

  return (
    <div className="min-h-screen flex flex-col bg-cream text-espresso pb-20 sm:pb-0">
      <header className="sticky top-0 z-40 bg-foam/95 backdrop-blur border-b border-roast/10">
        <div className="max-w-5xl mx-auto px-4 h-14 flex items-center justify-between gap-3">
          <Link to="/" className="flex items-center gap-2 font-heading font-bold text-lg text-espresso">
            <Coffee className="w-6 h-6 text-caramel" />
            <span>{BRAND_NAME}</span>
          </Link>

          <nav className="hidden sm:flex items-center gap-1 text-sm font-medium">
            <NavLink to="/" end className={({ isActive }) => clsx('px-3 py-1.5 rounded-xl', isActive ? 'bg-espresso text-foam' : 'text-roast hover:bg-roast/10')}>Trang chủ</NavLink>
            <NavLink to="/menu" className={({ isActive }) => clsx('px-3 py-1.5 rounded-xl', isActive ? 'bg-espresso text-foam' : 'text-roast hover:bg-roast/10')}>Thực đơn</NavLink>
            {features?.quiz && (
              <NavLink to="/quiz" className={({ isActive }) => clsx('px-3 py-1.5 rounded-xl', isActive ? 'bg-espresso text-foam' : 'text-roast hover:bg-roast/10')}>Tìm gu</NavLink>
            )}
            {isCustomer && features?.reservations && (
              <NavLink to="/reservations" className={({ isActive }) => clsx('px-3 py-1.5 rounded-xl', isActive ? 'bg-espresso text-foam' : 'text-roast hover:bg-roast/10')}>Đặt bàn</NavLink>
            )}
            {isCustomer && features?.loyalty && (
              <NavLink to="/account/loyalty" className={({ isActive }) => clsx('px-3 py-1.5 rounded-xl', isActive ? 'bg-espresso text-foam' : 'text-roast hover:bg-roast/10')}>Điểm &amp; Voucher</NavLink>
            )}
            {canCart && (
              <NavLink to="/cart" className={({ isActive }) => clsx('px-3 py-1.5 rounded-xl inline-flex items-center gap-1.5', isActive ? 'bg-espresso text-foam' : 'text-roast hover:bg-roast/10')}>
                Giỏ hàng {count > 0 && <span className="bg-caramel text-white text-xs rounded-full px-1.5 py-0.5 tabular-nums">{count}</span>}
              </NavLink>
            )}
            {canCart && (
              <NavLink to="/orders" className={({ isActive }) => clsx('px-3 py-1.5 rounded-xl', isActive ? 'bg-espresso text-foam' : 'text-roast hover:bg-roast/10')}>Đơn của tôi</NavLink>
            )}
          </nav>

          <div className="flex items-center gap-2">
            {tableName && (
              <Badge className="bg-caramel/15 text-roast font-semibold">{tableName}</Badge>
            )}
            {isStaffRole(user) && (
              <Link to="/staff/orders" className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-roast/10 text-espresso text-xs font-semibold hover:bg-roast/20">
                <Briefcase className="w-3.5 h-3.5" />Quản lý
              </Link>
            )}
            {user ? (
              isGuest(user) ? (
                <button onClick={handleLogout} className="inline-flex items-center gap-1 text-xs text-roast hover:text-espresso px-2 py-1 rounded-lg">
                  <LogOut className="w-4 h-4" />Thoát bàn
                </button>
              ) : (
                <Link to="/profile" className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-roast/10 text-espresso text-sm font-medium hover:bg-roast/15">
                  <User className="w-4 h-4" />
                  <span className="hidden md:inline max-w-[120px] truncate">{user.fullName}</span>
                </Link>
              )
            ) : (
              <Link to="/login" className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-espresso text-foam text-sm font-medium hover:bg-roast">
                <LogIn className="w-4 h-4" />Đăng nhập
              </Link>
            )}
          </div>
        </div>
      </header>

      <main className="flex-1 max-w-5xl w-full mx-auto px-4 py-5">
        <Outlet />
      </main>

      {/* Mobile bottom nav */}
      <nav className="sm:hidden fixed bottom-0 inset-x-0 z-40 bg-foam border-t border-roast/10 flex justify-around py-2 text-xs">
        <NavLink to="/" end className={({ isActive }) => clsx('flex flex-col items-center gap-0.5 px-3 py-1', isActive ? 'text-caramel font-semibold' : 'text-roast')}>
          <Home className="w-5 h-5" />Trang chủ
        </NavLink>
        <NavLink to="/menu" className={({ isActive }) => clsx('flex flex-col items-center gap-0.5 px-3 py-1', isActive ? 'text-caramel font-semibold' : 'text-roast')}>
          <UtensilsCrossed className="w-5 h-5" />Thực đơn
        </NavLink>
        <NavLink to="/cart" className={({ isActive }) => clsx('relative flex flex-col items-center gap-0.5 px-3 py-1', isActive ? 'text-caramel font-semibold' : 'text-roast')}>
          <ShoppingBag className="w-5 h-5" />Giỏ hàng
          {count > 0 && <span className="absolute top-0 right-1 bg-caramel text-white text-[10px] rounded-full px-1.5 tabular-nums">{count}</span>}
        </NavLink>
        <NavLink to="/orders" className={({ isActive }) => clsx('flex flex-col items-center gap-0.5 px-3 py-1', isActive ? 'text-caramel font-semibold' : 'text-roast')}>
          <ReceiptText className="w-5 h-5" />Đơn hàng
        </NavLink>
      </nav>
    </div>
  );
}
