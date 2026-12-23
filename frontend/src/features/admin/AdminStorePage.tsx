import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Building2, Edit3, Plus, QrCode as QrIcon, RotateCw, Trash2 } from 'lucide-react';
import { toast } from 'sonner';
import { storeApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { TABLE_STATUS_COLOR, TABLE_STATUS_LABEL } from '@/lib/labels';
import type { BranchInput, DiningTable, OpeningHours } from '@/types/api';
import { Badge, Button, Card, Field, Input, Modal, Tabs } from '@/components/ui/kit';
import { useFeatures } from '@/components/ui/FeatureGate';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { QrCode } from '@/components/ui/QrCanvas';
import { useBranchStore } from '@/store/branchStore';

const WEEKDAYS = ['', 'Thứ 2', 'Thứ 3', 'Thứ 4', 'Thứ 5', 'Thứ 6', 'Thứ 7', 'Chủ nhật'];

const DEFAULT_HOURS: OpeningHours[] = [1, 2, 3, 4, 5, 6, 7].map((weekday) => ({
  weekday,
  open: '07:00',
  close: '22:00',
  closed: false,
}));

export function AdminStorePage() {
  const [tab, setTab] = useState<'branch' | 'tables'>('branch');
  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-heading font-bold">Cửa hàng & Bàn</h1>
      <Tabs
        value={tab}
        onChange={setTab}
        tabs={[
          { id: 'branch', label: 'Cấu hình chi nhánh' },
          { id: 'tables', label: 'Danh sách bàn & QR' },
        ]}
      />
      {tab === 'branch' ? <BranchConfigTab /> : <TablesCrudTab />}
    </div>
  );
}

