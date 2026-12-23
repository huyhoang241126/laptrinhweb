import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  AlertTriangle,
  Clock,
  Coins,
  Edit3,
  MapPin,
  ShoppingBag,
  Tag,
  Trash2,
  Truck,
  Users,
} from 'lucide-react';
import { toast } from 'sonner';
import {
  authApi,
  cartApi,
  groupOrdersApi,
  loyaltyApi,
  orderApi,
  storeApi,
} from '@/api/endpoints';
import { errMsg, isApiError } from '@/api/errors';
import { ERROR_MESSAGES, messageForCode } from '@/lib/errorMessages';
import { useAuthStore, isGuest } from '@/store/authStore';
import { createIdempotencyStore } from '@/lib/idempotency';
import { formatTime, formatVND } from '@/lib/format';
import { VOUCHER_REJECT_MESSAGE } from '@/lib/voucher';
import type {
  Address,
  CartLine,
  CreateOrderRequest,
  ErrorCode,
  OptionSelection,
  OrderChannel,
  PriceQuote,
  VoucherRejectReason,
} from '@/types/api';
import { Badge, Button, Card, Empty, Field, Input, Textarea } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { ProductImage } from '@/components/ui/ProductImage';
import { QtyStepper } from '@/components/ui/OptionPicker';
import { useFeatures } from '@/components/ui/FeatureGate';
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

export function resolveQuoteProblemMessage(
  problem: { code: ErrorCode; message: string },
  voucher?: PriceQuote['voucher'],
): string {
  if (problem.code === 'VOUCHER_INVALID') {
    if (voucher?.reason && voucher.reason in VOUCHER_REJECT_MESSAGE) {
      return VOUCHER_REJECT_MESSAGE[voucher.reason];
    }
    if (problem.message in VOUCHER_REJECT_MESSAGE) {
      return VOUCHER_REJECT_MESSAGE[problem.message as VoucherRejectReason];
    }
    return problem.message || ERROR_MESSAGES.VOUCHER_INVALID;
  }
  if (problem.code === 'POINTS_INSUFFICIENT') {
    return ERROR_MESSAGES.POINTS_INSUFFICIENT;
  }
  if (problem.code === 'OUT_OF_DELIVERY_RANGE') {
    return ERROR_MESSAGES.OUT_OF_DELIVERY_RANGE;
  }
  if (problem.message in VOUCHER_REJECT_MESSAGE) {
    return VOUCHER_REJECT_MESSAGE[problem.message as VoucherRejectReason];
  }
  return problem.message || messageForCode(problem.code);
}

