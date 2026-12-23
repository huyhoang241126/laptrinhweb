import { useRef, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Banknote, CheckCircle2, Plus, Printer, Receipt, Search, Split, Trash2, Truck, XCircle } from 'lucide-react';
import { toast } from 'sonner';
import { catalogApi, orderApi, paymentApi, staffApi } from '@/api/endpoints';
import { errMsg, isApiError } from '@/api/errors';
import { usePerm } from '@/auth/guards';
import { createIdempotencyStore } from '@/lib/idempotency';
import { formatDateTime, formatVND, parseVND } from '@/lib/format';
import { CHANNEL_LABEL, PREP_LABEL } from '@/lib/labels';
import type { Order, OrderChannel, OrderStatus, PaymentStatus } from '@/types/api';
import { Badge, Button, Card, Empty, Field, Input, Modal, Select, Tabs } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { OrderStatusBadge, PaymentBadge } from '@/components/ui/StatusBadge';
import { QrCode } from '@/components/ui/QrCanvas';
import { InvoiceView } from '@/components/ui/Invoice';
import { CupLabelsModal } from '@/components/ui/CupLabelsModal';
import { ApprovalCodeModal } from '@/components/ui/ApprovalCodeModal';
import { SplitBillModal } from '@/components/ui/SplitBillModal';
import { ProductPickerModal } from '@/features/menu/ProductPickerModal';

