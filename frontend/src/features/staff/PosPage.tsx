import { useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertTriangle, Plus, Search, Trash2, UserSearch } from 'lucide-react';
import { toast } from 'sonner';
import { authApi, catalogApi, shiftsApi, staffApi, storeApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { createIdempotencyStore } from '@/lib/idempotency';
import { formatVND } from '@/lib/format';
import type { CartLineInput, CreateOrderRequest, CustomerLookup, PaymentMethod, ServiceType } from '@/types/api';
import { useFeatures } from '@/components/ui/FeatureGate';
import { Badge, Button, Card, Field, Input, Select, Textarea } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { ProductImage } from '@/components/ui/ProductImage';
import { ProductPickerModal } from '@/features/menu/ProductPickerModal';
import { CupLabelsModal } from '@/components/ui/CupLabelsModal';

interface PosLine extends CartLineInput {
  _id: string;
  productName: string;
  estPrice: number;
}

export function PosPage() {
  const qc = useQueryClient();
  const idem = useRef(createIdempotencyStore());

  const [categoryId, setCategoryId] = useState<number | undefined>(undefined);
  const [qText, setQText] = useState('');
  const [pickedId, setPickedId] = useState<number | null>(null);
  const [pickedMeta, setPickedMeta] = useState<{ name: string; price: number } | null>(null);

  const [lines, setLines] = useState<PosLine[]>([]);
  const [serviceType, setServiceType] = useState<ServiceType>('TAKE_AWAY');
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod | null>(null);
  const [tableId, setTableId] = useState<number | ''>('');
  const [phone, setPhone] = useState('');
  const [customerName, setCustomerName] = useState('');
  const [foundCustomer, setFoundCustomer] = useState<CustomerLookup | null>(null);
  const [note, setNote] = useState('');
  const [labelOrderId, setLabelOrderId] = useState<number | null>(null);

  const featuresQ = useFeatures();
  const shiftsEnabled = featuresQ.data?.features.shifts === true;
  const shiftQ = useQuery({
    queryKey: ['shifts', 'current'],
    queryFn: shiftsApi.current,
    enabled: shiftsEnabled,
  });
  const missingCashShift = shiftsEnabled && !shiftQ.isLoading && !shiftQ.data && paymentMethod === 'CASH';

  const catsQ = useQuery({ queryKey: ['categories'], queryFn: () => catalogApi.categories(false) });
  const prodsQ = useQuery({
    queryKey: ['pos-products', categoryId, qText],
    queryFn: () => catalogApi.products({ categoryId, q: qText.trim() || undefined, availableOnly: true, size: 40 }),
  });
  const tablesQ = useQuery({ queryKey: ['tables'], queryFn: storeApi.tables });

  const lookupMut = useMutation({
    mutationFn: (p: string) => authApi.lookupCustomer(p),
    onSuccess: (c) => {
      setFoundCustomer(c);
      setCustomerName(c.fullName);
      toast.success(`Tìm thấy khách: ${c.fullName}`);
    },
    onError: (e) => {
      setFoundCustomer(null);
      toast.error(errMsg(e));
    },
  });

  const createMut = useMutation({
    mutationFn: (req: CreateOrderRequest) => staffApi.create(req, idem.current.keyFor(req)),
    onSuccess: (order) => {
      idem.current.reset();
      qc.invalidateQueries({ queryKey: ['staff-orders'] });
      qc.invalidateQueries({ queryKey: ['kds'] });
      qc.invalidateQueries({ queryKey: ['tables'] });
      toast.success(`Đã tạo đơn POS ${order.code} (CONFIRMED)`);
      setLines([]);
      setNote('');
      setFoundCustomer(null);
      setPhone('');
      setCustomerName('');
      setLabelOrderId(order.id);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const estSubtotal = lines.reduce((sum, l) => sum + l.estPrice * l.quantity, 0);

  const handleSubmit = () => {
    if (lines.length === 0) return;
    if (serviceType === 'DINE_IN' && !tableId) {
      toast.error('Vui lòng chọn bàn cho đơn tại chỗ');
      return;
    }
    const req: CreateOrderRequest = {
      channel: 'POS',
      serviceType,
      tableToken: null,
      tableId: serviceType === 'DINE_IN' ? Number(tableId) : null,
      pickupSlotStart: null,
      delivery: null,
      items: lines.map(({ productId, quantity, selections, note: n }) => ({ productId, quantity, selections, note: n })),
      voucherCode: null,
      usePoints: 0,
      paymentMethod,
      customerPhone: phone.trim() || null,
      customerName: customerName.trim() || null,
      note: note.trim() || null,
    };
    createMut.mutate(req);
  };

  return (
    <div className="grid lg:grid-cols-12 gap-5">
      {/* Left: Menu */}
      <div className="lg:col-span-7 xl:col-span-8 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h1 className="text-2xl font-heading font-bold">POS Tại quầy</h1>
          <div className="relative w-full sm:w-64">
            <Search className="w-4 h-4 text-roast/60 absolute left-3 top-1/2 -translate-y-1/2" />
            <Input value={qText} onChange={(e) => setQText(e.target.value)} placeholder="Tìm món nhanh…" className="pl-9" />
          </div>
        </div>

        <div className="flex gap-2 overflow-x-auto pb-1">
          <button
            onClick={() => setCategoryId(undefined)}
            className={`px-3 py-1.5 rounded-full text-xs font-medium whitespace-nowrap ${categoryId === undefined ? 'bg-espresso text-foam' : 'bg-foam border border-roast/15 text-roast'}`}
          >
            Tất cả
          </button>
          {catsQ.data?.map((c) => (
            <button
              key={c.id}
              onClick={() => setCategoryId(c.id)}
              className={`px-3 py-1.5 rounded-full text-xs font-medium whitespace-nowrap ${categoryId === c.id ? 'bg-espresso text-foam' : 'bg-foam border border-roast/15 text-roast'}`}
            >
              {c.name}
            </button>
          ))}
        </div>

        <QueryBoundary q={prodsQ}>
          {(page) => (
            <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
              {page.content.map((p) => (
                <button
                  key={p.id}
                  type="button"
                  disabled={!p.available}
                  onClick={() => {
                    setPickedId(p.id);
                    setPickedMeta({ name: p.name, price: p.basePrice });
                  }}
                  className="text-left bg-foam rounded-2xl border border-roast/10 overflow-hidden hover:border-caramel transition-colors disabled:opacity-50"
                >
                  <ProductImage imageUrl={p.imageUrl} alt={p.name} className="w-full h-28" />
                  <div className="p-2.5">
                    <div className="font-heading font-semibold text-sm line-clamp-1">{p.name}</div>
                    <div className="flex items-center justify-between mt-1">
                      <span className="text-xs font-semibold text-caramel tabular-nums">{formatVND(p.basePrice)}</span>
                      <Plus className="w-4 h-4 text-espresso" />
                    </div>
                  </div>
                </button>
              ))}
            </div>
          )}
        </QueryBoundary>
      </div>

      {/* Right: Cart & Customer */}
      <div className="lg:col-span-5 xl:col-span-4">
        <Card className="p-4 space-y-4 sticky top-4">
          <h2 className="font-heading font-bold text-lg">Đơn đang tạo</h2>

          <div className="grid grid-cols-2 gap-2">
            <button
              type="button"
              onClick={() => setServiceType('TAKE_AWAY')}
              className={`py-2 rounded-xl text-sm font-medium border ${serviceType === 'TAKE_AWAY' ? 'bg-espresso text-foam border-espresso' : 'bg-white border-roast/20'}`}
            >
              Mang đi
            </button>
            <button
              type="button"
              onClick={() => setServiceType('DINE_IN')}
              className={`py-2 rounded-xl text-sm font-medium border ${serviceType === 'DINE_IN' ? 'bg-espresso text-foam border-espresso' : 'bg-white border-roast/20'}`}
            >
              Tại bàn
            </button>
          </div>

          {serviceType === 'DINE_IN' && (
            <Field label="Chọn bàn">
              <Select value={tableId} onChange={(e) => setTableId(e.target.value ? Number(e.target.value) : '')}>
                <option value="">-- Chọn bàn --</option>
                {tablesQ.data?.filter((t) => !t.mergedIntoId).map((t) => (
                  <option key={t.id} value={t.id}>
                    {t.name} ({t.zone}) · {t.status}
                  </option>
                ))}
              </Select>
            </Field>
          )}

          {/* Customer lookup */}
          <div className="space-y-2">
            <div className="flex gap-2">
              <Input
                value={phone}
                onChange={(e) => setPhone(e.target.value)}
                placeholder="SĐT khách (tra thành viên)"
              />
              <Button
                type="button"
                variant="secondary"
                loading={lookupMut.isPending}
                disabled={!phone.trim()}
                onClick={() => lookupMut.mutate(phone.trim())}
                title="Tra khách theo SĐT"
              >
                <UserSearch className="w-4 h-4" />
              </Button>
            </div>
            {foundCustomer && (
              <div className="text-xs bg-sage/15 text-espresso px-2.5 py-1.5 rounded-lg flex items-center justify-between">
                <span><b>{foundCustomer.fullName}</b> · {foundCustomer.tier ?? 'Thành viên'}</span>
                <Badge className="bg-sage/30 text-espresso">{foundCustomer.points ?? 0} điểm</Badge>
              </div>
            )}
            <Input
              value={customerName}
              onChange={(e) => setCustomerName(e.target.value)}
              placeholder="Tên khách (tuỳ chọn)"
            />
          </div>

          {/* Selected lines */}
          <div className="border-t border-b border-roast/10 py-3 max-h-60 overflow-y-auto space-y-2">
            {lines.length === 0 ? (
              <p className="text-xs text-roast text-center py-4">Chưa chọn món nào</p>
            ) : (
              lines.map((l) => (
                <div key={l._id} className="flex items-start justify-between gap-2 text-sm">
                  <div>
                    <div className="font-medium">{l.quantity}× {l.productName}</div>
                    {l.note && <div className="text-xs text-roast italic">{l.note}</div>}
                  </div>
                  <div className="flex items-center gap-1.5 shrink-0">
                    <span className="text-xs tabular-nums">{formatVND(l.estPrice * l.quantity)}</span>
                    <button
                      type="button"
                      onClick={() => setLines((cur) => cur.filter((x) => x._id !== l._id))}
                      className="text-brick p-1 hover:bg-brick/10 rounded"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>
              ))
            )}
          </div>

          <Textarea
            rows={2}
            value={note}
            onChange={(e) => setNote(e.target.value)}
            placeholder="Ghi chú chung của đơn…"
          />

          {/* Payment method selector */}
          <div className="space-y-2">
            <span className="text-xs font-medium text-roast">Phương thức thanh toán dự kiến</span>
            <div className="grid grid-cols-3 gap-1.5">
              {(
                [
                  { id: null, label: 'Thu sau' },
                  { id: 'CASH', label: 'Tiền mặt' },
                  { id: 'VIETQR', label: 'VietQR' },
                ] as const
              ).map((m) => (
                <button
                  key={String(m.id)}
                  type="button"
                  onClick={() => setPaymentMethod(m.id)}
                  className={`py-1.5 rounded-xl text-xs font-medium border ${
                    paymentMethod === m.id
                      ? 'bg-espresso text-foam border-espresso'
                      : 'bg-white border-roast/20 text-roast'
                  }`}
                >
                  {m.label}
                </button>
              ))}
            </div>
            {missingCashShift && (
              <div
                role="alert"
                className="flex items-start gap-2 rounded-xl bg-brick/10 text-brick px-3 py-2 text-xs"
              >
                <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" />
                <div>
                  Bạn chưa mở ca tiền mặt nên không thể thu tiền mặt.{' '}
                  <Link to="/staff/shift" className="underline font-semibold">
                    Mở ca ngay
                  </Link>
                </div>
              </div>
            )}
          </div>

          <div className="flex justify-between font-heading font-bold text-base">
            <span>Tạm tính</span>
            <span className="text-caramel tabular-nums">{formatVND(estSubtotal)}</span>
          </div>

          <Button
            size="lg"
            className="w-full"
            disabled={lines.length === 0}
            loading={createMut.isPending}
            onClick={handleSubmit}
          >
            Tạo đơn vào bếp
          </Button>
        </Card>
      </div>

      <ProductPickerModal
        productId={pickedId}
        onClose={() => setPickedId(null)}
        submitLabel="Thêm vào đơn POS"
        onSubmit={(line) => {
          setLines((cur) => [
            ...cur,
            {
              ...line,
              _id: `${Date.now()}-${Math.random()}`,
              productName: pickedMeta?.name ?? `Món #${line.productId}`,
              estPrice: pickedMeta?.price ?? 0,
            },
          ]);
          setPickedId(null);
        }}
      />

      <CupLabelsModal orderId={labelOrderId} onClose={() => setLabelOrderId(null)} />
    </div>
  );
}

