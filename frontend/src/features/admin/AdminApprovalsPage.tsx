import { useEffect, useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { Clock, KeyRound } from 'lucide-react';
import { toast } from 'sonner';
import { adminApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { formatCountdown } from '@/lib/format';
import type { ApprovalCode, ApprovalPurpose } from '@/types/api';
import { Button, Card, Field, Input, Select } from '@/components/ui/kit';

export function AdminApprovalsPage() {
  const [purpose, setPurpose] = useState<ApprovalPurpose>('CANCEL_PAID_ORDER');
  const [orderIdStr, setOrderIdStr] = useState('');
  const [issued, setIssued] = useState<ApprovalCode | null>(null);
  const [now, setNow] = useState(Date.now());

  useEffect(() => {
    if (!issued) return;
    const t = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(t);
  }, [issued]);

  const mut = useMutation({
    mutationFn: () => adminApi.approval(purpose, Number(orderIdStr)),
    onSuccess: (res) => {
      setIssued(res);
      setNow(Date.now());
      toast.success('Đã cấp mã xác nhận 6 số (hiệu lực 5 phút)');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const expired = issued ? new Date(issued.expiresAt).getTime() <= now : false;

  return (
    <div className="max-w-lg space-y-5">
      <div>
        <h1 className="text-2xl font-heading font-bold">Cấp mã xác nhận quản lý</h1>
        <p className="text-sm text-roast">
          Mã 6 số dùng 1 lần, có hiệu lực 5 phút và gắn đúng với đơn hàng được chỉ định.
        </p>
      </div>

      <Card className="p-5">
        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (!orderIdStr.trim()) return;
            mut.mutate();
          }}
          className="space-y-4"
        >
          <Field label="Mục đích">
            <Select value={purpose} onChange={(e) => setPurpose(e.target.value as ApprovalPurpose)}>
              <option value="CANCEL_PAID_ORDER">Huỷ đơn đã thanh toán (CANCEL_PAID_ORDER)</option>
              <option value="REFUND">Hoàn tiền (REFUND)</option>
            </Select>
          </Field>
          <Field label="ID đơn hàng (số nguyên)">
            <Input
              type="number"
              min={1}
              value={orderIdStr}
              onChange={(e) => setOrderIdStr(e.target.value)}
              placeholder="vd: 101"
              required
            />
          </Field>
          <Button type="submit" loading={mut.isPending}>
            <KeyRound className="w-4 h-4" />Cấp mã 6 số
          </Button>
        </form>
      </Card>

      {issued && (
        <Card className={`p-6 text-center space-y-2 ${expired ? 'opacity-60 border-brick/40' : 'border-caramel'}`}>
          <div className="text-xs uppercase tracking-wider text-roast">
            Mã xác nhận cho đơn #{issued.orderId} · {issued.purpose}
          </div>
          <div className="text-4xl font-mono font-bold tracking-[0.25em] text-espresso">
            {issued.code}
          </div>
          <div className={`inline-flex items-center gap-1.5 text-sm font-semibold tabular-nums ${expired ? 'text-brick' : 'text-caramel'}`}>
            <Clock className="w-4 h-4" />
            {expired ? 'Mã đã hết hạn' : `Còn lại: ${formatCountdown(issued.expiresAt, now)}`}
          </div>
        </Card>
      )}
    </div>
  );
}