export function StaffOrdersPage() {
  const [status, setStatus] = useState<OrderStatus | ''>('');
  const [channel, setChannel] = useState<OrderChannel | ''>('');
  const [paymentStatus, setPaymentStatus] = useState<PaymentStatus | ''>('');
  const [qText, setQText] = useState('');
  const [page, setPage] = useState(0);

  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [labelOrderId, setLabelOrderId] = useState<number | null>(null);

  const q = useQuery({
    queryKey: ['staff-orders', { status, channel, paymentStatus, q: qText, page }],
    queryFn: () =>
      staffApi.orders({
        status: status || undefined,
        channel: channel || undefined,
        paymentStatus: paymentStatus || undefined,
        q: qText.trim() || undefined,
        page,
        size: 20,
      }),
  });

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-heading font-bold">Quản lý đơn hàng</h1>
        <Button variant="secondary" size="sm" onClick={() => q.refetch()}>Làm mới</Button>
      </div>

      {/* Filters */}
      <Card className="p-3 grid sm:grid-cols-4 gap-2.5">
        <div className="relative">
          <Search className="w-4 h-4 text-roast/60 absolute left-3 top-1/2 -translate-y-1/2" />
          <Input
            value={qText}
            onChange={(e) => { setQText(e.target.value); setPage(0); }}
            placeholder="Mã đơn, tên khách…"
            className="pl-9"
          />
        </div>
        <Select value={status} onChange={(e) => { setStatus(e.target.value as OrderStatus | ''); setPage(0); }}>
          <option value="">Tất cả trạng thái</option>
          <option value="PENDING">Chờ xác nhận</option>
          <option value="CONFIRMED">Đã xác nhận</option>
          <option value="PREPARING">Đang pha chế</option>
          <option value="READY">Sẵn sàng</option>
          <option value="DELIVERING">Đang giao</option>
          <option value="COMPLETED">Hoàn tất</option>
          <option value="CANCELLED">Đã huỷ</option>
          <option value="REJECTED">Bị từ chối</option>
        </Select>
        <Select value={channel} onChange={(e) => { setChannel(e.target.value as OrderChannel | ''); setPage(0); }}>
          <option value="">Tất cả kênh</option>
          <option value="QR_TABLE">QR tại bàn</option>
          <option value="PICKUP">Mang đi (hẹn giờ)</option>
          <option value="POS">Tại quầy (POS)</option>
          <option value="DELIVERY">Giao hàng</option>
        </Select>
        <Select value={paymentStatus} onChange={(e) => { setPaymentStatus(e.target.value as PaymentStatus | ''); setPage(0); }}>
          <option value="">Tất cả thanh toán</option>
          <option value="UNPAID">Chưa thanh toán</option>
          <option value="PAID">Đã thanh toán</option>
          <option value="REFUNDED">Đã hoàn tiền</option>
        </Select>
      </Card>

      <QueryBoundary q={q}>
        {(data) =>
          data.content.length === 0 ? (
            <Empty title="Không có đơn hàng nào khớp bộ lọc" />
          ) : (
            <>
              <Card className="overflow-x-auto">
                <table className="w-full text-sm text-left">
                  <thead className="bg-roast/5 text-roast text-xs uppercase">
                    <tr>
                      <th className="p-3">Mã đơn</th>
                      <th className="p-3">Kênh / Bàn</th>
                      <th className="p-3">Khách / Món</th>
                      <th className="p-3">Trạng thái</th>
                      <th className="p-3">Thanh toán</th>
                      <th className="p-3 text-right">Tổng tiền</th>
                      <th className="p-3">Thời gian</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-roast/10">
                    {data.content.map((o) => (
                      <tr
                        key={o.id}
                        onClick={() => setSelectedId(o.id)}
                        className="hover:bg-caramel/5 cursor-pointer"
                      >
                        <td className="p-3 font-mono font-bold">{o.code}</td>
                        <td className="p-3">
                          <div>{CHANNEL_LABEL[o.channel]}</div>
                          {o.tableName && <div className="text-xs text-caramel font-semibold">{o.tableName}</div>}
                        </td>
                        <td className="p-3">
                          <div className="font-medium">{o.customerName}</div>
                          <div className="text-xs text-roast">{o.firstItemName}{o.itemCount > 1 ? ` +${o.itemCount - 1}` : ''}</div>
                        </td>
                        <td className="p-3"><OrderStatusBadge s={o.status} /></td>
                        <td className="p-3"><PaymentBadge s={o.paymentStatus} /></td>
                        <td className="p-3 text-right font-semibold tabular-nums">{formatVND(o.total)}</td>
                        <td className="p-3 text-xs text-roast">{formatDateTime(o.createdAt)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </Card>

              {data.totalPages > 1 && (
                <div className="flex items-center justify-center gap-3">
                  <Button variant="secondary" size="sm" disabled={page <= 0} onClick={() => setPage((p) => p - 1)}>Trước</Button>
                  <span className="text-sm text-roast">Trang {data.page + 1}/{data.totalPages}</span>
                  <Button variant="secondary" size="sm" disabled={page + 1 >= data.totalPages} onClick={() => setPage((p) => p + 1)}>Sau</Button>
                </div>
              )}
            </>
          )
        }
      </QueryBoundary>

      <OrderDetailModal
        orderId={selectedId}
        onClose={() => setSelectedId(null)}
        onOpenLabels={(id) => setLabelOrderId(id)}
      />

      <CupLabelsModal orderId={labelOrderId} onClose={() => setLabelOrderId(null)} />
    </div>
  );
}

function OrderDetailModal({
  orderId,
  onClose,
  onOpenLabels,
}: {
  orderId: number | null;
  onClose: () => void;
  onOpenLabels: (id: number) => void;
}) {
  const qc = useQueryClient();
  const canPos = usePerm('ORDER_POS_CREATE');
  const canConfirm = usePerm('ORDER_CONFIRM');
  const canHandover = usePerm('ORDER_HANDOVER');
  const canPay = usePerm('PAYMENT_TAKE');
  const canRefund = usePerm('REFUND_EXECUTE');

  const [addingProduct, setAddingProduct] = useState(false);
  const [pickedProductId, setPickedProductId] = useState<number | null>(null);
  const [voidItemId, setVoidItemId] = useState<number | null>(null);
  const [voidReason, setVoidReason] = useState('');
  const [cancelOpen, setCancelOpen] = useState(false);
  const [cancelReason, setCancelReason] = useState('');
  const [approvalOpen, setApprovalOpen] = useState(false);
  const [approvalError, setApprovalError] = useState<string | null>(null);
  const [payOpen, setPayOpen] = useState(false);
  const [splitOpen, setSplitOpen] = useState(false);
  const [invOpen, setInvOpen] = useState(false);

  const q = useQuery({
    queryKey: ['order', String(orderId)],
    queryFn: () => orderApi.get(orderId!),
    enabled: orderId !== null,
  });

  const prodsQ = useQuery({
    queryKey: ['quick-add-products'],
    queryFn: () => catalogApi.products({ availableOnly: true, size: 50 }),
    enabled: addingProduct,
  });

  const invQ = useQuery({
    queryKey: ['invoice', orderId],
    queryFn: () => paymentApi.invoice(orderId!),
    enabled: invOpen && orderId !== null,
  });

  const invalidate = () => {
    qc.invalidateQueries({ queryKey: ['order', String(orderId)] });
    qc.invalidateQueries({ queryKey: ['staff-orders'] });
    qc.invalidateQueries({ queryKey: ['kds'] });
    qc.invalidateQueries({ queryKey: ['tables'] });
  };

  const addItemsMut = useMutation({
    mutationFn: (line: Parameters<typeof staffApi.addItems>[1][number]) => staffApi.addItems(orderId!, [line]),
    onSuccess: () => {
      invalidate();
      setPickedProductId(null);
      setAddingProduct(false);
      toast.success('Đã thêm món vào đơn');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const voidMut = useMutation({
    mutationFn: () => staffApi.voidItem(orderId!, voidItemId!, voidReason.trim()),
    onSuccess: () => {
      invalidate();
      setVoidItemId(null);
      setVoidReason('');
      toast.success('Đã bỏ món');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const cancelMut = useMutation({
    mutationFn: (code?: string | null) => staffApi.cancel(orderId!, cancelReason.trim(), code ?? null),
    onSuccess: () => {
      invalidate();
      setCancelOpen(false);
      setApprovalOpen(false);
      setApprovalError(null);
      setCancelReason('');
      toast.success('Đã huỷ đơn hàng');
    },
    onError: (e) => {
      if (isApiError(e) && e.code === 'APPROVAL_REQUIRED') {
        setCancelOpen(false);
        setApprovalError(null);
        setApprovalOpen(true);
        return;
      }
      if (isApiError(e) && e.code === 'APPROVAL_INVALID') {
        setApprovalError(errMsg(e));
        setApprovalOpen(true);
        return;
      }
      toast.error(errMsg(e));
    },
  });

  const statusMut = useMutation({
    mutationFn: (to: 'DELIVERING' | 'COMPLETED') => staffApi.setStatus(orderId!, to),
    onSuccess: () => {
      invalidate();
      toast.success('Đã cập nhật trạng thái đơn');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <>
      <Modal open={orderId !== null} onClose={onClose} title={q.data ? `Đơn ${q.data.code}` : 'Chi tiết đơn'} wide>
        <QueryBoundary q={q}>
          {(o) => {
            const isTerminal = ['COMPLETED', 'CANCELLED', 'REJECTED'].includes(o.status);

            return (
              <div className="space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2 flex-wrap">
                    <OrderStatusBadge s={o.status} />
                    <PaymentBadge s={o.paymentStatus} />
                    <Badge>{CHANNEL_LABEL[o.channel]}</Badge>
                    {o.tableName && <Badge className="bg-caramel/15 text-roast">{o.tableName}</Badge>}
                  </div>
                  <span className="font-heading font-bold text-lg text-caramel tabular-nums">{formatVND(o.total)}</span>
                </div>

                <div className="text-xs text-roast space-y-0.5">
                  <div>Khách: <b>{o.customerName}</b> {o.customerPhone ? `· ${o.customerPhone}` : ''}</div>
                  <div>Tạo lúc: {formatDateTime(o.createdAt)}</div>
                  {o.note && <div className="text-amber-900 bg-amber-50 px-2 py-1 rounded mt-1">Ghi chú: {o.note}</div>}
                </div>

                {/* Items */}
                <div className="border-t border-b border-roast/10 divide-y divide-roast/10">
                  {o.items.map((it) => (
                    <div key={it.id} className="py-2.5 flex items-start justify-between gap-2 text-sm">
                      <div>
                        <div className="flex items-center gap-2">
                          <span className="font-medium">{it.quantity}× {it.productName}</span>
                          <Badge className="text-[11px]">{PREP_LABEL[it.prepStatus]}</Badge>
                        </div>
                        {it.chosen.length > 0 && (
                          <div className="text-xs text-roast">{it.chosen.map((c) => c.optionName).join(', ')}</div>
                        )}
                        {it.note && <div className="text-xs italic text-caramel">Ghi chú: {it.note}</div>}
                      </div>
                      <div className="flex items-center gap-2 shrink-0">
                        <span className="tabular-nums font-medium">{formatVND(it.lineTotal)}</span>
                        {canPos && !isTerminal && o.paymentStatus === 'UNPAID' && it.prepStatus === 'QUEUED' && (
                          <button
                            type="button"
                            title="Bỏ món (chỉ khi đang QUEUED)"
                            onClick={() => { setVoidItemId(it.id); setVoidReason(''); }}
                            className="p-1 text-brick hover:bg-brick/10 rounded"
                          >
                            <Trash2 className="w-4 h-4" />
                          </button>
                        )}
                      </div>
                    </div>
                  ))}
                </div>

                {/* Action buttons */}
                <div className="flex flex-wrap gap-2">
                  {canPos && !isTerminal && o.paymentStatus === 'UNPAID' && (
                    <Button variant="secondary" size="sm" onClick={() => setAddingProduct(true)}>
                      <Plus className="w-4 h-4" />Thêm món
                    </Button>
                  )}
                  {canPay && o.paymentStatus === 'UNPAID' && !['CANCELLED', 'REJECTED'].includes(o.status) && (
                    <>
                      <Button size="sm" onClick={() => setPayOpen(true)}>
                        <Banknote className="w-4 h-4" />Thu tiền
                      </Button>
                      <Button variant="secondary" size="sm" onClick={() => setSplitOpen(true)}>
                        <Split className="w-4 h-4" />Tách bill
                      </Button>
                    </>
                  )}
                  {canHandover && o.status === 'READY' && o.channel === 'DELIVERY' && (
                    <Button size="sm" loading={statusMut.isPending} onClick={() => statusMut.mutate('DELIVERING')}>
                      <Truck className="w-4 h-4" />Bắt đầu giao
                    </Button>
                  )}
                  {canHandover && (o.status === 'READY' || o.status === 'DELIVERING') && (
                    <Button size="sm" className="bg-sage hover:bg-sage/90 text-white" loading={statusMut.isPending} onClick={() => statusMut.mutate('COMPLETED')}>
                      <CheckCircle2 className="w-4 h-4" />Hoàn tất đơn
                    </Button>
                  )}
                  {o.paymentStatus === 'PAID' && (
                    <Button variant="secondary" size="sm" onClick={() => setInvOpen(true)}>
                      <Receipt className="w-4 h-4" />In hoá đơn
                    </Button>
                  )}
                  <Button variant="secondary" size="sm" onClick={() => onOpenLabels(o.id)}>
                    <Printer className="w-4 h-4" />In tem ly
                  </Button>
                  {canConfirm && !isTerminal && o.status !== 'PENDING' && (
                    <Button variant="danger" size="sm" onClick={() => { setCancelOpen(true); setCancelReason(''); setApprovalError(null); }}>
                      <XCircle className="w-4 h-4" />Huỷ đơn
                    </Button>
                  )}
                </div>

                {/* Void item inline modal */}
                <Modal open={voidItemId !== null} onClose={() => setVoidItemId(null)} title="Bỏ món khỏi đơn">
                  <form onSubmit={(e) => { e.preventDefault(); voidMut.mutate(); }} className="space-y-4">
                    <Field label="Lý do bỏ món">
                      <Input value={voidReason} onChange={(e) => setVoidReason(e.target.value)} required minLength={2} />
                    </Field>
                    <div className="flex justify-end gap-2">
                      <Button type="button" variant="secondary" onClick={() => setVoidItemId(null)}>Huỷ</Button>
                      <Button type="submit" variant="danger" loading={voidMut.isPending}>Xác nhận bỏ món</Button>
                    </div>
                  </form>
                </Modal>

                {/* Cancel order modal */}
                <Modal open={cancelOpen} onClose={() => setCancelOpen(false)} title={`Huỷ đơn ${o.code}`}>
                  <form onSubmit={(e) => { e.preventDefault(); cancelMut.mutate(null); }} className="space-y-4">
                    <Field label="Lý do huỷ">
                      <Input value={cancelReason} onChange={(e) => setCancelReason(e.target.value)} required minLength={3} />
                    </Field>
                    {o.paymentStatus === 'PAID' && !canRefund && (
                      <p className="text-xs text-roast bg-caramel/10 px-3 py-2 rounded-xl">
                        Đơn đã thanh toán có thể yêu cầu mã xác nhận 6 số từ quản lý sau khi tiếp tục.
                      </p>
                    )}
                    <div className="flex justify-end gap-2">
                      <Button type="button" variant="secondary" onClick={() => setCancelOpen(false)}>Đóng</Button>
                      <Button type="submit" variant="danger" loading={cancelMut.isPending}>Xác nhận huỷ</Button>
                    </div>
                  </form>
                </Modal>

                <ApprovalCodeModal
                  open={approvalOpen}
                  onClose={() => {
                    setApprovalOpen(false);
                    setApprovalError(null);
                  }}
                  onSubmit={(code) => cancelMut.mutate(code)}
                  title={`Mã xác nhận huỷ đơn ${o.code}`}
                  description="Đơn hàng đã thanh toán. Nhập mã xác nhận 6 số do quản lý cấp để hoàn tất huỷ đơn."
                  error={approvalError}
                  loading={cancelMut.isPending}
                />

                <SplitBillModal
                  order={o}
                  open={splitOpen}
                  onClose={() => setSplitOpen(false)}
                  onUpdated={invalidate}
                />

                {/* Payment modal */}
                {payOpen && (
                  <PaymentModal
                    order={o}
                    onClose={() => setPayOpen(false)}
                    onPaid={() => {
                      invalidate();
                      setPayOpen(false);
                    }}
                  />
                )}
              </div>
            );
          }}
        </QueryBoundary>
      </Modal>

      {/* Choose product to add */}
      <Modal open={addingProduct} onClose={() => setAddingProduct(false)} title="Chọn món thêm vào đơn" wide>
        <QueryBoundary q={prodsQ}>
          {(page) => (
            <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
              {page.content.map((p) => (
                <button
                  key={p.id}
                  type="button"
                  onClick={() => setPickedProductId(p.id)}
                  className="text-left p-3 rounded-xl border border-roast/15 bg-white hover:border-caramel"
                >
                  <div className="font-medium text-sm line-clamp-1">{p.name}</div>
                  <div className="text-xs text-caramel font-semibold tabular-nums mt-1">{formatVND(p.basePrice)}</div>
                </button>
              ))}
            </div>
          )}
        </QueryBoundary>
      </Modal>

      <ProductPickerModal
        productId={pickedProductId}
        onClose={() => setPickedProductId(null)}
        submitLabel="Thêm vào đơn"
        submitting={addItemsMut.isPending}
        onSubmit={(line) => addItemsMut.mutate(line)}
      />

      <Modal open={invOpen} onClose={() => setInvOpen(false)} title="Hoá đơn">
        <QueryBoundary q={invQ}>
          {(inv) => <InvoiceView inv={inv} />}
        </QueryBoundary>
      </Modal>
    </>
  );
}

function PaymentModal({ order, onClose, onPaid }: { order: Order; onClose: () => void; onPaid: () => void }) {
  const [tab, setTab] = useState<'CASH' | 'VIETQR'>('CASH');
  const [tenderedStr, setTenderedStr] = useState(String(order.total));
  const [refCode, setRefCode] = useState('');
  const idem = useRef(createIdempotencyStore());

  const qrQ = useQuery({
    queryKey: ['vietqr', order.id],
    queryFn: () => paymentApi.vietqr(order.id),
    enabled: tab === 'VIETQR',
  });

  const cashMut = useMutation({
    mutationFn: () => {
      const tendered = parseVND(tenderedStr);
      const body = { method: 'CASH' as const, billId: null, tendered, reference: null };
      return paymentApi.pay(order.id, body, idem.current.keyFor(body));
    },
    onSuccess: () => {
      idem.current.reset();
      toast.success('Đã thu tiền mặt thành công!');
      onPaid();
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const qrConfirmMut = useMutation({
    mutationFn: () => {
      const ref = refCode.trim() || `VQR-${order.code}`;
      return paymentApi.confirmVietqr(order.id, ref, idem.current.keyFor({ orderId: order.id, ref }));
    },
    onSuccess: () => {
      idem.current.reset();
      toast.success('Đã xác nhận chuyển khoản VietQR!');
      onPaid();
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const tendered = parseVND(tenderedStr);
  const change = tendered - order.total;

  return (
    <Modal open onClose={onClose} title={`Thu tiền đơn ${order.code}`}>
      <div className="mb-3 flex items-center justify-between bg-caramel/10 rounded-xl p-3">
        <span className="text-sm text-roast">Số tiền cần thu</span>
        <span className="font-heading font-bold text-xl text-caramel tabular-nums">{formatVND(order.total)}</span>
      </div>

      <Tabs
        value={tab}
        onChange={setTab}
        tabs={[
          { id: 'CASH', label: 'Tiền mặt' },
          { id: 'VIETQR', label: 'Chuyển khoản VietQR' },
        ]}
      />

      {tab === 'CASH' ? (
        <form onSubmit={(e) => { e.preventDefault(); cashMut.mutate(); }} className="space-y-4">
          <Field label="Tiền khách đưa (VND)">
            <Input
              value={tenderedStr}
              onChange={(e) => setTenderedStr(e.target.value.replace(/[^\d]/g, ''))}
              inputMode="numeric"
              required
            />
          </Field>
          <div className="flex flex-wrap gap-1.5">
            {[order.total, 50000, 100000, 200000, 500000].map((v) => (
              <button
                key={v}
                type="button"
                onClick={() => setTenderedStr(String(v))}
                className="text-xs px-2.5 py-1 rounded-lg bg-roast/10 hover:bg-roast/20 tabular-nums"
              >
                {formatVND(v)}
              </button>
            ))}
          </div>
          <div className="flex justify-between text-sm pt-2 border-t border-roast/10">
            <span>Tiền thối lại</span>
            <span className={`font-bold tabular-nums ${change < 0 ? 'text-brick' : 'text-sage'}`}>
              {change < 0 ? `Thiếu ${formatVND(-change)}` : formatVND(change)}
            </span>
          </div>
          <Button type="submit" className="w-full" disabled={change < 0} loading={cashMut.isPending}>
            Xác nhận thu tiền mặt
          </Button>
        </form>
      ) : (
        <QueryBoundary q={qrQ}>
          {(qr) => (
            <div className="space-y-3 text-center">
              <div className="inline-block bg-white p-3 rounded-2xl border border-roast/10">
                <QrCode value={qr.qrString} size={200} />
              </div>
              <div className="text-xs text-roast">
                {qr.bank.bankName} · {qr.bank.accountNo} · {qr.bank.accountName}
                <div className="font-mono mt-1">Nội dung: <b>{qr.transferContent}</b></div>
              </div>
              <Field label="Mã tham chiếu giao dịch (tuỳ chọn)">
                <Input value={refCode} onChange={(e) => setRefCode(e.target.value)} placeholder="vd: FT261218..." />
              </Field>
              <Button className="w-full" loading={qrConfirmMut.isPending} onClick={() => qrConfirmMut.mutate()}>
                Xác nhận đã nhận chuyển khoản
              </Button>
            </div>
          )}
        </QueryBoundary>
      )}
    </Modal>
  );
}

