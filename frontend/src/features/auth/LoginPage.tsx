import { useState } from 'react';
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { useMutation } from '@tanstack/react-query';
import { Coffee } from 'lucide-react';
import { toast } from 'sonner';
import { authApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { useAuthStore, isStaffRole } from '@/store/authStore';
import { USE_MOCKS } from '@/lib/config';
import { Button, Card, Field, Input } from '@/components/ui/kit';

export function LoginPage() {
  const [identifier, setIdentifier] = useState('');
  const [password, setPassword] = useState('');
  const [sp] = useSearchParams();
  const loc = useLocation();
  const nav = useNavigate();
  const setSession = useAuthStore((s) => s.setSession);

  const from = (loc.state as { from?: string } | null)?.from;

  const loginMut = useMutation({
    mutationFn: authApi.login,
    onSuccess: (res) => {
      setSession(res);
      toast.success(`Xin chào, ${res.user.fullName}!`);
      if (from && !from.startsWith('/login')) {
        nav(from, { replace: true });
      } else if (isStaffRole(res.user)) {
        if (res.user.role === 'BARISTA') nav('/staff/kds', { replace: true });
        else if (res.user.role === 'OWNER') nav('/admin/menu', { replace: true });
        else nav('/staff/orders', { replace: true });
      } else {
        nav('/menu', { replace: true });
      }
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const onSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!identifier.trim() || !password) return;
    loginMut.mutate({ identifier: identifier.trim(), password });
  };

  const quickFill = (id: string, pw = 'Moc12345') => {
    setIdentifier(id);
    setPassword(pw);
  };

  return (
    <div className="max-w-md mx-auto py-8">
      <Card className="p-6 sm:p-8">
        <div className="text-center mb-6">
          <Coffee className="w-10 h-10 text-caramel mx-auto mb-2" />
          <h1 className="text-2xl font-heading font-bold">Đăng nhập</h1>
          <p className="text-sm text-roast mt-1">Nhập email hoặc số điện thoại để tiếp tục</p>
        </div>

        {sp.get('expired') === '1' && (
          <div className="mb-4 rounded-xl bg-amber-100 text-amber-900 px-3 py-2 text-xs">
            Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.
          </div>
        )}

        <form onSubmit={onSubmit} className="space-y-4">
          <Field label="Email hoặc SĐT">
            <Input
              value={identifier}
              onChange={(e) => setIdentifier(e.target.value)}
              placeholder="vd: customer@moc.vn hoặc 0901234567"
              autoComplete="username"
              required
            />
          </Field>
          <Field label="Mật khẩu">
            <Input
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="••••••••"
              autoComplete="current-password"
              required
            />
          </Field>
          <Button type="submit" className="w-full" loading={loginMut.isPending}>
            Đăng nhập
          </Button>
        </form>

        <p className="text-center text-sm text-roast mt-4">
          Chưa có tài khoản?{' '}
          <Link to="/register" className="text-caramel font-semibold hover:underline">Đăng ký ngay</Link>
        </p>

        {USE_MOCKS && (
          <div className="mt-6 pt-4 border-t border-roast/10">
            <p className="text-xs font-semibold text-roast mb-2">Tài khoản demo (Mock):</p>
            <div className="flex flex-wrap gap-1.5">
              {[
                { label: 'Khách', id: 'customer@moc.vn' },
                { label: 'Phục vụ', id: 'waiter@moc.vn' },
                { label: 'Pha chế', id: 'barista@moc.vn' },
                { label: 'Thu ngân', id: 'cashier@moc.vn' },
                { label: 'Quản lý ca', id: 'manager@moc.vn' },
                { label: 'Chủ quán', id: 'owner@moc.vn' },
              ].map((a) => (
                <button
                  key={a.id}
                  type="button"
                  onClick={() => quickFill(a.id)}
                  className="text-xs px-2.5 py-1 rounded-lg bg-roast/10 hover:bg-roast/20 text-espresso"
                >
                  {a.label}
                </button>
              ))}
            </div>
          </div>
        )}
      </Card>
    </div>
  );
}

