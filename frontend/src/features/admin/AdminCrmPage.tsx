import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Megaphone, Plus, Send, Settings2, Users } from 'lucide-react';
import { toast } from 'sonner';
import { clsx } from 'clsx';
import { crmApi, vouchersApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import type { Campaign, MarketingSettings, MemberTier } from '@/types/api';
import { Badge, Button, Card, Empty, Field, Input, Modal, Select, Spinner, Tabs, Textarea } from '@/components/ui/kit';
import { FeatureGate } from '@/components/ui/FeatureGate';
import { formatDateTime, formatVND } from '@/lib/format';

type SegmentKey = 'NEW' | 'RETURNING' | 'INACTIVE';

const SEGMENT_META: Record<SegmentKey, { label: string; desc: string; badge: string }> = {
  NEW: { label: 'Khách mới', desc: 'Mới đặt lần đầu', badge: 'bg-sky-100 text-sky-800' },
  RETURNING: { label: 'Khách quay lại', desc: 'Đặt từ 2 đơn trở lên', badge: 'bg-sage/20 text-sage' },
  INACTIVE: { label: 'Ngưng hoạt động', desc: 'Lâu chưa quay lại', badge: 'bg-amber-100 text-amber-800' },
};

const TIER_LABEL: Record<MemberTier, string> = {
  MEMBER: 'Thành viên',
  SILVER: 'Bạc',
  GOLD: 'Vàng',
  DIAMOND: 'Kim Cương',
};

export function AdminCrmPage() {
  const [tab, setTab] = useState<'customers' | 'settings' | 'campaigns'>('customers');

  return (
    <FeatureGate feature="crm" tier={2} title="CRM Khách hàng">
      <div className="space-y-4 max-w-6xl mx-auto">
        <div>
          <h1 className="text-2xl font-heading font-bold flex items-center gap-2">
            <Users className="w-6 h-6 text-caramel" />
            CRM &amp; Chiến dịch
          </h1>
          <p className="text-sm text-roast mt-0.5">
            Phân khúc khách hàng, cấu hình điểm thưởng &amp; hạng thành viên, gửi chiến dịch chăm sóc.
          </p>
        </div>

        <Tabs
          value={tab}
          onChange={setTab}
          tabs={[
            { id: 'customers', label: 'Khách hàng' },
            { id: 'settings', label: 'Cài đặt hạng & điểm' },
            { id: 'campaigns', label: 'Chiến dịch' },
          ]}
        />

        {tab === 'customers' && <CustomersTab />}
        {tab === 'settings' && <MarketingSettingsTab />}
        {tab === 'campaigns' && <CampaignsTab />}
      </div>
    </FeatureGate>
  );
}

function CustomersTab() {
  const [segment, setSegment] = useState<SegmentKey | ''>('');
  const [tier, setTier] = useState<MemberTier | ''>('');
  const [search, setSearch] = useState('');

  const segQ = useQuery({ queryKey: ['crm', 'segments'], queryFn: crmApi.segments });
  const custQ = useQuery({
    queryKey: ['crm', 'customers', segment, tier, search],
    queryFn: () =>
      crmApi.customers({
        segment: segment || undefined,
        tier: tier || undefined,
        q: search.trim() || undefined,
        page: 0,
        size: 50,
      }),
  });

  return (
    <div className="space-y-4">
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        {(['NEW', 'RETURNING', 'INACTIVE'] as SegmentKey[]).map((key) => {
          const active = segment === key;
          return (
            <button
              key={key}
              type="button"
              onClick={() => setSegment(active ? '' : key)}
              className={clsx(
                'text-left rounded-2xl border p-4 transition-all bg-foam shadow-sm',
                active ? 'border-caramel ring-2 ring-caramel/30' : 'border-roast/10 hover:border-caramel/50',
              )}
            >
              <div className="flex items-center justify-between">
                <span className="text-sm font-medium text-roast">{SEGMENT_META[key].label}</span>
                <Badge className={SEGMENT_META[key].badge}>{key}</Badge>
              </div>
              <p className="text-2xl font-heading font-bold text-espresso mt-2 tabular-nums">
                {segQ.data ? segQ.data[key].toLocaleString('vi-VN') : '—'}
              </p>
              <p className="text-xs text-roast/70 mt-0.5">{SEGMENT_META[key].desc}</p>
            </button>
          );
        })}
      </div>

      <Card className="p-4 flex flex-wrap items-center gap-3">
        <Input
          placeholder="Tìm theo tên hoặc SĐT..."
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          className="w-64"
        />
        <Select aria-label="Lọc hạng thành viên" value={tier} onChange={(e) => setTier(e.target.value as MemberTier | '')} className="w-48">
          <option value="">Tất cả hạng</option>
          {(Object.keys(TIER_LABEL) as MemberTier[]).map((t) => (
            <option key={t} value={t}>{TIER_LABEL[t]}</option>
          ))}
        </Select>
        {(segment || tier || search) && (
          <Button variant="ghost" size="sm" onClick={() => { setSegment(''); setTier(''); setSearch(''); }}>
            Xoá bộ lọc
          </Button>
        )}
      </Card>

      {custQ.isLoading ? (
        <div className="flex justify-center py-10"><Spinner /></div>
      ) : !custQ.data || custQ.data.content.length === 0 ? (
        <Empty title="Không tìm thấy khách hàng phù hợp" />
      ) : (
        <Card className="overflow-x-auto">
          <table className="w-full text-sm text-left">
            <thead className="bg-roast/5 text-roast text-xs uppercase">
              <tr>
                <th className="p-3">Khách hàng</th>
                <th className="p-3">SĐT</th>
                <th className="p-3">Phân khúc</th>
                <th className="p-3">Hạng</th>
                <th className="p-3 text-right">Số đơn</th>
                <th className="p-3 text-right">Tổng chi tiêu</th>
                <th className="p-3">Đơn gần nhất</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-roast/10">
              {custQ.data.content.map((c) => (
                <tr key={c.userId} className="hover:bg-cream/60">
                  <td className="p-3 font-semibold text-espresso">{c.name}</td>
                  <td className="p-3">{c.phone ?? '—'}</td>
                  <td className="p-3">
                    <Badge className={SEGMENT_META[c.segment].badge}>{SEGMENT_META[c.segment].label}</Badge>
                  </td>
                  <td className="p-3"><Badge>{TIER_LABEL[c.tier]}</Badge></td>
                  <td className="p-3 text-right tabular-nums">{c.orderCount}</td>
                  <td className="p-3 text-right tabular-nums font-medium">{formatVND(c.totalSpend)}</td>
                  <td className="p-3 text-roast">{formatDateTime(c.lastOrderAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}
    </div>
  );
}

function MarketingSettingsTab() {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['crm', 'settings'], queryFn: crmApi.settings });
  const [form, setForm] = useState<MarketingSettings | null>(null);
  const [valError, setValError] = useState<string | null>(null);

  useEffect(() => {
    if (q.data) setForm(q.data);
  }, [q.data]);

  const saveMut = useMutation({
    mutationFn: (b: MarketingSettings) => crmApi.updateSettings(b),
    onSuccess: (saved) => {
      qc.setQueryData(['crm', 'settings'], saved);
      toast.success('Đã lưu cài đặt hạng & điểm');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const validateAndSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!form) return;
    const positives = [
      form.pointsPerAmount,
      form.pointValue,
      form.inactiveDays,
      form.tierThresholds.SILVER,
      form.tierThresholds.GOLD,
      form.tierThresholds.DIAMOND,
    ];
    if (positives.some((n) => !Number.isInteger(n) || n <= 0)) {
      setValError('Tất cả giá trị cấu hình điểm, số ngày và ngưỡng hạng phải là số nguyên dương.');
      return;
    }
    if (!(form.tierThresholds.SILVER < form.tierThresholds.GOLD && form.tierThresholds.GOLD < form.tierThresholds.DIAMOND)) {
      setValError('Ngưỡng hạng phải tăng dần: Bạc (SILVER) < Vàng (GOLD) < Kim Cương (DIAMOND).');
      return;
    }
    setValError(null);
    saveMut.mutate(form);
  };

  if (q.isLoading || !form) return <div className="flex justify-center py-8"><Spinner /></div>;

  return (
    <form onSubmit={validateAndSubmit} className="space-y-4 max-w-2xl">
      <Card className="p-5 space-y-4">
        <h2 className="font-heading font-semibold text-lg flex items-center gap-2">
          <Settings2 className="w-5 h-5 text-caramel" />
          Quy tắc tích &amp; đổi điểm
        </h2>
        <div className="grid sm:grid-cols-3 gap-3">
          <Field label="Số tiền / 1 điểm (₫)">
            <Input
              type="number"
              min={1}
              step={1}
              value={form.pointsPerAmount}
              onChange={(e) => setForm({ ...form, pointsPerAmount: Number(e.target.value) })}
              required
            />
          </Field>
          <Field label="Giá trị 1 điểm (₫)">
            <Input
              type="number"
              min={1}
              step={1}
              value={form.pointValue}
              onChange={(e) => setForm({ ...form, pointValue: Number(e.target.value) })}
              required
            />
          </Field>
          <Field label="Số ngày coi là INACTIVE">
            <Input
              type="number"
              min={1}
              step={1}
              value={form.inactiveDays}
              onChange={(e) => setForm({ ...form, inactiveDays: Number(e.target.value) })}
              required
            />
          </Field>
        </div>
      </Card>

      <Card className="p-5 space-y-4">
        <h2 className="font-heading font-semibold text-lg">Ngưỡng chi tiêu 12 tháng (SILVER &lt; GOLD &lt; DIAMOND)</h2>
        <div className="grid sm:grid-cols-3 gap-3">
          <Field label="Hạng Bạc (SILVER)">
            <Input
              type="number"
              min={1}
              step={1}
              value={form.tierThresholds.SILVER}
              onChange={(e) => setForm({ ...form, tierThresholds: { ...form.tierThresholds, SILVER: Number(e.target.value) } })}
              required
            />
          </Field>
          <Field label="Hạng Vàng (GOLD)">
            <Input
              type="number"
              min={1}
              step={1}
              value={form.tierThresholds.GOLD}
              onChange={(e) => setForm({ ...form, tierThresholds: { ...form.tierThresholds, GOLD: Number(e.target.value) } })}
              required
            />
          </Field>
          <Field label="Hạng Kim Cương (DIAMOND)">
            <Input
              type="number"
              min={1}
              step={1}
              value={form.tierThresholds.DIAMOND}
              onChange={(e) => setForm({ ...form, tierThresholds: { ...form.tierThresholds, DIAMOND: Number(e.target.value) } })}
              required
            />
          </Field>
        </div>

        <h3 className="font-medium text-sm text-roast pt-2">Hệ số nhân điểm theo hạng</h3>
        <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
          {(['MEMBER', 'SILVER', 'GOLD', 'DIAMOND'] as MemberTier[]).map((t) => (
            <Field key={t} label={TIER_LABEL[t]}>
              <Input
                type="number"
                min={0.1}
                step={0.1}
                value={form.tierMultipliers[t]}
                onChange={(e) =>
                  setForm({
                    ...form,
                    tierMultipliers: { ...form.tierMultipliers, [t]: Number(e.target.value) },
                  })
                }
                required
              />
            </Field>
          ))}
        </div>

        {valError && <p className="text-sm text-brick font-medium" role="alert">{valError}</p>}

        <div className="flex justify-end pt-2">
          <Button type="submit" loading={saveMut.isPending}>Lưu cài đặt</Button>
        </div>
      </Card>
    </form>
  );
}

function CampaignsTab() {
  const qc = useQueryClient();
  const segQ = useQuery({ queryKey: ['crm', 'segments'], queryFn: crmApi.segments });
  const campQ = useQuery({ queryKey: ['crm', 'campaigns'], queryFn: crmApi.campaigns });
  const vouchQ = useQuery({ queryKey: ['vouchers', 'list'], queryFn: () => vouchersApi.list() });

  const [createOpen, setCreateOpen] = useState(false);
  const [name, setName] = useState('');
  const [segment, setSegment] = useState<Campaign['segment']>('ALL');
  const [voucherId, setVoucherId] = useState<string>('');
  const [message, setMessage] = useState('');

  const estimateRecipients = (seg: Campaign['segment']): number => {
    if (!segQ.data) return 0;
    if (seg === 'ALL') return segQ.data.NEW + segQ.data.RETURNING + segQ.data.INACTIVE;
    return segQ.data[seg] ?? 0;
  };

  const createMut = useMutation({
    mutationFn: () =>
      crmApi.createCampaign({
        name: name.trim(),
        segment,
        voucherId: voucherId ? Number(voucherId) : null,
        message: message.trim(),
      }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['crm', 'campaigns'] });
      setCreateOpen(false);
      setName('');
      setSegment('ALL');
      setVoucherId('');
      setMessage('');
      toast.success('Đã tạo chiến dịch mới');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const sendMut = useMutation({
    mutationFn: (id: number) => crmApi.sendCampaign(id),
    onSuccess: (updated) => {
      qc.setQueryData<Campaign[]>(['crm', 'campaigns'], (prev) =>
        prev ? prev.map((c) => (c.id === updated.id ? updated : c)) : [updated],
      );
      qc.invalidateQueries({ queryKey: ['crm', 'campaigns'] });
      toast.success(`Đã gửi chiến dịch tới ${updated.sentCount} khách hàng`);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-2 text-sm text-roast">
          <Megaphone className="w-4 h-4 text-caramel" />
          <span>Chiến dịch thông báo &amp; ưu đãi (Tầng 3)</span>
        </div>
        <Button size="sm" onClick={() => setCreateOpen(true)}>
          <Plus className="w-4 h-4" />
          Tạo chiến dịch
        </Button>
      </div>

      {campQ.isLoading ? (
        <div className="flex justify-center py-8"><Spinner /></div>
      ) : !campQ.data || campQ.data.length === 0 ? (
        <Empty title="Chưa có chiến dịch nào" hint="Tạo chiến dịch đầu tiên để chăm sóc khách hàng." />
      ) : (
        <div className="space-y-3">
          {campQ.data.map((c) => {
            const isSent = c.status === 'SENT';
            const est = estimateRecipients(c.segment);
            return (
              <Card key={c.id} className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                <div className="space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <h3 className="font-heading font-semibold text-espresso">{c.name}</h3>
                    <Badge className={isSent ? 'bg-sage/20 text-sage' : 'bg-amber-100 text-amber-800'}>
                      {isSent ? 'Đã gửi (SENT)' : 'Nháp (DRAFT)'}
                    </Badge>
                    <Badge>{c.segment === 'ALL' ? 'Tất cả' : SEGMENT_META[c.segment].label}</Badge>
                  </div>
                  <p className="text-sm text-roast">{c.message}</p>
                  <p className="text-xs text-roast/70">
                    {isSent
                      ? `Đã gửi ${c.sentCount} người lúc ${formatDateTime(c.sentAt)}`
                      : `Ước tính: ${est} người nhận`}
                  </p>
                </div>
                <Button
                  size="sm"
                  disabled={isSent || sendMut.isPending}
                  onClick={() => sendMut.mutate(c.id)}
                  data-testid={`send-campaign-${c.id}`}
                >
                  <Send className="w-4 h-4" />
                  {isSent ? 'Đã gửi' : `Gửi (${est} người)`}
                </Button>
              </Card>
            );
          })}
        </div>
      )}

      <Modal open={createOpen} onClose={() => setCreateOpen(false)} title="Tạo chiến dịch mới">
        <form
          onSubmit={(e) => {
            e.preventDefault();
            createMut.mutate();
          }}
          className="space-y-3"
        >
          <Field label="Tên chiến dịch">
            <Input value={name} onChange={(e) => setName(e.target.value)} required placeholder="VD: Quà quay lại cuối tuần" />
          </Field>
          <Field label="Phân khúc nhận">
            <Select value={segment} onChange={(e) => setSegment(e.target.value as Campaign['segment'])}>
              <option value="ALL">Tất cả ({estimateRecipients('ALL')} khách)</option>
              <option value="NEW">Khách mới ({estimateRecipients('NEW')} khách)</option>
              <option value="RETURNING">Khách quay lại ({estimateRecipients('RETURNING')} khách)</option>
              <option value="INACTIVE">Ngưng hoạt động ({estimateRecipients('INACTIVE')} khách)</option>
            </Select>
          </Field>
          <Field label="Voucher đính kèm (tuỳ chọn)">
            <Select value={voucherId} onChange={(e) => setVoucherId(e.target.value)}>
              <option value="">Không đính kèm</option>
              {(vouchQ.data ?? []).map((v) => (
                <option key={v.id} value={v.id}>{v.code} — {v.name}</option>
              ))}
            </Select>
          </Field>
          <Field label={`Nội dung thông điệp (${message.length}/200)`}>
            <Textarea
              rows={3}
              maxLength={200}
              value={message}
              onChange={(e) => setMessage(e.target.value.slice(0, 200))}
              required
              placeholder="Nội dung ngắn gọn tối đa 200 ký tự..."
            />
          </Field>
          <div className="flex justify-end gap-2 pt-2">
            <Button type="button" variant="secondary" onClick={() => setCreateOpen(false)}>Huỷ</Button>
            <Button type="submit" loading={createMut.isPending} disabled={!name.trim() || !message.trim()}>
              Tạo chiến dịch
            </Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
