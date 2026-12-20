import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertTriangle, Clock, Edit3, ShoppingBag, Trash2 } from 'lucide-react';
import { toast } from 'sonner';
import { cartApi, orderApi, storeApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { useAuthStore, isGuest } from '@/store/authStore';
import { createIdempotencyStore } from '@/lib/idempotency';
import { formatTime, formatVND } from '@/lib/format';
import type { CartLine, CreateOrderRequest, OrderChannel, OptionSelection } from '@/types/api';
import { Badge, Button, Card, Empty, Field, Textarea } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { ProductImage } from '@/components/ui/ProductImage';
import { QtyStepper } from '@/components/ui/OptionPicker';
import { ProductPickerModal } from '@/features/menu/ProductPickerModal';

function todayISO(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function selectionsFromLine(line: CartLine): OptionSelection[] {
  const map = new Map<number, number[]>();
  for (const c of line.chosen) {
    const arr = map.get(c.groupId) ?? [];
    arr.push(c.optionId);
    map.set(c.groupId, arr);
  }
  return Array.from(map.entries()).map(([groupId, optionIds]) => ({ groupId, optionIds }));
}

export function CartPage() {
  const user = useAuthStore((s) => s.user);
  const tableToken = useAuthStore((s) => s.tableToken);
  const tableName = useAuthStore((s) => s.tableName);
  const guest = isGuest(user);
  const nav = useNavigate();
  const qc = useQueryClient();
  const idem = useRef(createIdempotencyStore());

  const [channel, setChannel] = useState<OrderChannel>(tableToken || guest ? 'QR_TABLE' : 'PICKUP');
  const [pickupSlotStart, setPickupSlotStart] = useState<string | null>(null);
  const [note, setNote] = useState('');
  const [editingLine, setEditingLine] = useState<CartLine | null>(null);

  const cartQ = useQuery({ queryKey: ['cart'], queryFn: cartApi.get });
  const slotsQ = useQuery({
    queryKey: ['pickup-slots', todayISO()],
    queryFn: () => storeApi.pickupSlots(todayISO()),
    enabled: channel === 'PICKUP',
  });

  useEffect(() => {
    if (channel === 'PICKUP' && !pickupSlotStart && slotsQ.data) {
      const first = slotsQ.data.find((s) => s.available);
      if (first) setPickupSlotStart(first.start);
    }
  }, [channel, pickupSlotStart, slotsQ.data]);

  const orderReq = useMemo<CreateOrderRequest>(() => ({
    channel,
    serviceType: channel === 'QR_TABLE' ? 'DINE_IN' : 'TAKE_AWAY',
    tableToken: channel === 'QR_TABLE' ? tableToken : null,
    tableId: null,
    pickupSlotStart: channel === 'PICKUP' ? pickupSlotStart : null,
    delivery: null,
    items: null,
    voucherCode: null,
    usePoints: 0,
    paymentMethod: null,
    customerPhone: null,
    customerName: null,
    note: note.trim() || null,
  }), [channel, tableToken, pickupSlotStart, note]);

  const hasItems = (cartQ.data?.items.length ?? 0) > 0;
  const quoteQ = useQuery({
    queryKey: ['order-quote', orderReq, cartQ.data?.subtotal, cartQ.data?.itemCount],
    queryFn: () => orderApi.quote(orderReq),
    enabled: hasItems && (channel === 'QR_TABLE' ? !!tableToken : !!pickupSlotStart),
  });

  const updateMut = useMutation({
    mutationFn: ({ key, quantity, selections, note: n }: { key: string; quantity: number; selections: OptionSelection[]; note: string | null }) =>
      cartApi.update(key, { quantity, selections, note: n }),
    onSuccess: (c) => {
      qc.setQueryData(['cart'], c);
      setEditingLine(null);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const removeMut = useMutation({
    mutationFn: cartApi.remove,
    onSuccess: (c) => qc.setQueryData(['cart'], c),
    onError: (e) => toast.error(errMsg(e)),
  });

  const clearMut = useMutation({
    mutationFn: cartApi.clear,
    onSuccess: (c) => qc.setQueryData(['cart'], c),
    onError: (e) => toast.error(errMsg(e)),
  });

  const createMut = useMutation({
    mutationFn: () => orderApi.create(orderReq, idem.current.keyFor(orderReq)),
    onSuccess: (order) => {
      idem.current.reset();
      qc.invalidateQueries({ queryKey: ['cart'] });
      qc.invalidateQueries({ queryKey: ['my-orders'] });
      toast.success(`Đã tạo đơn ${order.code}`);
      nav(`/orders/${order.id}`);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const hasUnavailable = cartQ.data?.items.some((i) => !i.available || i.issue) ?? false;
  const hasProblems = (quoteQ.data?.problems.length ?? 0) > 0;

  return (
    <div className="space-y-5 max-w-3xl mx-auto">
      <div className="flex items-center justify-between">
        <h1 className="text-2xl font-heading font-bold">Giỏ hàng</h1>
        {hasItems && (
          <Button variant="ghost" size="sm" onClick={() => clearMut.mutate()}>
            <Trash2 className="w-4 h-4" />Xoá tất cả
          </Button>
        )}
      </div>

      <QueryBoundary q={cartQ}>
        {(cart) =>
          cart.items.length === 0 ? (
            <Empty title="Giỏ hàng đang trống" hint="Hãy chọn vài món thơm ngon từ thực đơn Mộc Coffee.">
              <Link to="/menu" className="inline-block mt-4">
                <Button><ShoppingBag className="w-4 h-4" />Xem thực đơn</Button>
              </Link>
            </Empty>
          ) : (
            <div className="space-y-5">
              {/* Items */}
              <div className="space-y-3">
                {cart.items.map((line) => (
                  <Card key={line.itemKey} className={`p-4 flex gap-3 ${!line.available ? 'border-brick/40 bg-brick/5' : ''}`}>
                    <ProductImage imageUrl={line.imageUrl} alt={line.productName} className="w-20 h-20 rounded-xl shrink-0" />
                    <div className="flex-1 min-w-0 space-y-1">
                      <div className="flex items-start justify-between gap-2">
                        <h3 className="font-heading font-semibold text-base">{line.productName}</h3>
                        <span className="font-semibold tabular-nums text-sm">{formatVND(line.lineTotal)}</span>
                      </div>
                      {line.chosen.length > 0 && (
                        <p className="text-xs text-roast">{line.chosen.map((c) => c.optionName).join(' · ')}</p>
                      )}
                      {line.note && <p className="text-xs italic text-roast/80">Ghi chú: {line.note}</p>}
                      {(!line.available || line.issue) && (
                        <div className="inline-flex items-center gap-1 text-xs text-brick font-medium">
                          <AlertTriangle className="w-3.5 h-3.5" />
                          {line.issue === 'OPTION_UNAVAILABLE' ? 'Một số tuỳ chọn đã hết' : 'Món đã hết hàng'}
                        </div>
                      )}
                      <div className="flex items-center justify-between pt-2">
                        <QtyStepper
                          value={line.quantity}
                          min={1}
                          onChange={(qty) =>
                            updateMut.mutate({
                              key: line.itemKey,
                              quantity: qty,
                              selections: selectionsFromLine(line),
                              note: line.note,
                            })
                          }
                        />
                        <div className="flex gap-1">
                          <Button variant="ghost" size="sm" onClick={() => setEditingLine(line)}>
                            <Edit3 className="w-4 h-4" />Sửa
                          </Button>
                          <Button variant="ghost" size="sm" onClick={() => removeMut.mutate(line.itemKey)}>
                            <Trash2 className="w-4 h-4 text-brick" />
                          </Button>
                        </div>
                      </div>
                    </div>
                  </Card>
                ))}
              </div>

              {/* Channel & Pickup slot */}
              <Card className="p-5 space-y-4">
                <h2 className="font-heading font-semibold text-lg">Hình thức nhận món</h2>
                <div className="grid grid-cols-2 gap-3">
                  {tableToken && (
                    <button
                      type="button"
                      onClick={() => setChannel('QR_TABLE')}
                      className={`p-3 rounded-xl border text-left text-sm ${channel === 'QR_TABLE' ? 'border-caramel bg-caramel/10 font-semibold' : 'border-roast/15 bg-white'}`}
                    >
                      <div>Phục vụ tại bàn</div>
                      <div className="text-xs text-roast font-normal">{tableName ?? 'Bàn QR'}</div>
                    </button>
                  )}
                  {!guest && (
                    <button
                      type="button"
                      onClick={() => setChannel('PICKUP')}
                      className={`p-3 rounded-xl border text-left text-sm ${channel === 'PICKUP' ? 'border-caramel bg-caramel/10 font-semibold' : 'border-roast/15 bg-white'}`}
                    >
                      <div>Mang đi (hẹn giờ)</div>
                      <div className="text-xs text-roast font-normal">Nhận tại quầy Mộc Coffee</div>
                    </button>
                  )}
                </div>

                {channel === 'PICKUP' && (
                  <div className="space-y-2">
                    <span className="text-sm font-medium text-roast flex items-center gap-1.5">
                      <Clock className="w-4 h-4 text-caramel" />Chọn khung giờ nhận hôm nay
                    </span>
                    <QueryBoundary q={slotsQ}>
                      {(slots) =>
                        slots.length === 0 ? (
                          <p className="text-sm text-brick">Hôm nay không còn khung giờ nhận mang đi.</p>
                        ) : (
                          <div className="flex flex-wrap gap-2">
                            {slots.map((s) => (
                              <button
                                key={s.start}
                                type="button"
                                disabled={!s.available}
                                onClick={() => setPickupSlotStart(s.start)}
                                className={`px-3 py-2 rounded-xl text-xs border tabular-nums ${
                                  pickupSlotStart === s.start
                                    ? 'bg-espresso text-foam border-espresso'
                                    : s.available
                                    ? 'bg-white border-roast/20 text-espresso hover:border-caramel'
                                    : 'bg-roast/5 text-roast/40 border-roast/10 cursor-not-allowed'
                                }`}
                              >
                                {formatTime(s.start)} – {formatTime(s.end)}
                                {s.available ? ` (${s.remaining})` : ' (đầy)'}
                              </button>
                            ))}
                          </div>
                        )
                      }
                    </QueryBoundary>
                  </div>
                )}

                <Field label="Ghi chú đơn hàng">
                  <Textarea
                    rows={2}
                    value={note}
                    onChange={(e) => setNote(e.target.value)}
                    placeholder="vd: Cho thêm ống hút giấy, gọi khi tới quầy…"
                  />
                </Field>
              </Card>

              {/* Quote summary */}
              <Card className="p-5 space-y-3">
                {quoteQ.data && quoteQ.data.problems.length > 0 && (
                  <div className="rounded-xl bg-brick/10 border border-brick/20 p-3 space-y-1">
                    {quoteQ.data.problems.map((p, idx) => (
                      <p key={idx} className="text-xs text-brick flex items-center gap-1.5">
                        <AlertTriangle className="w-3.5 h-3.5 shrink-0" />{p.message}
                      </p>
                    ))}
                  </div>
                )}
                <div className="flex justify-between text-sm text-roast">
                  <span>Tạm tính ({cart.itemCount} món)</span>
                  <span className="tabular-nums">{formatVND(quoteQ.data?.subtotal ?? cart.subtotal)}</span>
                </div>
                {quoteQ.data && quoteQ.data.voucherDiscount > 0 && (
                  <div className="flex justify-between text-sm text-sage">
                    <span>Giảm giá</span>
                    <span className="tabular-nums">-{formatVND(quoteQ.data.voucherDiscount)}</span>
                  </div>
                )}
                <div className="flex justify-between font-heading font-bold text-lg pt-2 border-t border-roast/10">
                  <span>Tổng cộng</span>
                  <span className="tabular-nums text-caramel">{formatVND(quoteQ.data?.total ?? cart.subtotal)}</span>
                </div>
                {channel === 'QR_TABLE' && (
                  <Badge className="bg-roast/10 text-roast">Thanh toán sau tại bàn hoặc qua VietQR</Badge>
                )}
                <Button
                  size="lg"
                  className="w-full"
                  loading={createMut.isPending}
                  disabled={hasUnavailable || hasProblems || (channel === 'PICKUP' && !pickupSlotStart)}
                  onClick={() => createMut.mutate()}
                >
                  Đặt đơn ngay
                </Button>
              </Card>
            </div>
          )
        }
      </QueryBoundary>

      <ProductPickerModal
        productId={editingLine?.productId ?? null}
        initialQty={editingLine?.quantity}
        initialNote={editingLine?.note ?? ''}
        submitLabel="Cập nhật món"
        submitting={updateMut.isPending}
        onClose={() => setEditingLine(null)}
        onSubmit={(line) => {
          if (!editingLine) return;
          updateMut.mutate({
            key: editingLine.itemKey,
            quantity: line.quantity,
            selections: line.selections,
            note: line.note,
          });
        }}
      />
    </div>
  );
}