export function CartPage() {
  const user = useAuthStore((s) => s.user);
  const tableToken = useAuthStore((s) => s.tableToken);
  const tableName = useAuthStore((s) => s.tableName);
  const guest = isGuest(user);
  const nav = useNavigate();
  const qc = useQueryClient();
  const idem = useRef(createIdempotencyStore());
  const [searchParams] = useSearchParams();
  const groupCode = searchParams.get('group')?.trim() || null;

  const featuresQ = useFeatures();
  const features = featuresQ.data?.features;
  const deliveryEnabled = !!features?.delivery;
  const vouchersEnabled = features?.vouchers;
  const loyaltyEnabled = features?.loyalty;
  const groupOrderEnabled = !!features?.groupOrder;

  const [channel, setChannel] = useState<OrderChannel>(tableToken || guest ? 'QR_TABLE' : 'PICKUP');
  const [pickupSlotStart, setPickupSlotStart] = useState<string | null>(null);
  const [note, setNote] = useState('');
  const [editingLine, setEditingLine] = useState<CartLine | null>(null);

  // Delivery state
  const [selectedAddressId, setSelectedAddressId] = useState<number | null>(null);
  const [recipient, setRecipient] = useState(user?.fullName ?? '');
  const [phone, setPhone] = useState(user?.phone ?? '');
  const [addressText, setAddressText] = useState('');
  const [latStr, setLatStr] = useState('10.7769');
  const [lngStr, setLngStr] = useState('106.7009');

  // Voucher & points state
  const [voucherInput, setVoucherInput] = useState('');
  const [appliedVoucher, setAppliedVoucher] = useState<string | null>(null);
  const [usePoints, setUsePoints] = useState<number>(0);

  const cartQ = useQuery({
    queryKey: ['cart'],
    queryFn: cartApi.get,
    enabled: !groupCode,
  });

  const groupQ = useQuery({
    queryKey: ['group-order', groupCode],
    queryFn: () => groupOrdersApi.get(groupCode!),
    enabled: !!groupCode,
  });

  useEffect(() => {
    if (groupQ.data) {
      setChannel(groupQ.data.channel);
    }
  }, [groupQ.data]);

  const activeItems = useMemo(() => {
    if (groupCode) return groupQ.data?.items ?? [];
    return cartQ.data?.items ?? [];
  }, [groupCode, groupQ.data, cartQ.data]);

  const activeSubtotal = groupCode ? (groupQ.data?.subtotal ?? 0) : (cartQ.data?.subtotal ?? 0);
  const activeItemCount = useMemo(() => {
    if (groupCode) return activeItems.reduce((s, i) => s + i.quantity, 0);
    return cartQ.data?.itemCount ?? 0;
  }, [groupCode, activeItems, cartQ.data]);

  const hasItems = activeItems.length > 0;

  const slotsQ = useQuery({
    queryKey: ['pickup-slots', todayISO()],
    queryFn: () => storeApi.pickupSlots(todayISO()),
    enabled: channel === 'PICKUP',
  });

  const addressesQ = useQuery({
    queryKey: ['my-addresses'],
    queryFn: authApi.addresses,
    enabled: channel === 'DELIVERY' && !!user && !guest,
  });

  const loyaltyQ = useQuery({
    queryKey: ['loyalty', 'me'],
    queryFn: loyaltyApi.me,
    enabled: !!loyaltyEnabled && !!user && !guest,
  });

  useEffect(() => {
    if (channel === 'PICKUP' && !pickupSlotStart && slotsQ.data) {
      const first = slotsQ.data.find((s) => s.available);
      if (first) setPickupSlotStart(first.start);
    }
  }, [channel, pickupSlotStart, slotsQ.data]);

  const applySavedAddress = (addr: Address) => {
    setSelectedAddressId(addr.id);
    setRecipient(addr.recipient);
    setPhone(addr.phone);
    setAddressText([addr.line1, addr.ward, addr.district, addr.city].filter(Boolean).join(', '));
    setLatStr(String(addr.lat));
    setLngStr(String(addr.lng));
  };

  useEffect(() => {
    if (channel === 'DELIVERY' && addressesQ.data && addressesQ.data.length > 0 && !addressText && selectedAddressId === null) {
      const def = addressesQ.data.find((a) => a.isDefault) ?? addressesQ.data[0];
      if (def) applySavedAddress(def);
    }
  }, [channel, addressesQ.data, addressText, selectedAddressId]);

  const parsedLat = Number(latStr);
  const parsedLng = Number(lngStr);
  const hasValidCoords = latStr.trim() !== '' && lngStr.trim() !== '' && Number.isFinite(parsedLat) && Number.isFinite(parsedLng);

  const deliveryQuoteQ = useQuery({
    queryKey: ['delivery-quote', parsedLat, parsedLng, activeSubtotal],
    queryFn: () => storeApi.deliveryQuote(parsedLat, parsedLng, activeSubtotal),
    enabled: channel === 'DELIVERY' && deliveryEnabled && hasItems && hasValidCoords,
    retry: false,
  });

  const effectiveTableToken = groupCode ? (groupQ.data?.tableToken ?? tableToken) : tableToken;

  const orderReq = useMemo<CreateOrderRequest>(() => ({
    channel,
    serviceType: channel === 'QR_TABLE' ? 'DINE_IN' : channel === 'DELIVERY' ? 'DELIVERY' : 'TAKE_AWAY',
    tableToken: channel === 'QR_TABLE' ? effectiveTableToken : null,
    tableId: null,
    pickupSlotStart: channel === 'PICKUP' ? pickupSlotStart : null,
    delivery:
      channel === 'DELIVERY'
        ? {
            addressId: selectedAddressId,
            recipient: recipient.trim() || null,
            phone: phone.trim() || null,
            address: addressText.trim() || null,
            lat: hasValidCoords ? parsedLat : null,
            lng: hasValidCoords ? parsedLng : null,
          }
        : null,
    items: null,
    voucherCode: vouchersEnabled ? appliedVoucher : null,
    usePoints: loyaltyEnabled ? Math.max(0, Math.floor(usePoints || 0)) : 0,
    paymentMethod: null,
    customerPhone: channel === 'DELIVERY' ? (phone.trim() || null) : null,
    customerName: channel === 'DELIVERY' ? (recipient.trim() || null) : null,
    note: note.trim() || null,
  }), [
    channel,
    effectiveTableToken,
    pickupSlotStart,
    selectedAddressId,
    recipient,
    phone,
    addressText,
    hasValidCoords,
    parsedLat,
    parsedLng,
    vouchersEnabled,
    appliedVoucher,
    loyaltyEnabled,
    usePoints,
    note,
  ]);

  const canQuote =
    hasItems &&
    (channel === 'QR_TABLE'
      ? !!effectiveTableToken
      : channel === 'PICKUP'
      ? !!pickupSlotStart
      : channel === 'DELIVERY'
      ? hasValidCoords
      : false);

  const quoteQ = useQuery({
    queryKey: ['order-quote', orderReq, activeSubtotal, activeItemCount, groupCode],
    queryFn: () => orderApi.quote(orderReq),
    enabled: canQuote,
    retry: false,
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

  const createGroupMut = useMutation({
    mutationFn: () =>
      groupOrdersApi.create({
        channel,
        tableToken: channel === 'QR_TABLE' ? tableToken : null,
      }),
    onSuccess: (g) => {
      toast.success(`Đã tạo đơn nhóm ${g.code}`);
      nav(`/g/${g.code}`);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const createMut = useMutation({
    mutationFn: () => {
      const key = idem.current.keyFor({ groupCode, orderReq });
      if (groupCode) {
        return groupOrdersApi.checkout(groupCode, orderReq, key);
      }
      return orderApi.create(orderReq, key);
    },
    onSuccess: (order) => {
      idem.current.reset();
      qc.invalidateQueries({ queryKey: ['cart'] });
      qc.invalidateQueries({ queryKey: ['my-orders'] });
      if (groupCode) qc.invalidateQueries({ queryKey: ['group-order', groupCode] });
      toast.success(`Đã tạo đơn ${order.code}`);
      nav(`/orders/${order.id}`);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const hasUnavailable = activeItems.some((i) => !i.available || i.issue);

  const problemMessages = useMemo(() => {
    const msgs: string[] = [];
    const seen = new Set<string>();
    const addMsg = (m: string) => {
      if (m && !seen.has(m)) {
        seen.add(m);
        msgs.push(m);
      }
    };
    if (quoteQ.data?.voucher && !quoteQ.data.voucher.valid && quoteQ.data.voucher.reason) {
      addMsg(VOUCHER_REJECT_MESSAGE[quoteQ.data.voucher.reason]);
    }
    if (quoteQ.data?.problems) {
      for (const p of quoteQ.data.problems) {
        addMsg(resolveQuoteProblemMessage(p, quoteQ.data.voucher));
      }
    }
    return msgs;
  }, [quoteQ.data]);

  const deliveryOutOfRange =
    channel === 'DELIVERY' &&
    ((deliveryQuoteQ.data && !deliveryQuoteQ.data.deliverable && deliveryQuoteQ.data.reason === 'OUT_OF_RANGE') ||
      (isApiError(deliveryQuoteQ.error) && deliveryQuoteQ.error.code === 'OUT_OF_DELIVERY_RANGE'));

  const deliveryBlocked =
    channel === 'DELIVERY' &&
    (!hasValidCoords ||
      !recipient.trim() ||
      !phone.trim() ||
      !addressText.trim() ||
      deliveryOutOfRange ||
      (deliveryQuoteQ.data !== undefined && !deliveryQuoteQ.data.deliverable));

  const hasProblems = problemMessages.length > 0;
  const effectiveDeliveryFee =
    channel === 'DELIVERY'
      ? (quoteQ.data?.deliveryFee ?? deliveryQuoteQ.data?.fee ?? 0)
      : (quoteQ.data?.deliveryFee ?? 0);
  const estimatedTotal =
    quoteQ.data?.total ??
    Math.max(0, activeSubtotal + effectiveDeliveryFee);

  const renderContent = () => {
    if (activeItems.length === 0) {
      return (
        <Empty
          title={groupCode ? 'Đơn nhóm chưa có món nào' : 'Giỏ hàng đang trống'}
          hint={groupCode ? 'Quay lại phòng đơn nhóm để thêm món.' : 'Hãy chọn vài món thơm ngon từ thực đơn Mộc Coffee.'}
        >
          <Link to={groupCode ? `/g/${groupCode}` : '/menu'} className="inline-block mt-4">
            <Button>
              <ShoppingBag className="w-4 h-4" />
              {groupCode ? 'Quay lại đơn nhóm' : 'Xem thực đơn'}
            </Button>
          </Link>
        </Empty>
      );
    }

    return (
      <div className="space-y-5">
        {groupCode && (
          <Card className="p-4 bg-caramel/10 border-caramel/30 flex items-center justify-between gap-3">
            <div className="flex items-center gap-2 text-sm text-espresso">
              <Users className="w-4 h-4 text-caramel shrink-0" />
              <span>
                Đang thanh toán cho đơn nhóm <strong className="font-mono">{groupCode}</strong>
              </span>
            </div>
            <Link to={`/g/${groupCode}`} className="text-xs font-medium text-caramel underline">
              Quay lại nhóm
            </Link>
          </Card>
        )}

        {/* Items */}
        <div className="space-y-3">
          {activeItems.map((line) => (
            <Card key={line.itemKey} className={`p-4 flex gap-3 ${!line.available ? 'border-brick/40 bg-brick/5' : ''}`}>
              <ProductImage imageUrl={line.imageUrl} alt={line.productName} className="w-20 h-20 rounded-xl shrink-0" />
              <div className="flex-1 min-w-0 space-y-1">
                <div className="flex items-start justify-between gap-2">
                  <h3 className="font-heading font-semibold text-base">{line.productName}</h3>
                  <span className="font-semibold tabular-nums text-sm">{formatVND(line.lineTotal)}</span>
                </div>
                {'addedBy' in line && typeof line.addedBy === 'string' && (
                  <p className="text-xs text-caramel font-medium">Thêm bởi: {line.addedBy}</p>
                )}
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
                {!groupCode ? (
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
                ) : (
                  <p className="text-xs text-roast pt-1">Số lượng: {line.quantity}</p>
                )}
              </div>
            </Card>
          ))}
        </div>

        {/* Channel & Pickup / Delivery */}
        <Card className="p-5 space-y-4">
          <h2 className="font-heading font-semibold text-lg">Hình thức nhận món</h2>
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            {effectiveTableToken && (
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
            {!guest && deliveryEnabled && (
              <button
                type="button"
                onClick={() => setChannel('DELIVERY')}
                className={`p-3 rounded-xl border text-left text-sm ${channel === 'DELIVERY' ? 'border-caramel bg-caramel/10 font-semibold' : 'border-roast/15 bg-white'}`}
              >
                <div className="flex items-center gap-1.5">
                  <Truck className="w-4 h-4 text-caramel" />Giao hàng tận nơi
                </div>
                <div className="text-xs text-roast font-normal">Tính phí theo khoảng cách</div>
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

          {channel === 'DELIVERY' && deliveryEnabled && (
            <div className="space-y-3 pt-2 border-t border-roast/10">
              {addressesQ.data && addressesQ.data.length > 0 && (
                <div className="space-y-1.5">
                  <span className="text-sm font-medium text-roast flex items-center gap-1.5">
                    <MapPin className="w-4 h-4 text-caramel" />Địa chỉ đã lưu
                  </span>
                  <div className="flex flex-wrap gap-2">
                    {addressesQ.data.map((a) => (
                      <button
                        key={a.id}
                        type="button"
                        onClick={() => applySavedAddress(a)}
                        className={`px-3 py-1.5 rounded-xl text-xs border text-left ${
                          selectedAddressId === a.id
                            ? 'bg-espresso text-foam border-espresso'
                            : 'bg-white border-roast/20 text-espresso hover:border-caramel'
                        }`}
                      >
                        <div className="font-medium">{a.label}</div>
                        <div className="opacity-80 line-clamp-1">{a.line1}</div>
                      </button>
                    ))}
                  </div>
                </div>
              )}

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <Field label="Người nhận">
                  <Input
                    value={recipient}
                    onChange={(e) => {
                      setSelectedAddressId(null);
                      setRecipient(e.target.value);
                    }}
                    placeholder="Nguyễn Văn A"
                  />
                </Field>
                <Field label="Số điện thoại">
                  <Input
                    value={phone}
                    onChange={(e) => {
                      setSelectedAddressId(null);
                      setPhone(e.target.value);
                    }}
                    placeholder="0901234567"
                  />
                </Field>
              </div>

              <Field label="Địa chỉ giao hàng">
                <Input
                  value={addressText}
                  onChange={(e) => {
                    setSelectedAddressId(null);
                    setAddressText(e.target.value);
                  }}
                  placeholder="Số nhà, đường, phường/xã, quận/huyện…"
                />
              </Field>

              <div className="grid grid-cols-2 gap-3">
                <Field label="Vĩ độ (lat)">
                  <Input
                    type="number"
                    step="0.0001"
                    value={latStr}
                    onChange={(e) => {
                      setSelectedAddressId(null);
                      setLatStr(e.target.value);
                    }}
                    placeholder="10.7769"
                  />
                </Field>
                <Field label="Kinh độ (lng)">
                  <Input
                    type="number"
                    step="0.0001"
                    value={lngStr}
                    onChange={(e) => {
                      setSelectedAddressId(null);
                      setLngStr(e.target.value);
                    }}
                    placeholder="106.7009"
                  />
                </Field>
              </div>

              {deliveryOutOfRange && (
                <div role="alert" className="rounded-xl bg-brick/10 border border-brick/20 p-3 text-xs text-brick flex items-center gap-2">
                  <AlertTriangle className="w-4 h-4 shrink-0" />
                  <span>
                    {ERROR_MESSAGES.OUT_OF_DELIVERY_RANGE} (OUT_OF_DELIVERY_RANGE)
                    {deliveryQuoteQ.data ? ` · Khoảng cách ${deliveryQuoteQ.data.distanceKm.toFixed(1)} km` : ''}
                  </span>
                </div>
              )}

              {deliveryQuoteQ.data && !deliveryQuoteQ.data.deliverable && deliveryQuoteQ.data.reason === 'CLOSED' && (
                <div role="alert" className="rounded-xl bg-brick/10 border border-brick/20 p-3 text-xs text-brick flex items-center gap-2">
                  <AlertTriangle className="w-4 h-4 shrink-0" />
                  <span>{ERROR_MESSAGES.STORE_CLOSED}</span>
                </div>
              )}

              {deliveryQuoteQ.data && deliveryQuoteQ.data.deliverable && (
                <div className="rounded-xl bg-sage/10 border border-sage/25 p-3 text-xs text-espresso flex flex-wrap items-center justify-between gap-2">
                  <span>
                    Khoảng cách ~<strong>{deliveryQuoteQ.data.distanceKm.toFixed(1)} km</strong> · Dự kiến{' '}
                    <strong>{deliveryQuoteQ.data.etaMinutes} phút</strong>
                  </span>
                  {deliveryQuoteQ.data.fee === 0 ? (
                    <Badge className="bg-sage text-white">Miễn phí giao hàng (đủ ngưỡng)</Badge>
                  ) : (
                    <span className="font-semibold tabular-nums">Phí giao: {formatVND(deliveryQuoteQ.data.fee)}</span>
                  )}
                </div>
              )}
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

        {/* Voucher & Loyalty Points */}
        <Card className="p-5 space-y-4">
          <h2 className="font-heading font-semibold text-lg">Ưu đãi & Điểm tích luỹ</h2>

          {/* Voucher */}
          <div className="space-y-2">
            <span className="text-sm font-medium text-roast flex items-center gap-1.5">
              <Tag className="w-4 h-4 text-caramel" />Mã giảm giá
            </span>
            {vouchersEnabled === false ? (
              <p className="text-xs text-roast/80 bg-roast/5 rounded-xl px-3 py-2">Cần bật tầng 2</p>
            ) : (
              <div className="flex gap-2">
                <Input
                  value={voucherInput}
                  onChange={(e) => setVoucherInput(e.target.value.toUpperCase())}
                  placeholder="Nhập mã voucher (vd: MOC20)"
                  aria-label="Mã giảm giá"
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') {
                      e.preventDefault();
                      setAppliedVoucher(voucherInput.trim() || null);
                    }
                  }}
                />
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => setAppliedVoucher(voucherInput.trim() || null)}
                >
                  Áp dụng
                </Button>
                {appliedVoucher && (
                  <Button
                    type="button"
                    variant="ghost"
                    onClick={() => {
                      setVoucherInput('');
                      setAppliedVoucher(null);
                    }}
                  >
                    Xoá
                  </Button>
                )}
              </div>
            )}
            {vouchersEnabled && quoteQ.data?.voucher?.valid && (
              <p className="text-xs text-sage font-medium">
                Đã áp dụng {quoteQ.data.voucher.voucher?.code}: giảm {formatVND(quoteQ.data.voucherDiscount)}
              </p>
            )}
          </div>

          {/* Loyalty Points */}
          <div className="space-y-2 pt-2 border-t border-roast/10">
            <div className="flex items-center justify-between">
              <span className="text-sm font-medium text-roast flex items-center gap-1.5">
                <Coins className="w-4 h-4 text-caramel" />Dùng điểm tích luỹ
              </span>
              {loyaltyEnabled && loyaltyQ.data && (
                <span className="text-xs text-roast tabular-nums">
                  Hiện có: <strong>{loyaltyQ.data.points}</strong> điểm
                </span>
              )}
            </div>
            {loyaltyEnabled === false ? (
              <p className="text-xs text-roast/80 bg-roast/5 rounded-xl px-3 py-2">Cần bật tầng 2</p>
            ) : guest ? (
              <p className="text-xs text-roast/70">Đăng nhập tài khoản thành viên để dùng điểm.</p>
            ) : (
              <Input
                type="number"
                min={0}
                step={1}
                value={usePoints}
                onChange={(e) => setUsePoints(Math.max(0, Number(e.target.value) || 0))}
                aria-label="Số điểm sử dụng"
                placeholder="0"
              />
            )}
          </div>
        </Card>

        {/* Quote summary */}
        <Card className="p-5 space-y-3">
          {problemMessages.length > 0 && (
            <div role="alert" className="rounded-xl bg-brick/10 border border-brick/20 p-3 space-y-1">
              {problemMessages.map((msg, idx) => (
                <p key={idx} className="text-xs text-brick flex items-center gap-1.5">
                  <AlertTriangle className="w-3.5 h-3.5 shrink-0" />
                  {msg}
                </p>
              ))}
            </div>
          )}
          <div className="flex justify-between text-sm text-roast">
            <span>Tạm tính ({activeItemCount} món)</span>
            <span className="tabular-nums">{formatVND(quoteQ.data?.subtotal ?? activeSubtotal)}</span>
          </div>
          {quoteQ.data && quoteQ.data.voucherDiscount > 0 && (
            <div className="flex justify-between text-sm text-sage">
              <span>Giảm giá voucher</span>
              <span className="tabular-nums">-{formatVND(quoteQ.data.voucherDiscount)}</span>
            </div>
          )}
          {quoteQ.data && quoteQ.data.pointsDiscount > 0 && (
            <div className="flex justify-between text-sm text-sage">
              <span>Giảm từ điểm tích luỹ</span>
              <span className="tabular-nums">-{formatVND(quoteQ.data.pointsDiscount)}</span>
            </div>
          )}
          {channel === 'DELIVERY' && (
            <div className="flex justify-between text-sm text-roast">
              <span>Phí giao hàng</span>
              <span className="tabular-nums">
                {effectiveDeliveryFee === 0 ? 'Miễn phí' : formatVND(effectiveDeliveryFee)}
              </span>
            </div>
          )}
          <div className="flex justify-between font-heading font-bold text-lg pt-2 border-t border-roast/10">
            <span>Tổng cộng</span>
            <span className="tabular-nums text-caramel">{formatVND(estimatedTotal)}</span>
          </div>
          {quoteQ.data && quoteQ.data.pointsToEarn > 0 && (
            <p className="text-xs text-roast/80">Dự kiến tích +{quoteQ.data.pointsToEarn} điểm sau khi hoàn tất đơn.</p>
          )}
          {channel === 'QR_TABLE' && (
            <Badge className="bg-roast/10 text-roast">Thanh toán sau tại bàn hoặc qua VietQR</Badge>
          )}
          <Button
            size="lg"
            className="w-full"
            loading={createMut.isPending}
            disabled={
              hasUnavailable ||
              hasProblems ||
              (channel === 'PICKUP' && !pickupSlotStart) ||
              deliveryBlocked
            }
            onClick={() => createMut.mutate()}
          >
            {groupCode ? 'Đặt đơn nhóm ngay' : 'Đặt đơn ngay'}
          </Button>
        </Card>
      </div>
    );
  };

  return (
    <div className="space-y-5 max-w-3xl mx-auto">
      <div className="flex items-center justify-between gap-2 flex-wrap">
        <h1 className="text-2xl font-heading font-bold">
          {groupCode ? `Đặt đơn nhóm ${groupCode}` : 'Giỏ hàng'}
        </h1>
        <div className="flex items-center gap-2">
          {!groupCode && groupOrderEnabled && (
            <Button
              variant="secondary"
              size="sm"
              loading={createGroupMut.isPending}
              onClick={() => createGroupMut.mutate()}
            >
              <Users className="w-4 h-4" />Gọi chung
            </Button>
          )}
          {!groupCode && hasItems && (
            <Button variant="ghost" size="sm" onClick={() => clearMut.mutate()}>
              <Trash2 className="w-4 h-4" />Xoá tất cả
            </Button>
          )}
        </div>
      </div>

      {groupCode ? (
        <QueryBoundary q={groupQ}>{() => renderContent()}</QueryBoundary>
      ) : (
        <QueryBoundary q={cartQ}>{() => renderContent()}</QueryBoundary>
      )}

      {!groupCode && (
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
      )}
    </div>
  );
}
