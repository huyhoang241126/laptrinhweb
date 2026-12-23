import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Edit3, Gift, Plus, Ticket } from 'lucide-react';
import { toast } from 'sonner';
import { clsx } from 'clsx';
import { vouchersApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import type { MemberTier, OrderChannel, Reward, Voucher, VoucherInput } from '@/types/api';
import { Badge, Button, Card, Empty, Field, Input, Modal, Select, Spinner, Tabs } from '@/components/ui/kit';
import { FeatureGate } from '@/components/ui/FeatureGate';
import { formatVND } from '@/lib/format';
import { CHANNEL_LABEL } from '@/lib/labels';
import { describeVoucher } from '@/lib/voucher';

const WEEKDAYS = [
  { id: 1, label: 'T2' },
  { id: 2, label: 'T3' },
  { id: 3, label: 'T4' },
  { id: 4, label: 'T5' },
  { id: 5, label: 'T6' },
  { id: 6, label: 'T7' },
  { id: 7, label: 'CN' },
];

const CHANNELS: OrderChannel[] = ['QR_TABLE', 'PICKUP', 'DELIVERY', 'POS'];
const TIERS: { value: MemberTier | ''; label: string }[] = [
  { value: '', label: 'Mọi hạng' },
  { value: 'MEMBER', label: 'Thành viên' },
  { value: 'SILVER', label: 'Bạc' },
  { value: 'GOLD', label: 'Vàng' },
  { value: 'DIAMOND', label: 'Kim Cương' },
];

function emptyVoucher(): VoucherInput {
  const now = new Date();
  const start = new Date(now.getTime()).toISOString().slice(0, 16);
  const end = new Date(now.getTime() + 30 * 86400_000).toISOString().slice(0, 16);
  return {
    code: '',
    name: '',
    type: 'PERCENT',
    value: 10,
    maxDiscount: 30000,
    minOrder: 0,
    startAt: start,
    endAt: end,
    timeWindow: null,
    weekdays: null,
    channels: null,
    minTier: null,
    usageLimit: null,
    perUserLimit: null,
    active: true,
  };
}

export function AdminVouchersPage() {
  const [tab, setTab] = useState<'vouchers' | 'rewards'>('vouchers');

  return (
    <FeatureGate feature="vouchers" tier={2} title="Voucher & Điểm thưởng">
      <div className="space-y-4 max-w-6xl mx-auto">
        <div>
          <h1 className="text-2xl font-heading font-bold flex items-center gap-2">
            <Ticket className="w-6 h-6 text-caramel" />
            Voucher &amp; Phần thưởng đổi điểm
          </h1>
          <p className="text-sm text-roast mt-0.5">
            Tạo mã giảm giá theo khung giờ, ngày trong tuần, kênh bán và phần thưởng đổi điểm.
          </p>
        </div>

        <Tabs
          value={tab}
          onChange={setTab}
          tabs={[
            { id: 'vouchers', label: 'Voucher' },
            { id: 'rewards', label: 'Phần thưởng đổi điểm' },
          ]}
        />

        {tab === 'vouchers' ? <VouchersTab /> : <RewardsTab />}
      </div>
    </FeatureGate>
  );
}

function VouchersTab() {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['vouchers', 'list'], queryFn: () => vouchersApi.list() });
  const [editingId, setEditingId] = useState<number | null>(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [form, setForm] = useState<VoucherInput>(emptyVoucher);
  const [simSubtotal, setSimSubtotal] = useState<number>(100000);
  const [codeError, setCodeError] = useState<string | null>(null);

  const openCreate = () => {
    setEditingId(null);
    setForm(emptyVoucher());
    setCodeError(null);
    setModalOpen(true);
  };

  const openEdit = (v: Voucher) => {
    setEditingId(v.id);
    setForm({
      code: v.code,
      name: v.name,
      type: v.type,
      value: v.value,
      maxDiscount: v.maxDiscount,
      minOrder: v.minOrder,
      startAt: v.startAt.slice(0, 16),
      endAt: v.endAt.slice(0, 16),
      timeWindow: v.timeWindow,
      weekdays: v.weekdays,
      channels: v.channels,
      minTier: v.minTier,
      usageLimit: v.usageLimit,
      perUserLimit: v.perUserLimit,
      active: v.active,
    });
    setCodeError(null);
    setModalOpen(true);
  };

  const saveMut = useMutation({
    mutationFn: (payload: VoucherInput) =>
      editingId ? vouchersApi.update(editingId, payload) : vouchersApi.create(payload),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['vouchers', 'list'] });
      setModalOpen(false);
      toast.success(editingId ? 'Đã cập nhật voucher' : 'Đã tạo voucher mới');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const toggleMut = useMutation({
    mutationFn: ({ id, active }: { id: number; active: boolean }) => vouchersApi.toggleActive(id, active),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['vouchers', 'list'] });
      toast.success('Đã cập nhật trạng thái voucher');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const liveDescription = useMemo(() => describeVoucher(form), [form]);

  const simulatedDiscount = useMemo(() => {
    if (simSubtotal < (form.minOrder || 0)) return 0;
    if (form.type === 'PERCENT') {
      const raw = Math.round((simSubtotal * form.value) / 100);
      return form.maxDiscount && form.maxDiscount > 0 ? Math.min(raw, form.maxDiscount) : raw;
    }
    return Math.min(form.value, simSubtotal);
  }, [form, simSubtotal]);

  const toggleWeekday = (day: number) => {
    const cur = form.weekdays ?? [];
    const next = cur.includes(day) ? cur.filter((d) => d !== day) : [...cur, day].sort((a, b) => a - b);
    setForm({ ...form, weekdays: next.length > 0 ? next : null });
  };

  const toggleChannel = (ch: OrderChannel) => {
    const cur = form.channels ?? [];
    const next = cur.includes(ch) ? cur.filter((c) => c !== ch) : [...cur, ch];
    setForm({ ...form, channels: next.length > 0 ? next : null });
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const cleanCode = form.code.trim().toUpperCase();
    if (!/^[A-Z0-9]{4,20}$/.test(cleanCode)) {
      setCodeError('Mã voucher phải gồm 4–20 ký tự chữ hoa và số (A-Z, 0-9).');
      return;
    }
    setCodeError(null);
    saveMut.mutate({
      ...form,
      code: cleanCode,
      startAt: form.startAt.length === 16 ? `${form.startAt}:00+07:00` : form.startAt,
      endAt: form.endAt.length === 16 ? `${form.endAt}:00+07:00` : form.endAt,
    });
  };

  return (
    <div className="space-y-4">
      <div className="flex justify-end">
        <Button size="sm" onClick={openCreate}>
          <Plus className="w-4 h-4" />
          Tạo voucher
        </Button>
      </div>

      {q.isLoading ? (
        <div className="flex justify-center py-8"><Spinner /></div>
      ) : !q.data || q.data.length === 0 ? (
        <Empty title="Chưa có voucher nào" />
      ) : (
        <Card className="overflow-x-auto">
          <table className="w-full text-sm text-left">
            <thead className="bg-roast/5 text-roast text-xs uppercase">
              <tr>
                <th className="p-3">Mã</th>
                <th className="p-3">Tên &amp; mô tả</th>
                <th className="p-3 text-right">Đã dùng</th>
                <th className="p-3">Trạng thái</th>
                <th className="p-3 text-right">Thao tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-roast/10">
              {q.data.map((v) => (
                <tr key={v.id} className="hover:bg-cream/60">
                  <td className="p-3 font-mono font-bold text-espresso">{v.code}</td>
                  <td className="p-3">
                    <p className="font-medium text-espresso">{v.name}</p>
                    <p className="text-xs text-roast">{describeVoucher(v)}</p>
                  </td>
                  <td className="p-3 text-right tabular-nums">
                    {v.usedCount}{v.usageLimit ? ` / ${v.usageLimit}` : ''}
                  </td>
                  <td className="p-3">
                    <button
                      type="button"
                      onClick={() => toggleMut.mutate({ id: v.id, active: !v.active })}
                      className={clsx(
                        'px-2.5 py-1 rounded-full text-xs font-medium transition-colors',
                        v.active ? 'bg-sage/20 text-sage' : 'bg-roast/10 text-roast',
                      )}
                    >
                      {v.active ? 'Đang bật' : 'Tạm ngưng'}
                    </button>
                  </td>
                  <td className="p-3 text-right">
                    <Button variant="ghost" size="sm" onClick={() => openEdit(v)}>
                      <Edit3 className="w-4 h-4" />
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}

      <Modal open={modalOpen} onClose={() => setModalOpen(false)} title={editingId ? 'Sửa voucher' : 'Tạo voucher mới'} wide>
        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="grid sm:grid-cols-2 gap-3">
            <Field label="Mã voucher (4–20 ký tự A-Z, 0-9)" error={codeError ?? undefined}>
              <Input
                value={form.code}
                onChange={(e) => setForm({ ...form, code: e.target.value.toUpperCase() })}
                placeholder="VD: CAFE20"
                required
              />
            </Field>
            <Field label="Tên chương trình">
              <Input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} required />
            </Field>
          </div>

          <div className="grid sm:grid-cols-4 gap-3">
            <Field label="Loại giảm">
              <Select value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value as Voucher['type'] })}>
                <option value="PERCENT">Phần trăm (%)</option>
                <option value="FIXED">Số tiền cố định (₫)</option>
              </Select>
            </Field>
            <Field label={form.type === 'PERCENT' ? 'Giá trị (%)' : 'Giá trị (₫)'}>
              <Input
                type="number"
                min={1}
                max={form.type === 'PERCENT' ? 100 : undefined}
                value={form.value}
                onChange={(e) => setForm({ ...form, value: Number(e.target.value) })}
                required
              />
            </Field>
            <Field label="Giảm tối đa (₫)">
              <Input
                type="number"
                min={0}
                disabled={form.type === 'FIXED'}
                value={form.maxDiscount ?? ''}
                onChange={(e) => setForm({ ...form, maxDiscount: e.target.value ? Number(e.target.value) : null })}
              />
            </Field>
            <Field label="Đơn tối thiểu (₫)">
              <Input
                type="number"
                min={0}
                value={form.minOrder}
                onChange={(e) => setForm({ ...form, minOrder: Number(e.target.value) })}
              />
            </Field>
          </div>

          <div className="grid sm:grid-cols-2 gap-3">
            <Field label="Bắt đầu">
              <Input type="datetime-local" value={form.startAt} onChange={(e) => setForm({ ...form, startAt: e.target.value })} required />
            </Field>
            <Field label="Kết thúc">
              <Input type="datetime-local" value={form.endAt} onChange={(e) => setForm({ ...form, endAt: e.target.value })} required />
            </Field>
          </div>

          <div className="grid sm:grid-cols-2 gap-3">
            <Field label="Khung giờ từ (HH:mm)">
              <Input
                type="time"
                value={form.timeWindow?.from ?? ''}
                onChange={(e) =>
                  setForm({
                    ...form,
                    timeWindow: e.target.value ? { from: e.target.value, to: form.timeWindow?.to || '23:59' } : null,
                  })
                }
              />
            </Field>
            <Field label="Khung giờ đến (HH:mm)">
              <Input
                type="time"
                value={form.timeWindow?.to ?? ''}
                onChange={(e) =>
                  setForm({
                    ...form,
                    timeWindow: e.target.value ? { from: form.timeWindow?.from || '00:00', to: e.target.value } : null,
                  })
                }
              />
            </Field>
          </div>

          <div className="space-y-1.5">
            <span className="text-sm font-medium text-roast">Ngày áp dụng (để trống = mọi ngày)</span>
            <div className="flex flex-wrap gap-1.5">
              {WEEKDAYS.map((d) => {
                const selected = form.weekdays?.includes(d.id) ?? false;
                return (
                  <button
                    key={d.id}
                    type="button"
                    onClick={() => toggleWeekday(d.id)}
                    className={clsx(
                      'px-3 py-1 rounded-full text-xs font-medium border transition-colors',
                      selected ? 'bg-espresso text-foam border-espresso' : 'bg-white text-roast border-roast/20',
                    )}
                  >
                    {d.label}
                  </button>
                );
              })}
            </div>
          </div>

          <div className="space-y-1.5">
            <span className="text-sm font-medium text-roast">Kênh áp dụng (để trống = mọi kênh)</span>
            <div className="flex flex-wrap gap-3 text-sm">
              {CHANNELS.map((ch) => (
                <label key={ch} className="flex items-center gap-1.5">
                  <input
                    type="checkbox"
                    checked={form.channels?.includes(ch) ?? false}
                    onChange={() => toggleChannel(ch)}
                  />
                  {CHANNEL_LABEL[ch]}
                </label>
              ))}
            </div>
          </div>

          <div className="grid sm:grid-cols-3 gap-3">
            <Field label="Hạng tối thiểu">
              <Select
                value={form.minTier ?? ''}
                onChange={(e) => setForm({ ...form, minTier: (e.target.value || null) as MemberTier | null })}
              >
                {TIERS.map((t) => (
                  <option key={t.label} value={t.value}>{t.label}</option>
                ))}
              </Select>
            </Field>
            <Field label="Giới hạn tổng lượt">
              <Input
                type="number"
                min={1}
                value={form.usageLimit ?? ''}
                onChange={(e) => setForm({ ...form, usageLimit: e.target.value ? Number(e.target.value) : null })}
                placeholder="Không giới hạn"
              />
            </Field>
            <Field label="Giới hạn mỗi người">
              <Input
                type="number"
                min={1}
                value={form.perUserLimit ?? ''}
                onChange={(e) => setForm({ ...form, perUserLimit: e.target.value ? Number(e.target.value) : null })}
                placeholder="Không giới hạn"
              />
            </Field>
          </div>

          {/* Live description & simulator */}
          <div className="rounded-xl bg-cream/80 border border-roast/15 p-3.5 space-y-2">
            <p className="text-xs uppercase font-semibold text-roast">Mô tả hiển thị cho khách</p>
            <p className="text-sm font-medium text-espresso">{liveDescription}</p>
            <div className="pt-2 border-t border-roast/10 flex flex-wrap items-center gap-3 text-sm">
              <label className="flex items-center gap-2">
                <span className="text-xs text-roast">Thử đơn hàng:</span>
                <Input
                  type="number"
                  min={0}
                  step={10000}
                  value={simSubtotal}
                  onChange={(e) => setSimSubtotal(Number(e.target.value))}
                  className="w-32 py-1"
                />
              </label>
              <span className="text-xs text-roast">
                Giảm dự kiến: <strong className="text-sage">{formatVND(simulatedDiscount)}</strong>
              </span>
            </div>
            <p className="text-[11px] italic text-roast/80">
              Mô phỏng, giá thật do hệ thống tính khi đặt
            </p>
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <Button type="button" variant="secondary" onClick={() => setModalOpen(false)}>Huỷ</Button>
            <Button type="submit" loading={saveMut.isPending}>Lưu voucher</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}

function RewardsTab() {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['vouchers', 'admin-rewards'], queryFn: vouchersApi.adminRewards });
  const [editing, setEditing] = useState<(Omit<Reward, 'id'> & { id: number | null }) | null>(null);

  const saveMut = useMutation({
    mutationFn: (d: Omit<Reward, 'id'> & { id: number | null }) => {
      const { id, ...body } = d;
      return id ? vouchersApi.updateReward(id, body) : vouchersApi.createReward(body);
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['vouchers', 'admin-rewards'] });
      setEditing(null);
      toast.success('Đã lưu phần thưởng đổi điểm');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-4">
      <div className="flex justify-end">
        <Button
          size="sm"
          onClick={() =>
            setEditing({
              id: null,
              name: '',
              pointsCost: 100,
              voucherType: 'FIXED',
              voucherValue: 20000,
              maxDiscount: null,
              minOrder: 0,
              validDays: 30,
              active: true,
            })
          }
        >
          <Plus className="w-4 h-4" />
          Thêm phần thưởng
        </Button>
      </div>

      {q.isLoading ? (
        <div className="flex justify-center py-8"><Spinner /></div>
      ) : !q.data || q.data.length === 0 ? (
        <Empty title="Chưa có phần thưởng đổi điểm" />
      ) : (
        <Card className="overflow-x-auto">
          <table className="w-full text-sm text-left">
            <thead className="bg-roast/5 text-roast text-xs uppercase">
              <tr>
                <th className="p-3">Phần thưởng</th>
                <th className="p-3 text-right">Điểm đổi</th>
                <th className="p-3">Ưu đãi</th>
                <th className="p-3 text-right">Hạn dùng</th>
                <th className="p-3">Trạng thái</th>
                <th className="p-3 text-right">Thao tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-roast/10">
              {q.data.map((r) => (
                <tr key={r.id}>
                  <td className="p-3 font-semibold text-espresso flex items-center gap-2">
                    <Gift className="w-4 h-4 text-caramel" />
                    {r.name}
                  </td>
                  <td className="p-3 text-right tabular-nums font-medium">{r.pointsCost.toLocaleString('vi-VN')} điểm</td>
                  <td className="p-3">
                    {r.voucherType === 'PERCENT' ? `Giảm ${r.voucherValue}%` : `Giảm ${formatVND(r.voucherValue)}`}
                  </td>
                  <td className="p-3 text-right tabular-nums">{r.validDays} ngày</td>
                  <td className="p-3">
                    <Badge className={r.active ? 'bg-sage/20 text-sage' : 'bg-roast/10 text-roast'}>
                      {r.active ? 'Đang mở' : 'Ẩn'}
                    </Badge>
                  </td>
                  <td className="p-3 text-right">
                    <Button variant="ghost" size="sm" onClick={() => setEditing({ ...r })}>
                      <Edit3 className="w-4 h-4" />
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}

      <Modal open={!!editing} onClose={() => setEditing(null)} title={editing?.id ? 'Sửa phần thưởng' : 'Thêm phần thưởng'}>
        {editing && (
          <form onSubmit={(e) => { e.preventDefault(); saveMut.mutate(editing); }} className="space-y-3">
            <Field label="Tên phần thưởng">
              <Input value={editing.name} onChange={(e) => setEditing({ ...editing, name: e.target.value })} required />
            </Field>
            <div className="grid grid-cols-2 gap-3">
              <Field label="Số điểm cần đổi">
                <Input
                  type="number"
                  min={1}
                  value={editing.pointsCost}
                  onChange={(e) => setEditing({ ...editing, pointsCost: Number(e.target.value) })}
                  required
                />
              </Field>
              <Field label="Hiệu lực (ngày)">
                <Input
                  type="number"
                  min={1}
                  value={editing.validDays}
                  onChange={(e) => setEditing({ ...editing, validDays: Number(e.target.value) })}
                  required
                />
              </Field>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <Field label="Loại voucher">
                <Select
                  value={editing.voucherType}
                  onChange={(e) => setEditing({ ...editing, voucherType: e.target.value as Reward['voucherType'] })}
                >
                  <option value="FIXED">Giảm tiền (₫)</option>
                  <option value="PERCENT">Giảm %</option>
                </Select>
              </Field>
              <Field label="Giá trị">
                <Input
                  type="number"
                  min={1}
                  value={editing.voucherValue}
                  onChange={(e) => setEditing({ ...editing, voucherValue: Number(e.target.value) })}
                  required
                />
              </Field>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <Field label="Đơn tối thiểu (₫)">
                <Input
                  type="number"
                  min={0}
                  value={editing.minOrder}
                  onChange={(e) => setEditing({ ...editing, minOrder: Number(e.target.value) })}
                />
              </Field>
              <Field label="Giảm tối đa (₫)">
                <Input
                  type="number"
                  min={0}
                  value={editing.maxDiscount ?? ''}
                  onChange={(e) => setEditing({ ...editing, maxDiscount: e.target.value ? Number(e.target.value) : null })}
                />
              </Field>
            </div>
            <label className="flex items-center gap-2 text-sm">
              <input
                type="checkbox"
                checked={editing.active}
                onChange={(e) => setEditing({ ...editing, active: e.target.checked })}
              />
              Cho phép đổi thưởng
            </label>
            <div className="flex justify-end gap-2 pt-2">
              <Button type="button" variant="secondary" onClick={() => setEditing(null)}>Huỷ</Button>
              <Button type="submit" loading={saveMut.isPending}>Lưu</Button>
            </div>
          </form>
        )}
      </Modal>
    </div>
  );
}
