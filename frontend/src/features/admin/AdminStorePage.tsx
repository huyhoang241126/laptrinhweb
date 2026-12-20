import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Edit3, Plus, QrCode as QrIcon, RotateCw, Trash2 } from 'lucide-react';
import { toast } from 'sonner';
import { storeApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { TABLE_STATUS_COLOR, TABLE_STATUS_LABEL } from '@/lib/labels';
import type { BranchInput, DiningTable } from '@/types/api';
import { Badge, Button, Card, Field, Input, Modal, Tabs } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { QrCode } from '@/components/ui/QrCanvas';

const WEEKDAYS = ['', 'Thứ 2', 'Thứ 3', 'Thứ 4', 'Thứ 5', 'Thứ 6', 'Thứ 7', 'Chủ nhật'];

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
  const q = useQuery({ queryKey: ['branch', 1], queryFn: () => storeApi.branch(1) });
  const [form, setForm] = useState<BranchInput | null>(null);

  useEffect(() => {
    if (q.data) {
      const { id: _id, isOpenNow: _open, ...rest } = q.data;
      setForm(rest);
    }
  }, [q.data]);

  const saveMut = useMutation({
    mutationFn: (b: BranchInput) => storeApi.updateBranch(1, b),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['branch', 1] });
      toast.success('Đã lưu cấu hình chi nhánh');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <QueryBoundary q={q}>
      {() =>
        form && (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              saveMut.mutate(form);
            }}
            className="space-y-5 max-w-3xl"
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

