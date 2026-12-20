import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useMutation } from '@tanstack/react-query';
import { Coffee } from 'lucide-react';
import { toast } from 'sonner';
import { authApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { useAuthStore } from '@/store/authStore';
import { Button, Card, Field, Input } from '@/components/ui/kit';

export function RegisterPage() {
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [phone, setPhone] = useState('');
  const [password, setPassword] = useState('');
  const [err, setErr] = useState<string | null>(null);
  const setSession = useAuthStore((s) => s.setSession);
  const nav = useNavigate();

  const regMut = useMutation({
    mutationFn: authApi.register,
    onSuccess: (res) => {
      setSession(res);
      toast.success('Đăng ký thành công!');
      nav('/menu', { replace: true });
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const onSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setErr(null);
    if (password.length < 8 || !/[a-zA-Z]/.test(password) || !/\d/.test(password)) {
      setErr('Mật khẩu cần tối thiểu 8 ký tự, gồm cả chữ và số.');
      return;
    }
    regMut.mutate({ fullName: fullName.trim(), email: email.trim(), phone: phone.trim(), password });
  };

  return (
    <div className="max-w-md mx-auto py-8">
      <Card className="p-6 sm:p-8">
        <div className="text-center mb-6">
          <Coffee className="w-10 h-10 text-caramel mx-auto mb-2" />
          <h1 className="text-2xl font-heading font-bold">Tạo tài khoản</h1>
          <p className="text-sm text-roast mt-1">Đặt mang đi, tích điểm và theo dõi đơn hàng dễ dàng</p>
        </div>

        <form onSubmit={onSubmit} className="space-y-4">
          <Field label="Họ và tên">
            <Input value={fullName} onChange={(e) => setFullName(e.target.value)} placeholder="Nguyễn Văn A" required />
          </Field>
          <Field label="Email">
            <Input type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="ban@email.com" required />
          </Field>
          <Field label="Số điện thoại">
            <Input value={phone} onChange={(e) => setPhone(e.target.value)} placeholder="0901234567" required />
          </Field>
          <Field label="Mật khẩu" error={err ?? undefined} hint="Tối thiểu 8 ký tự, gồm chữ và số">
            <Input type="password" value={password} onChange={(e) => setPassword(e.target.value)} required />
          </Field>
          <Button type="submit" className="w-full" loading={regMut.isPending}>
            Đăng ký
          </Button>
        </form>

        <p className="text-center text-sm text-roast mt-4">
          Đã có tài khoản?{' '}
          <Link to="/login" className="text-caramel font-semibold hover:underline">Đăng nhập</Link>
        </p>
      </Card>
    </div>
  );
}

