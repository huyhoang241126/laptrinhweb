import { create } from 'zustand';
import { persist } from 'zustand/middleware';
import type { AuthResponse, AuthTokens, AuthUser, Permission } from '@/types/api';

interface AuthState {
  accessToken: string | null;
  refreshToken: string | null;
  user: AuthUser | null;
  tableToken: string | null;
  tableName: string | null;
  setSession: (r: AuthResponse) => void;
  setTokens: (t: AuthTokens, user?: AuthUser) => void;
  setTable: (token: string | null, name: string | null) => void;
  logout: () => void;
}

export const useAuthStore = create<AuthState>()(
  persist(
    (set, get) => ({
      accessToken: null, refreshToken: null, user: null, tableToken: null, tableName: null,
      setSession: (r) => set({ accessToken: r.tokens.accessToken, refreshToken: r.user.role === 'GUEST' ? null : r.tokens.refreshToken, user: r.user }),
      setTokens: (t, user) => set({ accessToken: t.accessToken, refreshToken: get().user?.role === 'GUEST' ? null : (t.refreshToken ?? get().refreshToken), user: user ?? get().user }),
      setTable: (tableToken, tableName) => set({ tableToken, tableName }),
      logout: () => set({ accessToken: null, refreshToken: null, user: null }),
    }),
    { name: 'moc-auth' },
  ),
);

export const isGuest = (u: AuthUser | null) => u?.role === 'GUEST';
export const isStaffRole = (u: AuthUser | null) => !!u && u.role !== 'GUEST' && u.role !== 'CUSTOMER';
export function hasPerm(u: AuthUser | null, p: Permission): boolean {
  return !!u && u.perms.includes(p);
}
