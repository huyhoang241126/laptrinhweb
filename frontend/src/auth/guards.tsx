import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import type { Permission, Role } from '@/types/api';
import { useAuthStore, hasPerm } from '@/store/authStore';

export function usePerm(perm: Permission): boolean {
  return useAuthStore((s) => hasPerm(s.user, perm));
}
export function useAnyPerm(perms: Permission[]): boolean {
  return useAuthStore((s) => perms.some((p) => hasPerm(s.user, p)));
}

export function RequireAuth({ children, roles, allowGuest = true }: { children: ReactNode; roles?: Role[]; allowGuest?: boolean }) {
  const user = useAuthStore((s) => s.user);
  const loc = useLocation();
  if (!user) return <Navigate to="/login" state={{ from: loc.pathname }} replace />;
  if (!allowGuest && user.role === 'GUEST') return <Navigate to="/login" state={{ from: loc.pathname }} replace />;
  if (roles && !roles.includes(user.role)) return <Forbidden />;
  return <>{children}</>;
}

/** Ẩn UI nếu thiếu quyền. `any` = chỉ cần 1 quyền. */
export function RequirePerm({ perm, any, children, fallback = null }: { perm?: Permission; any?: Permission[]; children: ReactNode; fallback?: ReactNode }) {
  const user = useAuthStore((s) => s.user);
  const list = any ?? (perm ? [perm] : []);
  return list.some((p) => hasPerm(user, p)) ? <>{children}</> : <>{fallback}</>;
}

export function Forbidden() {
  return (
    <div className="max-w-md mx-auto text-center py-16 px-4">
      <h2 className="text-2xl font-bold mb-2">Không có quyền truy cập</h2>
      <p className="text-roast">Tài khoản của bạn không được phép xem trang này.</p>
    </div>
  );
}

export function RouteGuard({ perm, any, children }: { perm?: Permission; any?: Permission[]; children: ReactNode }) {
  return <RequireAuth allowGuest={false}><RequirePerm perm={perm} any={any} fallback={<Forbidden />}>{children}</RequirePerm></RequireAuth>;
}