function BranchConfigTab() {
  const qc = useQueryClient();
  const branchId = useBranchStore((s) => s.branchId);
  const setBranchId = useBranchStore((s) => s.setBranchId);
  const featuresQ = useFeatures();
  const multiBranchEnabled = featuresQ.data?.features.multiBranch === true;

  const q = useQuery({ queryKey: ['branch', branchId], queryFn: () => storeApi.branch(branchId) });
  const branchesQ = useQuery({
    queryKey: ['branches'],
    queryFn: storeApi.branches,
    enabled: multiBranchEnabled,
  });
  const [form, setForm] = useState<BranchInput | null>(null);
  const [newBranchOpen, setNewBranchOpen] = useState(false);
  const [newBranch, setNewBranch] = useState({ name: '', address: '', phone: '', lat: 10.7769, lng: 106.7009 });

  useEffect(() => {
    if (q.data) {
      const { id: _id, isOpenNow: _open, ...rest } = q.data;
      setForm(rest);
    }
  }, [q.data]);

  const saveMut = useMutation({
    mutationFn: (b: BranchInput) => storeApi.updateBranch(branchId, b),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['branch', branchId] });
      qc.invalidateQueries({ queryKey: ['branches'] });
      toast.success('Đã lưu cấu hình chi nhánh');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const createBranchMut = useMutation({
    mutationFn: () =>
      storeApi.createBranch({
        name: newBranch.name.trim(),
        address: newBranch.address.trim(),
        phone: newBranch.phone.trim(),
        lat: Number(newBranch.lat) || 10.7769,
        lng: Number(newBranch.lng) || 106.7009,
        openingHours: DEFAULT_HOURS,
        vietQr: null,
        shipping: {
          enabled: false,
          maxRadiusKm: 5,
          tiers: [{ uptoKm: 3, fee: 15000 }],
          freeShipThreshold: null,
          etaBaseMinutes: 15,
          etaPerKmMinutes: 5,
        },
        pickup: { slotMinutes: 15, maxOrdersPerSlot: 10, leadMinutes: 15 },
        acceptTimeoutMinutes: 10,
      }),
    onSuccess: (created) => {
      qc.invalidateQueries({ queryKey: ['branches'] });
      setBranchId(created.id);
      setNewBranchOpen(false);
      setNewBranch({ name: '', address: '', phone: '', lat: 10.7769, lng: 106.7009 });
      toast.success(`Đã tạo chi nhánh "${created.name}"`);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-5 max-w-3xl">
      {multiBranchEnabled && (
        <Card className="p-4 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <Building2 className="w-5 h-5 text-caramel" />
            <div>
              <p className="font-medium text-sm text-espresso">Quản lý đa chi nhánh</p>
              <p className="text-xs text-roast">
                Hiện có {(branchesQ.data ?? []).length} chi nhánh. Đang cấu hình chi nhánh #{branchId}.
              </p>
            </div>
          </div>
          <Button size="sm" onClick={() => setNewBranchOpen(true)}>
            <Plus className="w-4 h-4" />
            Thêm chi nhánh mới
          </Button>
        </Card>
      )}

      <QueryBoundary q={q}>
        {() =>
          form && (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                saveMut.mutate(form);
              }}
              className="space-y-5"
            >
            <Card className="p-5 space-y-3">
              <h2 className="font-heading font-semibold text-lg">Thông tin chung</h2>
              <div className="grid sm:grid-cols-2 gap-3">
                <Field label="Tên chi nhánh">
                  <Input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} required />
                </Field>
                <Field label="Số điện thoại">
                  <Input value={form.phone} onChange={(e) => setForm({ ...form, phone: e.target.value })} required />
                </Field>
              </div>
              <Field label="Địa chỉ">
                <Input value={form.address} onChange={(e) => setForm({ ...form, address: e.target.value })} required />
              </Field>
              <Field label="Thời gian tự huỷ đơn PENDING (phút)">
                <Input
                  type="number"
                  min={1}
                  max={60}
                  value={form.acceptTimeoutMinutes}
                  onChange={(e) => setForm({ ...form, acceptTimeoutMinutes: Number(e.target.value) })}
                />
              </Field>
            </Card>

            <Card className="p-5 space-y-3">
              <h2 className="font-heading font-semibold text-lg">Giờ mở cửa</h2>
              <div className="space-y-2">
                {form.openingHours.map((h, idx) => (
                  <div key={h.weekday} className="grid grid-cols-12 gap-2 items-center text-sm">
                    <span className="col-span-3 font-medium">{WEEKDAYS[h.weekday] ?? `Thứ ${h.weekday}`}</span>
                    <Input
                      className="col-span-3"
                      type="time"
                      disabled={h.closed}
                      value={h.open}
                      onChange={(e) => {
                        const next = [...form.openingHours];
                        next[idx] = { ...h, open: e.target.value };
                        setForm({ ...form, openingHours: next });
                      }}
                    />
                    <Input
                      className="col-span-3"
                      type="time"
                      disabled={h.closed}
                      value={h.close}
                      onChange={(e) => {
                        const next = [...form.openingHours];
                        next[idx] = { ...h, close: e.target.value };
                        setForm({ ...form, openingHours: next });
                      }}
                    />
                    <label className="col-span-3 flex items-center gap-1.5 text-xs">
                      <input
                        type="checkbox"
                        checked={h.closed}
                        onChange={(e) => {
                          const next = [...form.openingHours];
                          next[idx] = { ...h, closed: e.target.checked };
                          setForm({ ...form, openingHours: next });
                        }}
                      />
                      Nghỉ
                    </label>
                  </div>
                ))}
              </div>
            </Card>

            <Card className="p-5 space-y-3">
              <h2 className="font-heading font-semibold text-lg">Tài khoản VietQR</h2>
              <div className="grid sm:grid-cols-2 gap-3">
                <Field label="Mã BIN ngân hàng (vd: 970436)">
                  <Input
                    value={form.vietQr?.bankBin ?? ''}
                    onChange={(e) =>
                      setForm({
                        ...form,
                        vietQr: {
                          bankBin: e.target.value,
                          bankName: form.vietQr?.bankName ?? '',
                          accountNo: form.vietQr?.accountNo ?? '',
                          accountName: form.vietQr?.accountName ?? '',
                        },
                      })
                    }
                  />
                </Field>
                <Field label="Tên ngân hàng">
                  <Input
                    value={form.vietQr?.bankName ?? ''}
                    onChange={(e) =>
                      setForm({
                        ...form,
                        vietQr: {
                          bankBin: form.vietQr?.bankBin ?? '',
                          bankName: e.target.value,
                          accountNo: form.vietQr?.accountNo ?? '',
                          accountName: form.vietQr?.accountName ?? '',
                        },
                      })
                    }
                  />
                </Field>
                <Field label="Số tài khoản">
                  <Input
                    value={form.vietQr?.accountNo ?? ''}
                    onChange={(e) =>
                      setForm({
                        ...form,
                        vietQr: {
                          bankBin: form.vietQr?.bankBin ?? '',
                          bankName: form.vietQr?.bankName ?? '',
                          accountNo: e.target.value,
                          accountName: form.vietQr?.accountName ?? '',
                        },
                      })
                    }
                  />
                </Field>
                <Field label="Chủ tài khoản">
                  <Input
                    value={form.vietQr?.accountName ?? ''}
                    onChange={(e) =>
                      setForm({
                        ...form,
                        vietQr: {
                          bankBin: form.vietQr?.bankBin ?? '',
                          bankName: form.vietQr?.bankName ?? '',
                          accountNo: form.vietQr?.accountNo ?? '',
                          accountName: e.target.value,
                        },
                      })
                    }
                  />
                </Field>
              </div>
            </Card>

            <Card className="p-5 space-y-3">
              <h2 className="font-heading font-semibold text-lg">Cấu hình Mang đi (Pickup)</h2>
              <div className="grid sm:grid-cols-3 gap-3">
                <Field label="Độ dài khung giờ (phút)">
                  <Input
                    type="number"
                    min={5}
                    value={form.pickup.slotMinutes}
                    onChange={(e) => setForm({ ...form, pickup: { ...form.pickup, slotMinutes: Number(e.target.value) } })}
                  />
                </Field>
                <Field label="Số đơn tối đa / khung">
                  <Input
                    type="number"
                    min={1}
                    value={form.pickup.maxOrdersPerSlot}
                    onChange={(e) => setForm({ ...form, pickup: { ...form.pickup, maxOrdersPerSlot: Number(e.target.value) } })}
                  />
                </Field>
                <Field label="Đặt trước tối thiểu (phút)">
                  <Input
                    type="number"
                    min={0}
                    value={form.pickup.leadMinutes}
                    onChange={(e) => setForm({ ...form, pickup: { ...form.pickup, leadMinutes: Number(e.target.value) } })}
                  />
                </Field>
              </div>
            </Card>

            <Button type="submit" size="lg" loading={saveMut.isPending}>Lưu cấu hình</Button>
          </form>
        )
      }
      </QueryBoundary>

      <Modal open={newBranchOpen} onClose={() => setNewBranchOpen(false)} title="Thêm chi nhánh mới">
        <form
          onSubmit={(e) => {
            e.preventDefault();
            createBranchMut.mutate();
          }}
          className="space-y-3"
        >
          <Field label="Tên chi nhánh">
            <Input
              value={newBranch.name}
              onChange={(e) => setNewBranch({ ...newBranch, name: e.target.value })}
              placeholder="VD: Mộc Coffee - Quận 3"
              required
            />
          </Field>
          <Field label="Địa chỉ">
            <Input
              value={newBranch.address}
              onChange={(e) => setNewBranch({ ...newBranch, address: e.target.value })}
              placeholder="Số nhà, đường, quận/huyện"
              required
            />
          </Field>
          <Field label="Số điện thoại">
            <Input
              value={newBranch.phone}
              onChange={(e) => setNewBranch({ ...newBranch, phone: e.target.value })}
              placeholder="0901234567"
              required
            />
          </Field>
          <div className="grid grid-cols-2 gap-3">
            <Field label="Vĩ độ (lat)">
              <Input
                type="number"
                step="any"
                value={newBranch.lat}
                onChange={(e) => setNewBranch({ ...newBranch, lat: Number(e.target.value) })}
              />
            </Field>
            <Field label="Kinh độ (lng)">
              <Input
                type="number"
                step="any"
                value={newBranch.lng}
                onChange={(e) => setNewBranch({ ...newBranch, lng: Number(e.target.value) })}
              />
            </Field>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <Button type="button" variant="secondary" onClick={() => setNewBranchOpen(false)}>Huỷ</Button>
            <Button type="submit" loading={createBranchMut.isPending}>Tạo chi nhánh</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}

