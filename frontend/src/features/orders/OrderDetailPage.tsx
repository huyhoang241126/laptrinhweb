import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, CheckCircle2, QrCode as QrIcon, Receipt, RefreshCw, XCircle, BellRing } from 'lucide-react';
import { toast } from 'sonner';
import { orderApi, paymentApi, storeApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { useAuthStore, isGuest } from '@/store/authStore';
import { formatDateTime, formatVND } from '@/lib/format';
import { CHANNEL_LABEL, ORDER_STATUS_LABEL, PREP_LABEL } from '@/lib/labels';
import type { OrderStatus } from '@/types/api';
import { Badge, Button, Card, Field, Input, Modal } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { OrderStatusBadge, PaymentBadge } from '@/components/ui/StatusBadge';
import { QrCode } from '@/components/ui/QrCanvas';
import { InvoiceView } from '@/components/ui/Invoice';

const STEPS: OrderStatus[] = ['PENDING', 'CONFIRMED', 'PREPARING', 'READY', 'COMPLETED'];

export function OrderDetailPage() {
  const { id } = useParams();
  const orderId = Number(id);
  const user = useAuthStore((s) => s.user);
  const guest = isGuest(user);
  const nav = useNavigate();
  const qc = useQueryClient();

  const [cancelOpen, setCancelOpen] = useState<'cancel' | 'request' | null>(null);
  const [reason, setReason] = useState('');
  const [qrOpen, setQrOpen] = useState(false);
  const [invOpen, setInvOpen] = useState(false);

  const q = useQuery({
    queryKey: ['order', String(orderId)],
    queryFn: () => orderApi.get(orderId),
    enabled: Number.isFinite(orderId),
  });

  const qrQ = useQuery({
    queryKey: ['vietqr', orderId],
    queryFn: () => paymentApi.vietqr(orderId),
    enabled: qrOpen,
  });

  const invQ = useQuery({
    queryKey: ['invoice', orderId],
    queryFn: () => paymentApi.invoice(orderId),
    enabled: invOpen,
  });

  const cancelMut = useMutation({
    mutationFn: async () => {
      if (cancelOpen === 'cancel') await orderApi.cancel(orderId, reason.trim());
      else await orderApi.cancelRequest(orderId, reason.trim());
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['order', String(orderId)] });
      qc.invalidateQueries({ queryKey: ['my-orders'] });
      toast.success(cancelOpen === 'cancel' ? 'Đã huỷ đơn hàng' : 'Đã gửi yêu cầu huỷ tới nhân viên');
      setCancelOpen(null);
      setReason('');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const reorderMut = useMutation({
    mutationFn: () => orderApi.reorder(orderId),
    onSuccess: (res) => {
      qc.setQueryData(['cart'], res.cart);
      if (res.skipped.length > 0) {
        toast.warning(`Đã thêm vào giỏ (bỏ qua ${res.skipped.length} món đã hết)`);
      } else {
        toast.success('Đã thêm lại toàn bộ món vào giỏ');
      }
      nav('/cart');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const reqBillMut = useMutation({
    mutationFn: (tableId: number) => storeApi.requestBill(tableId),
    onSuccess: () => toast.success('Đã gửi yêu cầu tính tiền tới nhân viên!'),
    onError: (e) => toast.error(errMsg(e)),
  });

  const simQrMut = useMutation({
    mutationFn: () => paymentApi.simulateVietqr(orderId),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['order', String(orderId)] });
      qc.invalidateQueries({ queryKey: ['my-orders'] });
      setQrOpen(false);
      toast.success('Thanh toán VietQR thành công!');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="max-w-3xl mx-auto space-y-4">
      <Link to="/orders" className="inline-flex items-center gap-1.5 text-sm text-roast hover:text-espresso">
        <ArrowLeft className="w-4 h-4" />Quay lại danh sách đơn
      </Link>

      <QueryBoundary q={q}>
        {(o) => {
          const isTerminal = o.status === 'COMPLETED' || o.status === 'CANCELLED' || o.status === 'REJECTED';
          const stepIdx = STEPS.indexOf(o.status === 'DELIVERING' ? 'READY' : o.status);

          return (
            <div className="space-y-4">
              <Card className="p-5 space-y-4">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <div className="flex items-center gap-2 flex-wrap">
                      <h1 className="text-xl font-heading font-bold font-mono">{o.code}</h1>
                      <OrderStatusBadge s={o.status} />
                      <PaymentBadge s={o.paymentStatus} />
                    </div>
                    <p className="text-xs text-roast mt-1">
                      {CHANNEL_LABEL[o.channel]}{o.tableName ? ` · ${o.tableName}` : ''} · Tạo lúc {formatDateTime(o.createdAt)}
                      {o.etaMinutes ? ` · Dự kiến ${o.etaMinutes} phút` : ''}
                    </p>
                  </div>
                  <div className="text-right">
                    <div className="text-xs text-roast">Tổng tiền</div>
                    <div className="text-xl font-heading font-bold text-caramel tabular-nums">{formatVND(o.total)}</div>
                  </div>
                </div>

                {/* Timeline */}
                {o.status === 'CANCELLED' || o.status === 'REJECTED' ? (
                  <div className="rounded-xl bg-brick/10 border border-brick/20 p-3 text-sm text-brick">
                    <b>{ORDER_STATUS_LABEL[o.status]}</b>
                    {o.reason && <span> · Lý do: {o.reason}</span>}
                  </div>
                ) : (
                  <div className="grid grid-cols-5 gap-1 pt-2">
                    {STEPS.map((st, idx) => {
                      const done = idx <= stepIdx;
                      return (
                        <div key={st} className="text-center space-y-1">
                          <div className={`h-1.5 rounded-full ${done ? 'bg-caramel' : 'bg-roast/15'}`} />
                          <div className={`text-[11px] ${done ? 'text-espresso font-semibold' : 'text-roast/50'}`}>
                            {ORDER_STATUS_LABEL[st]}
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )}

                {/* Actions */}
                <div className="flex flex-wrap gap-2 pt-2 border-t border-roast/10">
                  {o.status === 'PENDING' && (
                    <Button variant="danger" size="sm" onClick={() => setCancelOpen('cancel')}>
                      <XCircle className="w-4 h-4" />Huỷ đơn
                    </Button>
                  )}
                  {!isTerminal && o.status !== 'PENDING' && (
                    <Button variant="secondary" size="sm" onClick={() => setCancelOpen('request')}>
                      <XCircle className="w-4 h-4" />Yêu cầu huỷ
                    </Button>
                  )}
                  {o.paymentStatus === 'UNPAID' && !['CANCELLED', 'REJECTED'].includes(o.status) && (
                    <Button size="sm" onClick={() => setQrOpen(true)}>
                      <QrIcon className="w-4 h-4" />Thanh toán VietQR
                    </Button>
                  )}
                  {guest && o.tableId && o.paymentStatus === 'UNPAID' && !['CANCELLED', 'REJECTED'].includes(o.status) && (
                    <Button variant="secondary" size="sm" loading={reqBillMut.isPending} onClick={() => reqBillMut.mutate(o.tableId!)}>
                      <BellRing className="w-4 h-4" />Yêu cầu tính tiền
                    </Button>
                  )}
                  {o.paymentStatus === 'PAID' && (
                    <Button variant="secondary" size="sm" onClick={() => setInvOpen(true)}>
                      <Receipt className="w-4 h-4" />Xem / In hoá đơn
                    </Button>
                  )}
                  {!guest && user?.role === 'CUSTOMER' && (
                    <Button variant="secondary" size="sm" loading={reorderMut.isPending} onClick={() => reorderMut.mutate()}>
                      <RefreshCw className="w-4 h-4" />Đặt lại
                    </Button>
                  )}
                </div>
              </Card>

              {/* Items */}
              <Card className="p-5 space-y-3">
                <h2 className="font-heading font-semibold text-lg">Chi tiết món</h2>
                <div className="divide-y divide-roast/10">
                  {o.items.map((it) => (
                    <div key={it.id} className="py-3 flex items-start justify-between gap-3">
                      <div className="space-y-0.5">
                        <div className="flex items-center gap-2">
                          <span className="font-medium">{it.quantity}× {it.productName}</span>
                          <Badge className={it.prepStatus === 'DONE' ? 'bg-sage/20 text-sage' : it.prepStatus === 'MAKING' ? 'bg-orange-100 text-orange-800' : 'bg-roast/10 text-roast'}>
                            {PREP_LABEL[it.prepStatus]}
                          </Badge>
                        </div>
                        {it.chosen.length > 0 && (
                          <p className="text-xs text-roast">{it.chosen.map((c) => c.optionName).join(' · ')}</p>
                        )}
                        {it.note && <p className="text-xs italic text-caramel">Ghi chú: {it.note}</p>}
                      </div>
                      <span className="tabular-nums font-medium text-sm">{formatVND(it.lineTotal)}</span>
                    </div>
                  ))}
                </div>
                {o.note && (
                  <div className="rounded-xl bg-amber-50 p-3 text-xs text-amber-900">
                    <b>Ghi chú đơn:</b> {o.note}
                  </div>
                )}
              </Card>
            </div>
          );
        }}
      </QueryBoundary>

      {/* Cancel / Cancel Request Modal */}
      <Modal
        open={cancelOpen !== null}
        onClose={() => setCancelOpen(null)}
        title={cancelOpen === 'cancel' ? 'Huỷ đơn hàng' : 'Gửi yêu cầu huỷ đơn'}
      >
        <form
          onSubmit={(e) => {
            e.preventDefault();
            cancelMut.mutate();
          }}
          className="space-y-4"
        >
          <Field label="Lý do huỷ">
            <Input
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="vd: Đổi ý, đặt nhầm món…"
              required
              minLength={3}
            />
          </Field>
          <div className="flex justify-end gap-2">
            <Button type="button" variant="secondary" onClick={() => setCancelOpen(null)}>Đóng</Button>
            <Button type="submit" variant="danger" loading={cancelMut.isPending}>Xác nhận</Button>
          </div>
        </form>
      </Modal>

      {/* VietQR Modal */}
      <Modal open={qrOpen} onClose={() => setQrOpen(false)} title="Thanh toán VietQR">
        <QueryBoundary q={qrQ}>
          {(qr) => (
            <div className="text-center space-y-3">
              <div className="inline-block bg-white p-3 rounded-2xl border border-roast/10">
                <QrCode value={qr.qrString} size={220} />
              </div>
              <div className="text-sm space-y-1">
                <p className="font-bold text-lg text-caramel tabular-nums">{formatVND(qr.amount)}</p>
                <p className="text-roast">{qr.bank.bankName} · {qr.bank.accountNo}</p>
                <p className="text-roast">{qr.bank.accountName}</p>
                <p className="text-xs font-mono bg-roast/5 inline-block px-2 py-1 rounded">
                  Nội dung: {qr.transferContent}
                </p>
              </div>
              <div className="pt-2 border-t border-roast/10 flex flex-col gap-2">
                <Button variant="secondary" size="sm" loading={simQrMut.isPending} onClick={() => simQrMut.mutate()}>
                  <CheckCircle2 className="w-4 h-4" />Mô phỏng đã chuyển khoản (Dev)
                </Button>
              </div>
            </div>
          )}
        </QueryBoundary>
      </Modal>

      {/* Invoice Modal */}
      <Modal open={invOpen} onClose={() => setInvOpen(false)} title="Hoá đơn">
        <QueryBoundary q={invQ}>
          {(inv) => <InvoiceView inv={inv} />}
        </QueryBoundary>
      </Modal>
    </div>
  );
}

