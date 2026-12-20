import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Check, Clock, X } from 'lucide-react';
import { toast } from 'sonner';
import { staffApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { formatTime, formatVND } from '@/lib/format';
import { CHANNEL_LABEL } from '@/lib/labels';
import type { Order } from '@/types/api';
import { Badge, Button, Card, Empty, Field, Input, Modal } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';

export function InboxPage() {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['inbox'], queryFn: staffApi.inbox });
  const [confirming, setConfirming] = useState<Order | null>(null);
  const [eta, setEta] = useState('10');
  const [rejecting, setRejecting] = useState<Order | null>(null);
  const [reason, setReason] = useState('');

  const confirmMut = useMutation({
    mutationFn: ({ id, etaMinutes }: { id: number; etaMinutes: number | null }) =>
      staffApi.confirm(id, etaMinutes),
    onSuccess: (o) => {
      qc.invalidateQueries({ queryKey: ['inbox'] });
      qc.invalidateQueries({ queryKey: ['staff-orders'] });
      qc.invalidateQueries({ queryKey: ['kds'] });
      toast.success(`Đã xác nhận đơn ${o.code}`);
      setConfirming(null);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const rejectMut = useMutation({
    mutationFn: ({ id, reason: r }: { id: number; reason: string }) => staffApi.reject(id, r),
    onSuccess: (o) => {
      qc.invalidateQueries({ queryKey: ['inbox'] });
      qc.invalidateQueries({ queryKey: ['staff-orders'] });
      toast.success(`Đã từ chối đơn ${o.code}`);
      setRejecting(null);
      setReason('');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-heading font-bold">Đơn chờ duyệt</h1>
          <p className="text-sm text-roast">Hiển thị đơn PENDING cũ nhất trước để tránh quá hạn tự huỷ.</p>
        </div>
        <Button variant="secondary" size="sm" onClick={() => q.refetch()}>Làm mới</Button>
      </div>

      <QueryBoundary q={q}>
        {(orders) =>
          orders.length === 0 ? (
            <Empty title="Không có đơn chờ duyệt" hint="Đơn mới từ QR tại bàn hoặc Mang đi sẽ hiện ngay tại đây." />
          ) : (
            <div className="grid gap-4 md:grid-cols-2">
              {orders.map((o) => (
                <Card key={o.id} className="p-4 flex flex-col justify-between gap-3 border-amber-300/60">
                  <div className="space-y-2">
                    <div className="flex items-start justify-between gap-2">
                      <div>
                        <div className="flex items-center gap-2">
                          <span className="font-mono font-bold">{o.code}</span>
                          <Badge className="bg-amber-100 text-amber-800">{CHANNEL_LABEL[o.channel]}</Badge>
                          {o.tableName && <Badge className="bg-caramel/15 text-roast">{o.tableName}</Badge>}
                        </div>
                        <p className="text-xs text-roast mt-1 flex items-center gap-1">
                          <Clock className="w-3.5 h-3.5" />
                          {formatTime(o.createdAt)} · {o.customerName}
                          {o.pickupAt ? ` · Nhận lúc ${formatTime(o.pickupAt)}` : ''}
                        </p>
                      </div>
                      <span className="font-bold text-caramel tabular-nums">{formatVND(o.total)}</span>
                    </div>

                    <ul className="text-sm divide-y divide-roast/10 border-t border-b border-roast/10 py-1">
                      {o.items.map((it) => (
                        <li key={it.id} className="py-1.5">
                          <div className="font-medium">{it.quantity}× {it.productName}</div>
                          {it.chosen.length > 0 && (
                            <div className="text-xs text-roast">{it.chosen.map((c) => c.optionName).join(', ')}</div>
                          )}
                          {it.note && <div className="text-xs text-amber-800 font-medium">Ghi chú: {it.note}</div>}
                        </li>
                      ))}
                    </ul>

                    {o.note && (
                      <div className="text-xs bg-amber-50 text-amber-900 px-2.5 py-1.5 rounded-lg">
                        <b>Ghi chú đơn:</b> {o.note}
                      </div>
                    )}
                  </div>

                  <div className="flex gap-2">
                    <Button
                      variant="danger"
                      className="flex-1"
                      onClick={() => { setRejecting(o); setReason(''); }}
                    >
                      <X className="w-4 h-4" />Từ chối
                    </Button>
                    <Button
                      className="flex-1 bg-sage hover:bg-sage/90 text-white"
                      onClick={() => { setConfirming(o); setEta('10'); }}
                    >
                      <Check className="w-4 h-4" />Xác nhận
                    </Button>
                  </div>
                </Card>
              ))}
            </div>
          )
        }
      </QueryBoundary>

      <Modal open={!!confirming} onClose={() => setConfirming(null)} title={`Xác nhận đơn ${confirming?.code ?? ''}`}>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (!confirming) return;
            const mins = eta.trim() ? parseInt(eta, 10) : null;
            confirmMut.mutate({ id: confirming.id, etaMinutes: Number.isFinite(mins) ? mins : null });
          }}
          className="space-y-4"
        >
          <Field label="Thời gian dự kiến (phút, tuỳ chọn)">
            <Input type="number" min={1} max={120} value={eta} onChange={(e) => setEta(e.target.value)} />
          </Field>
          <div className="flex justify-end gap-2">
            <Button type="button" variant="secondary" onClick={() => setConfirming(null)}>Huỷ</Button>
            <Button type="submit" loading={confirmMut.isPending}>Xác nhận vào bếp</Button>
          </div>
        </form>
      </Modal>

      <Modal open={!!rejecting} onClose={() => setRejecting(null)} title={`Từ chối đơn ${rejecting?.code ?? ''}`}>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (!rejecting) return;
            rejectMut.mutate({ id: rejecting.id, reason: reason.trim() });
          }}
          className="space-y-4"
        >
          <Field label="Lý do từ chối (3–200 ký tự)">
            <Input
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="vd: Quán vừa hết nguyên liệu món này…"
              required
              minLength={3}
              maxLength={200}
            />
          </Field>
          <div className="flex justify-end gap-2">
            <Button type="button" variant="secondary" onClick={() => setRejecting(null)}>Huỷ</Button>
            <Button type="submit" variant="danger" loading={rejectMut.isPending}>Từ chối đơn</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}