function TablesCrudTab() {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['tables'], queryFn: storeApi.tables });
  const [editing, setEditing] = useState<{ id: number | null; name: string; zone: string; seats: number; x: number; y: number } | null>(null);
  const [qrTable, setQrTable] = useState<DiningTable | null>(null);

  const qrQ = useQuery({
    queryKey: ['table-qr', qrTable?.id],
    queryFn: () => storeApi.qr(qrTable!.id),
    enabled: !!qrTable,
  });

  const saveMut = useMutation({
    mutationFn: (t: { id: number | null; name: string; zone: string; seats: number; x: number; y: number }) =>
      storeApi.saveTable(t.id, { name: t.name, zone: t.zone, seats: t.seats, x: t.x, y: t.y }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['tables'] });
      setEditing(null);
      toast.success('Đã lưu bàn');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const delMut = useMutation({
    mutationFn: storeApi.deleteTable,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['tables'] });
      toast.success('Đã xoá bàn');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const rotateMut = useMutation({
    mutationFn: storeApi.rotateQr,
    onSuccess: (res) => {
      qc.setQueryData(['table-qr', res.tableId], res);
      toast.success('Đã đổi mã QR mới (mã cũ đã vô hiệu)');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-4">
      <div className="flex justify-end">
        <Button size="sm" onClick={() => setEditing({ id: null, name: '', zone: 'Tầng 1', seats: 4, x: 0, y: 0 })}>
          <Plus className="w-4 h-4" />Thêm bàn
        </Button>
      </div>

      <QueryBoundary q={q}>
        {(tables) => (
          <Card className="overflow-x-auto">
            <table className="w-full text-sm text-left">
              <thead className="bg-roast/5 text-roast text-xs uppercase">
                <tr>
                  <th className="p-3">Tên bàn</th>
                  <th className="p-3">Khu vực</th>
                  <th className="p-3">Số chỗ</th>
                  <th className="p-3">Trạng thái</th>
                  <th className="p-3 text-right">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-roast/10">
                {tables.map((t) => (
                  <tr key={t.id}>
                    <td className="p-3 font-semibold">{t.name}</td>
                    <td className="p-3">{t.zone}</td>
                    <td className="p-3 tabular-nums">{t.seats}</td>
                    <td className="p-3"><Badge className={TABLE_STATUS_COLOR[t.status]}>{TABLE_STATUS_LABEL[t.status]}</Badge></td>
                    <td className="p-3 text-right whitespace-nowrap">
                      <Button variant="ghost" size="sm" onClick={() => setQrTable(t)} title="Xem / đổi QR">
                        <QrIcon className="w-4 h-4 text-caramel" />
                      </Button>
                      <Button variant="ghost" size="sm" onClick={() => setEditing({ id: t.id, name: t.name, zone: t.zone, seats: t.seats, x: t.x, y: t.y })}>
                        <Edit3 className="w-4 h-4" />
                      </Button>
                      <Button variant="ghost" size="sm" onClick={() => delMut.mutate(t.id)} disabled={t.status !== 'EMPTY'}>
                        <Trash2 className="w-4 h-4 text-brick" />
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </Card>
        )}
      </QueryBoundary>

      <Modal open={!!editing} onClose={() => setEditing(null)} title={editing?.id ? 'Sửa bàn' : 'Thêm bàn mới'}>
        {editing && (
          <form onSubmit={(e) => { e.preventDefault(); saveMut.mutate(editing); }} className="space-y-3">
            <Field label="Tên bàn (vd: Bàn 1)">
              <Input value={editing.name} onChange={(e) => setEditing({ ...editing, name: e.target.value })} required />
            </Field>
            <Field label="Khu vực">
              <Input value={editing.zone} onChange={(e) => setEditing({ ...editing, zone: e.target.value })} required />
            </Field>
            <Field label="Số chỗ ngồi">
              <Input type="number" min={1} max={20} value={editing.seats} onChange={(e) => setEditing({ ...editing, seats: Number(e.target.value) })} required />
            </Field>
            <div className="flex justify-end gap-2 pt-2">
              <Button type="button" variant="secondary" onClick={() => setEditing(null)}>Huỷ</Button>
              <Button type="submit" loading={saveMut.isPending}>Lưu</Button>
            </div>
          </form>
        )}
      </Modal>

      <Modal open={!!qrTable} onClose={() => setQrTable(null)} title={`Mã QR · ${qrTable?.name ?? ''}`}>
        <QueryBoundary q={qrQ}>
          {(qr) => {
            const fullUrl = qr.url.startsWith('http') ? qr.url : `${window.location.origin}${qr.url}`;
            return (
              <div className="text-center space-y-4">
                <div className="inline-block bg-white p-4 rounded-2xl border border-roast/10">
                  <QrCode value={fullUrl} size={220} />
                </div>
                <div className="text-xs font-mono bg-roast/5 p-2 rounded-lg break-all">{fullUrl}</div>
                <div className="flex justify-center gap-2">
                  <Button
                    variant="secondary"
                    size="sm"
                    loading={rotateMut.isPending}
                    onClick={() => qrTable && rotateMut.mutate(qrTable.id)}
                  >
                    <RotateCw className="w-4 h-4" />Xoay mã QR mới
                  </Button>
                  <Button size="sm" onClick={() => window.open(fullUrl, '_blank')}>Mở thử trang bàn</Button>
                </div>
              </div>
            );
          }}
        </QueryBoundary>
      </Modal>
    </div>
  );
}

