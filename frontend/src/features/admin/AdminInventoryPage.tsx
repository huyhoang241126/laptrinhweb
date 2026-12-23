import { useEffect, useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  AlertTriangle, Boxes, Check, ClipboardCheck, Edit3, Eye, Flame, Plus, Trash2, Truck,
} from 'lucide-react';
import { toast } from 'sonner';
import { clsx } from 'clsx';
import { catalogApi, inventoryApi } from '@/api/endpoints';
import { errMsg, isApiError } from '@/api/errors';
import type {
  Ingredient, ReceiptLine, RecipeAdjustment, RecipeLine, StockMovement, Supplier,
} from '@/types/api';
import { Badge, Button, Card, Empty, Field, Input, Modal, Select, Spinner, Tabs, Textarea } from '@/components/ui/kit';
import { FeatureGate } from '@/components/ui/FeatureGate';
import { formatDateTime, formatVND } from '@/lib/format';
import { shiftIsoDate, todayVn } from './AdminReportsPage';

type InvTab = 'ingredients' | 'receipts' | 'suppliers' | 'stocktakes' | 'bom' | 'alerts' | 'variance' | 'movements';

const STATUS_BADGE: Record<Ingredient['status'], { label: string; cls: string }> = {
  OK: { label: 'OK', cls: 'bg-sage/20 text-sage' },
  LOW: { label: 'LOW', cls: 'bg-amber-100 text-amber-800' },
  OUT: { label: 'OUT', cls: 'bg-brick/15 text-brick' },
};

const UNIT_LABEL: Record<Ingredient['unit'], string> = { g: 'g', ml: 'ml', piece: 'cái' };

const WASTE_REASONS: { value: 'EXPIRED' | 'SPILLED' | 'DAMAGED' | 'OTHER'; label: string }[] = [
  { value: 'EXPIRED', label: 'Hết hạn (EXPIRED)' },
  { value: 'SPILLED', label: 'Đổ / rơi vỡ (SPILLED)' },
  { value: 'DAMAGED', label: 'Hư hỏng (DAMAGED)' },
  { value: 'OTHER', label: 'Khác (OTHER)' },
];

const MOVEMENT_TYPE_LABEL: Record<StockMovement['type'], string> = {
  RECEIPT: 'Nhập kho',
  CONSUME: 'Xuất pha chế',
  WASTE: 'Hao hụt',
  ADJUST: 'Điều chỉnh kiểm kho',
  RETURN: 'Trả lại',
};

export function AdminInventoryPage() {
  const [tab, setTab] = useState<InvTab>('ingredients');

  return (
    <FeatureGate feature="inventory" tier={2} title="Kho nguyên liệu">
      <div className="space-y-4 max-w-6xl mx-auto">
        <div>
          <h1 className="text-2xl font-heading font-bold flex items-center gap-2">
            <Boxes className="w-6 h-6 text-caramel" />
            Kho nguyên liệu
          </h1>
          <p className="text-sm text-roast mt-0.5">
            Quản lý tồn kho, nhập hàng, kiểm kho, công thức (BOM), cảnh báo và sổ kho.
          </p>
        </div>

        <Tabs
          value={tab}
          onChange={setTab}
          tabs={[
            { id: 'ingredients', label: 'Nguyên liệu' },
            { id: 'receipts', label: 'Nhập kho' },
            { id: 'suppliers', label: 'Nhà cung cấp' },
            { id: 'stocktakes', label: 'Kiểm kho' },
            { id: 'bom', label: 'Công thức (BOM)' },
            { id: 'alerts', label: 'Cảnh báo' },
            { id: 'variance', label: 'Hao hụt' },
            { id: 'movements', label: 'Sổ kho' },
          ]}
        />

        {tab === 'ingredients' && <IngredientsTab />}
        {tab === 'receipts' && <ReceiptsTab />}
        {tab === 'suppliers' && <SuppliersTab />}
        {tab === 'stocktakes' && <StocktakesTab />}
        {tab === 'bom' && <BomTab />}
        {tab === 'alerts' && <AlertsTab />}
        {tab === 'variance' && <VarianceTab />}
        {tab === 'movements' && <MovementsTab />}
      </div>
    </FeatureGate>
  );
}

function IngredientsTab() {
  const qc = useQueryClient();
  const [statusFilter, setStatusFilter] = useState<'ALL' | Ingredient['status']>('ALL');
  const [search, setSearch] = useState('');
  const [editing, setEditing] = useState<{ id: number | null; name: string; unit: Ingredient['unit']; minLevel: number; avgCost: number } | null>(null);
  const [batchIng, setBatchIng] = useState<Ingredient | null>(null);
  const [wasteIng, setWasteIng] = useState<Ingredient | null>(null);
  const [wasteQty, setWasteQty] = useState<number>(1);
  const [wasteReason, setWasteReason] = useState<'EXPIRED' | 'SPILLED' | 'DAMAGED' | 'OTHER'>('EXPIRED');
  const [wasteNote, setWasteNote] = useState('');
  const [wasteError, setWasteError] = useState<string | null>(null);

  const q = useQuery({ queryKey: ['inventory', 'ingredients'], queryFn: () => inventoryApi.ingredients() });
  const batchesQ = useQuery({
    queryKey: ['inventory', 'batches', batchIng?.id],
    queryFn: () => inventoryApi.batches(batchIng!.id),
    enabled: !!batchIng,
  });

  const saveMut = useMutation({
    mutationFn: (d: { id: number | null; name: string; unit: Ingredient['unit']; minLevel: number; avgCost: number }) =>
      d.id
        ? inventoryApi.updateIngredient(d.id, { name: d.name, unit: d.unit, minLevel: d.minLevel, avgCost: d.avgCost })
        : inventoryApi.createIngredient({ name: d.name, unit: d.unit, minLevel: d.minLevel, avgCost: d.avgCost }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['inventory', 'ingredients'] });
      setEditing(null);
      toast.success('Đã lưu nguyên liệu');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const wasteMut = useMutation({
    mutationFn: () =>
      inventoryApi.waste({
        ingredientId: wasteIng!.id,
        quantity: wasteQty,
        reason: wasteReason,
        note: wasteNote.trim() || null,
      }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['inventory', 'ingredients'] });
      qc.invalidateQueries({ queryKey: ['inventory', 'movements'] });
      setWasteIng(null);
      setWasteError(null);
      setWasteNote('');
      toast.success('Đã ghi nhận hao hụt');
    },
    onError: (e) => {
      if (isApiError(e) && e.code === 'INSUFFICIENT_STOCK') {
        const msg = 'Số lượng hao hụt vượt quá tồn kho hiện có (INSUFFICIENT_STOCK).';
        setWasteError(msg);
        toast.error(msg);
      } else {
        setWasteError(errMsg(e));
        toast.error(errMsg(e));
      }
    },
  });

  const filtered = useMemo(() => {
    return (q.data ?? []).filter((ing) => {
      if (statusFilter !== 'ALL' && ing.status !== statusFilter) return false;
      if (search.trim() && !ing.name.toLowerCase().includes(search.trim().toLowerCase())) return false;
      return true;
    });
  }, [q.data, statusFilter, search]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2">
          <Input
            placeholder="Tìm nguyên liệu..."
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            className="w-56"
          />
          {(['ALL', 'OK', 'LOW', 'OUT'] as const).map((st) => (
            <Button
              key={st}
              size="sm"
              variant={statusFilter === st ? 'primary' : 'secondary'}
              onClick={() => setStatusFilter(st)}
            >
              {st === 'ALL' ? 'Tất cả' : st}
            </Button>
          ))}
        </div>
        <Button size="sm" onClick={() => setEditing({ id: null, name: '', unit: 'g', minLevel: 0, avgCost: 0 })}>
          <Plus className="w-4 h-4" />
          Thêm nguyên liệu
        </Button>
      </div>

      {q.isLoading ? (
        <div className="flex justify-center py-10"><Spinner /></div>
      ) : filtered.length === 0 ? (
        <Empty title="Không có nguyên liệu" hint="Thử đổi bộ lọc hoặc thêm nguyên liệu mới." />
      ) : (
        <Card className="overflow-x-auto">
          <table className="w-full text-sm text-left">
            <thead className="bg-roast/5 text-roast text-xs uppercase">
              <tr>
                <th className="p-3">Nguyên liệu</th>
                <th className="p-3 text-right">Tồn kho</th>
                <th className="p-3">Đơn vị</th>
                <th className="p-3 text-right">Mức tối thiểu</th>
                <th className="p-3 text-right">Giá vốn TB</th>
                <th className="p-3">Hạn gần nhất</th>
                <th className="p-3">Trạng thái</th>
                <th className="p-3 text-right">Thao tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-roast/10">
              {filtered.map((ing) => (
                <tr key={ing.id} className="hover:bg-cream/60">
                  <td className="p-3 font-semibold text-espresso">{ing.name}</td>
                  <td className="p-3 text-right tabular-nums font-medium">{ing.onHand.toLocaleString('vi-VN')}</td>
                  <td className="p-3">{UNIT_LABEL[ing.unit]}</td>
                  <td className="p-3 text-right tabular-nums text-roast">{ing.minLevel.toLocaleString('vi-VN')}</td>
                  <td className="p-3 text-right tabular-nums">{formatVND(ing.avgCost)}</td>
                  <td className="p-3 text-roast">{ing.nearestExpiry ?? '—'}</td>
                  <td className="p-3">
                    <Badge className={STATUS_BADGE[ing.status].cls}>{STATUS_BADGE[ing.status].label}</Badge>
                  </td>
                  <td className="p-3 text-right whitespace-nowrap">
                    <Button variant="ghost" size="sm" onClick={() => setBatchIng(ing)} title="Xem lô">
                      <Eye className="w-4 h-4" />
                    </Button>
                    <Button
                      variant="ghost"
                      size="sm"
                      onClick={() => {
                        setWasteIng(ing);
                        setWasteQty(1);
                        setWasteReason('EXPIRED');
                        setWasteNote('');
                        setWasteError(null);
                      }}
                      title="Ghi hao hụt"
                    >
                      <Flame className="w-4 h-4 text-brick" />
                    </Button>
                    <Button
                      variant="ghost"
                      size="sm"
                      onClick={() => setEditing({ id: ing.id, name: ing.name, unit: ing.unit, minLevel: ing.minLevel, avgCost: ing.avgCost })}
                      title="Sửa"
                    >
                      <Edit3 className="w-4 h-4" />
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}

      <Modal open={!!editing} onClose={() => setEditing(null)} title={editing?.id ? 'Sửa nguyên liệu' : 'Thêm nguyên liệu'}>
        {editing && (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              saveMut.mutate(editing);
            }}
            className="space-y-3"
          >
            <Field label="Tên nguyên liệu">
              <Input value={editing.name} onChange={(e) => setEditing({ ...editing, name: e.target.value })} required />
            </Field>
            <div className="grid grid-cols-2 gap-3">
              <Field label="Đơn vị">
                <Select value={editing.unit} onChange={(e) => setEditing({ ...editing, unit: e.target.value as Ingredient['unit'] })}>
                  <option value="g">g</option>
                  <option value="ml">ml</option>
                  <option value="piece">cái (piece)</option>
                </Select>
              </Field>
              <Field label="Mức tối thiểu (minLevel)">
                <Input
                  type="number"
                  min={0}
                  step="any"
                  value={editing.minLevel}
                  onChange={(e) => setEditing({ ...editing, minLevel: Number(e.target.value) })}
                  required
                />
              </Field>
            </div>
            <Field label="Giá vốn trung bình (₫ / đơn vị)">
              <Input
                type="number"
                min={0}
                step="any"
                value={editing.avgCost}
                onChange={(e) => setEditing({ ...editing, avgCost: Number(e.target.value) })}
              />
            </Field>
            <div className="flex justify-end gap-2 pt-2">
              <Button type="button" variant="secondary" onClick={() => setEditing(null)}>Huỷ</Button>
              <Button type="submit" loading={saveMut.isPending}>Lưu</Button>
            </div>
          </form>
        )}
      </Modal>

      <Modal open={!!batchIng} onClose={() => setBatchIng(null)} title={`Các lô hàng · ${batchIng?.name ?? ''}`} wide>
        {batchesQ.isLoading ? (
          <div className="flex justify-center py-6"><Spinner /></div>
        ) : !batchesQ.data || batchesQ.data.length === 0 ? (
          <Empty title="Chưa có lô hàng nào" />
        ) : (
          <table className="w-full text-sm text-left">
            <thead className="bg-roast/5 text-roast text-xs uppercase">
              <tr>
                <th className="p-2.5">Mã lô</th>
                <th className="p-2.5 text-right">Còn lại</th>
                <th className="p-2.5 text-right">Đơn giá</th>
                <th className="p-2.5">Hạn sử dụng</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-roast/10">
              {batchesQ.data.map((b) => (
                <tr key={b.id}>
                  <td className="p-2.5 font-mono">#{b.id}</td>
                  <td className="p-2.5 text-right tabular-nums">{b.quantityRemaining} {batchIng ? UNIT_LABEL[batchIng.unit] : ''}</td>
                  <td className="p-2.5 text-right tabular-nums">{formatVND(b.unitCost)}</td>
                  <td className="p-2.5">{b.expiryDate ?? 'Không hạn'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Modal>

      <Modal open={!!wasteIng} onClose={() => setWasteIng(null)} title={`Ghi hao hụt · ${wasteIng?.name ?? ''}`}>
        {wasteIng && (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              setWasteError(null);
              wasteMut.mutate();
            }}
            className="space-y-3"
          >
            <p className="text-xs text-roast">
              Tồn kho hiện tại: <strong className="text-espresso">{wasteIng.onHand} {UNIT_LABEL[wasteIng.unit]}</strong>
            </p>
            <Field label={`Số lượng hao hụt (${UNIT_LABEL[wasteIng.unit]})`}>
              <Input
                type="number"
                min={0.01}
                step="any"
                value={wasteQty}
                onChange={(e) => setWasteQty(Number(e.target.value))}
                required
              />
            </Field>
            <Field label="Lý do">
              <Select value={wasteReason} onChange={(e) => setWasteReason(e.target.value as typeof wasteReason)}>
                {WASTE_REASONS.map((r) => (
                  <option key={r.value} value={r.value}>{r.label}</option>
                ))}
              </Select>
            </Field>
            <Field label="Ghi chú">
              <Textarea rows={2} value={wasteNote} onChange={(e) => setWasteNote(e.target.value)} placeholder="Chi tiết sự cố..." />
            </Field>
            {wasteError && (
              <p className="text-xs text-brick font-medium" role="alert">{wasteError}</p>
            )}
            <div className="flex justify-end gap-2 pt-2">
              <Button type="button" variant="secondary" onClick={() => setWasteIng(null)}>Huỷ</Button>
              <Button type="submit" variant="danger" loading={wasteMut.isPending}>Ghi hao hụt</Button>
            </div>
          </form>
        )}
      </Modal>
    </div>
  );
}

function ReceiptsTab() {
  const qc = useQueryClient();
  const ingQ = useQuery({ queryKey: ['inventory', 'ingredients'], queryFn: () => inventoryApi.ingredients() });
  const supQ = useQuery({ queryKey: ['inventory', 'suppliers'], queryFn: inventoryApi.suppliers });
  const recQ = useQuery({ queryKey: ['inventory', 'receipts'], queryFn: () => inventoryApi.receipts() });

  const [supplierId, setSupplierId] = useState<number>(0);
  const [note, setNote] = useState('');
  const [lines, setLines] = useState<ReceiptLine[]>([{ ingredientId: 0, quantity: 1, unitCost: 0, expiryDate: null }]);

  useEffect(() => {
    if (supplierId === 0 && supQ.data && supQ.data.length > 0) {
      setSupplierId(supQ.data[0].id);
    }
  }, [supQ.data, supplierId]);

  useEffect(() => {
    if (ingQ.data && ingQ.data.length > 0 && lines.length === 1 && lines[0].ingredientId === 0) {
      setLines([{ ingredientId: ingQ.data[0].id, quantity: 1, unitCost: ingQ.data[0].avgCost, expiryDate: null }]);
    }
  }, [ingQ.data, lines]);

  const totalAmount = useMemo(
    () => lines.reduce((sum, l) => sum + (Number(l.quantity) || 0) * (Number(l.unitCost) || 0), 0),
    [lines],
  );

  const addLine = () => {
    const defaultIng = ingQ.data?.[0];
    setLines((prev) => [
      ...prev,
      { ingredientId: defaultIng?.id ?? 0, quantity: 1, unitCost: defaultIng?.avgCost ?? 0, expiryDate: null },
    ]);
  };

  const removeLine = (idx: number) => {
    setLines((prev) => (prev.length <= 1 ? prev : prev.filter((_, i) => i !== idx)));
  };

  const createMut = useMutation({
    mutationFn: () =>
      inventoryApi.createReceipt({
        supplierId,
        lines: lines.map((l) => ({
          ingredientId: l.ingredientId,
          quantity: Number(l.quantity),
          unitCost: Number(l.unitCost),
          expiryDate: l.expiryDate || null,
        })),
        note: note.trim() || null,
      }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['inventory', 'receipts'] });
      qc.invalidateQueries({ queryKey: ['inventory', 'ingredients'] });
      qc.invalidateQueries({ queryKey: ['inventory', 'movements'] });
      setNote('');
      const defaultIng = ingQ.data?.[0];
      setLines([{ ingredientId: defaultIng?.id ?? 0, quantity: 1, unitCost: defaultIng?.avgCost ?? 0, expiryDate: null }]);
      toast.success('Đã tạo phiếu nhập kho');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-6">
      <Card className="p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="font-heading font-semibold text-lg">Tạo phiếu nhập kho</h2>
          <span className="text-xs text-roast">Phím tắt: Alt+N thêm dòng, Alt+Backspace xoá dòng đang chọn</span>
        </div>

        <form
          onSubmit={(e) => {
            e.preventDefault();
            createMut.mutate();
          }}
          onKeyDown={(e) => {
            if (e.altKey && e.key.toLowerCase() === 'n') {
              e.preventDefault();
              addLine();
            }
          }}
          className="space-y-4"
        >
          <div className="grid sm:grid-cols-2 gap-3">
            <Field label="Nhà cung cấp">
              <Select
                aria-label="Nhà cung cấp"
                value={supplierId}
                onChange={(e) => setSupplierId(Number(e.target.value))}
                required
              >
                <option value={0}>-- Chọn nhà cung cấp --</option>
                {(supQ.data ?? []).map((s) => (
                  <option key={s.id} value={s.id}>{s.name}</option>
                ))}
              </Select>
            </Field>
            <Field label="Ghi chú phiếu nhập">
              <Input value={note} onChange={(e) => setNote(e.target.value)} placeholder="Số hoá đơn, người giao..." />
            </Field>
          </div>

          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-sm font-medium text-roast">Chi tiết dòng nhập</span>
              <Button type="button" size="sm" variant="secondary" onClick={addLine}>
                <Plus className="w-4 h-4" />
                Thêm dòng
              </Button>
            </div>

            {lines.map((line, idx) => (
              <div
                key={idx}
                onKeyDown={(e) => {
                  if (e.altKey && e.key === 'Backspace' && lines.length > 1) {
                    e.preventDefault();
                    removeLine(idx);
                  }
                }}
                className="grid grid-cols-12 gap-2 items-end bg-cream/50 p-3 rounded-xl"
              >
                <div className="col-span-12 sm:col-span-4">
                  <label className="text-xs text-roast">Nguyên liệu</label>
                  <Select
                    aria-label={`Nguyên liệu dòng ${idx + 1}`}
                    value={line.ingredientId}
                    onChange={(e) => {
                      const next = [...lines];
                      next[idx] = { ...line, ingredientId: Number(e.target.value) };
                      setLines(next);
                    }}
                  >
                    {(ingQ.data ?? []).map((ing) => (
                      <option key={ing.id} value={ing.id}>{ing.name} ({UNIT_LABEL[ing.unit]})</option>
                    ))}
                  </Select>
                </div>
                <div className="col-span-4 sm:col-span-2">
                  <label className="text-xs text-roast">Số lượng</label>
                  <Input
                    aria-label={`Số lượng dòng ${idx + 1}`}
                    type="number"
                    min={0.01}
                    step="any"
                    value={line.quantity}
                    onChange={(e) => {
                      const next = [...lines];
                      next[idx] = { ...line, quantity: Number(e.target.value) };
                      setLines(next);
                    }}
                    required
                  />
                </div>
                <div className="col-span-4 sm:col-span-2">
                  <label className="text-xs text-roast">Đơn giá (₫)</label>
                  <Input
                    aria-label={`Đơn giá dòng ${idx + 1}`}
                    type="number"
                    min={0}
                    step="any"
                    value={line.unitCost}
                    onChange={(e) => {
                      const next = [...lines];
                      next[idx] = { ...line, unitCost: Number(e.target.value) };
                      setLines(next);
                    }}
                    required
                  />
                </div>
                <div className="col-span-4 sm:col-span-3">
                  <label className="text-xs text-roast">Hạn sử dụng</label>
                  <Input
                    type="date"
                    value={line.expiryDate ?? ''}
                    onChange={(e) => {
                      const next = [...lines];
                      next[idx] = { ...line, expiryDate: e.target.value || null };
                      setLines(next);
                    }}
                  />
                </div>
                <div className="col-span-12 sm:col-span-1 flex justify-end">
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    disabled={lines.length <= 1}
                    onClick={() => removeLine(idx)}
                    aria-label={`Xoá dòng ${idx + 1}`}
                  >
                    <Trash2 className="w-4 h-4 text-brick" />
                  </Button>
                </div>
              </div>
            ))}
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-roast/10">
            <div className="text-sm">
              Tổng tiền phiếu nhập:{' '}
              <strong className="text-lg text-espresso tabular-nums" data-testid="receipt-total">
                {formatVND(totalAmount)}
              </strong>
            </div>
            <Button type="submit" loading={createMut.isPending} disabled={supplierId <= 0 || lines.length === 0}>
              Lưu phiếu nhập
            </Button>
          </div>
        </form>
      </Card>

      <Card className="overflow-x-auto">
        <div className="p-4 border-b border-roast/10">
          <h3 className="font-heading font-semibold">Lịch sử phiếu nhập</h3>
        </div>
        {recQ.isLoading ? (
          <div className="flex justify-center py-8"><Spinner /></div>
        ) : !recQ.data || recQ.data.length === 0 ? (
          <Empty title="Chưa có phiếu nhập nào" />
        ) : (
          <table className="w-full text-sm text-left">
            <thead className="bg-roast/5 text-roast text-xs uppercase">
              <tr>
                <th className="p-3">Mã phiếu</th>
                <th className="p-3">Nhà cung cấp</th>
                <th className="p-3">Thời gian</th>
                <th className="p-3 text-right">Số dòng</th>
                <th className="p-3 text-right">Tổng tiền</th>
                <th className="p-3">Ghi chú</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-roast/10">
              {recQ.data.map((r) => (
                <tr key={r.id}>
                  <td className="p-3 font-mono font-medium">{r.code}</td>
                  <td className="p-3">{r.supplierName}</td>
                  <td className="p-3 text-roast">{formatDateTime(r.receivedAt)}</td>
                  <td className="p-3 text-right tabular-nums">{r.lines.length}</td>
                  <td className="p-3 text-right font-semibold tabular-nums">{formatVND(r.total)}</td>
                  <td className="p-3 text-roast">{r.note ?? '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Card>
    </div>
  );
}

function SuppliersTab() {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['inventory', 'suppliers'], queryFn: inventoryApi.suppliers });
  const [editing, setEditing] = useState<{ id: number | null; name: string; phone: string; email: string; note: string } | null>(null);

  const saveMut = useMutation({
    mutationFn: (d: { id: number | null; name: string; phone: string; email: string; note: string }) => {
      const payload: Omit<Supplier, 'id'> = {
        name: d.name.trim(),
        phone: d.phone.trim() || null,
        email: d.email.trim() || null,
        note: d.note.trim() || null,
      };
      return d.id ? inventoryApi.updateSupplier(d.id, payload) : inventoryApi.createSupplier(payload);
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['inventory', 'suppliers'] });
      setEditing(null);
      toast.success('Đã lưu nhà cung cấp');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-4">
      <div className="flex justify-end">
        <Button size="sm" onClick={() => setEditing({ id: null, name: '', phone: '', email: '', note: '' })}>
          <Plus className="w-4 h-4" />
          Thêm nhà cung cấp
        </Button>
      </div>
      {q.isLoading ? (
        <div className="flex justify-center py-8"><Spinner /></div>
      ) : !q.data || q.data.length === 0 ? (
        <Empty title="Chưa có nhà cung cấp nào" />
      ) : (
        <Card className="overflow-x-auto">
          <table className="w-full text-sm text-left">
            <thead className="bg-roast/5 text-roast text-xs uppercase">
              <tr>
                <th className="p-3">Tên nhà cung cấp</th>
                <th className="p-3">Điện thoại</th>
                <th className="p-3">Email</th>
                <th className="p-3">Ghi chú</th>
                <th className="p-3 text-right">Thao tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-roast/10">
              {q.data.map((s) => (
                <tr key={s.id}>
                  <td className="p-3 font-semibold text-espresso flex items-center gap-2">
                    <Truck className="w-4 h-4 text-caramel" />
                    {s.name}
                  </td>
                  <td className="p-3">{s.phone ?? '—'}</td>
                  <td className="p-3">{s.email ?? '—'}</td>
                  <td className="p-3 text-roast">{s.note ?? '—'}</td>
                  <td className="p-3 text-right">
                    <Button
                      variant="ghost"
                      size="sm"
                      onClick={() => setEditing({ id: s.id, name: s.name, phone: s.phone ?? '', email: s.email ?? '', note: s.note ?? '' })}
                    >
                      <Edit3 className="w-4 h-4" />
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}

      <Modal open={!!editing} onClose={() => setEditing(null)} title={editing?.id ? 'Sửa nhà cung cấp' : 'Thêm nhà cung cấp'}>
        {editing && (
          <form onSubmit={(e) => { e.preventDefault(); saveMut.mutate(editing); }} className="space-y-3">
            <Field label="Tên nhà cung cấp">
              <Input value={editing.name} onChange={(e) => setEditing({ ...editing, name: e.target.value })} required />
            </Field>
            <div className="grid grid-cols-2 gap-3">
              <Field label="Số điện thoại">
                <Input value={editing.phone} onChange={(e) => setEditing({ ...editing, phone: e.target.value })} />
              </Field>
              <Field label="Email">
                <Input type="email" value={editing.email} onChange={(e) => setEditing({ ...editing, email: e.target.value })} />
              </Field>
            </div>
            <Field label="Ghi chú">
              <Textarea rows={2} value={editing.note} onChange={(e) => setEditing({ ...editing, note: e.target.value })} />
            </Field>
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

function StocktakesTab() {
  const qc = useQueryClient();
  const ingQ = useQuery({ queryKey: ['inventory', 'ingredients'], queryFn: () => inventoryApi.ingredients() });
  const stQ = useQuery({ queryKey: ['inventory', 'stocktakes'], queryFn: () => inventoryApi.stocktakes() });
  const [counts, setCounts] = useState<Record<number, number>>({});
  const [note, setNote] = useState('');
  const [confirmId, setConfirmId] = useState<number | null>(null);

  useEffect(() => {
    if (ingQ.data && Object.keys(counts).length === 0) {
      const init: Record<number, number> = {};
      for (const ing of ingQ.data) init[ing.id] = ing.onHand;
      setCounts(init);
    }
  }, [ingQ.data, counts]);

  const draftMut = useMutation({
    mutationFn: () =>
      inventoryApi.createStocktake({
        lines: (ingQ.data ?? []).map((ing) => ({
          ingredientId: ing.id,
          countedQty: counts[ing.id] ?? ing.onHand,
        })),
        note: note.trim() || null,
      }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['inventory', 'stocktakes'] });
      setNote('');
      toast.success('Đã tạo phiếu kiểm kho nháp (DRAFT)');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const confirmMut = useMutation({
    mutationFn: (id: number) => inventoryApi.confirmStocktake(id),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['inventory', 'stocktakes'] });
      qc.invalidateQueries({ queryKey: ['inventory', 'ingredients'] });
      qc.invalidateQueries({ queryKey: ['inventory', 'movements'] });
      setConfirmId(null);
      toast.success('Đã xác nhận điều chỉnh tồn kho');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-6">
      <Card className="p-5 space-y-4">
        <div className="flex items-center justify-between gap-2">
          <h2 className="font-heading font-semibold text-lg flex items-center gap-2">
            <ClipboardCheck className="w-5 h-5 text-caramel" />
            Tạo phiếu kiểm kho mới
          </h2>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-sm text-left">
            <thead className="bg-roast/5 text-roast text-xs uppercase">
              <tr>
                <th className="p-2.5">Nguyên liệu</th>
                <th className="p-2.5 text-right">Hệ thống</th>
                <th className="p-2.5 text-right w-40">Đếm thực tế</th>
                <th className="p-2.5 text-right">Chênh lệch</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-roast/10">
              {(ingQ.data ?? []).map((ing) => {
                const actual = counts[ing.id] ?? ing.onHand;
                const diff = actual - ing.onHand;
                return (
                  <tr key={ing.id}>
                    <td className="p-2.5 font-medium">{ing.name} ({UNIT_LABEL[ing.unit]})</td>
                    <td className="p-2.5 text-right tabular-nums">{ing.onHand}</td>
                    <td className="p-2.5 text-right">
                      <Input
                        type="number"
                        min={0}
                        step="any"
                        value={actual}
                        onChange={(e) => setCounts({ ...counts, [ing.id]: Number(e.target.value) })}
                        className="text-right py-1.5"
                      />
                    </td>
                    <td className={clsx('p-2.5 text-right tabular-nums font-semibold', diff < 0 ? 'text-brick' : diff > 0 ? 'text-sage' : 'text-roast')}>
                      {diff > 0 ? `+${diff}` : diff}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <Input
            placeholder="Ghi chú kiểm kho..."
            value={note}
            onChange={(e) => setNote(e.target.value)}
            className="max-w-sm"
          />
          <Button onClick={() => draftMut.mutate()} loading={draftMut.isPending} disabled={(ingQ.data ?? []).length === 0}>
            Tạo phiếu nháp (DRAFT)
          </Button>
        </div>
      </Card>

      <div className="space-y-3">
        <h3 className="font-heading font-semibold text-base">Danh sách phiếu kiểm kho</h3>
        {(stQ.data ?? []).length === 0 ? (
          <Empty title="Chưa có phiếu kiểm kho" />
        ) : (
          (stQ.data ?? []).map((st) => (
            <Card key={st.id} className="p-4 space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <span className="font-mono font-semibold text-espresso">{st.code}</span>
                  <Badge className={st.status === 'CONFIRMED' ? 'bg-sage/20 text-sage' : 'bg-amber-100 text-amber-800'}>
                    {st.status === 'CONFIRMED' ? 'Đã xác nhận' : 'Nháp (DRAFT)'}
                  </Badge>
                  <span className="text-xs text-roast">{formatDateTime(st.countedAt)}</span>
                </div>
                {st.status === 'DRAFT' && (
                  <Button size="sm" variant="danger" onClick={() => setConfirmId(st.id)}>
                    Xác nhận điều chỉnh
                  </Button>
                )}
              </div>
              <div className="overflow-x-auto">
                <table className="w-full text-xs text-left">
                  <thead className="text-roast uppercase border-b border-roast/10">
                    <tr>
                      <th className="py-1.5 pr-2">Nguyên liệu</th>
                      <th className="py-1.5 px-2 text-right">Hệ thống</th>
                      <th className="py-1.5 px-2 text-right">Thực tế</th>
                      <th className="py-1.5 px-2 text-right">Chênh lệch</th>
                      <th className="py-1.5 pl-2 text-right">Giá trị lệch</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-roast/10">
                    {st.lines.map((l) => (
                      <tr key={l.ingredientId}>
                        <td className="py-1.5 pr-2 font-medium">{l.ingredientName}</td>
                        <td className="py-1.5 px-2 text-right tabular-nums">{l.systemQty}</td>
                        <td className="py-1.5 px-2 text-right tabular-nums">{l.countedQty}</td>
                        <td className={clsx('py-1.5 px-2 text-right tabular-nums font-medium', l.variance < 0 ? 'text-brick' : l.variance > 0 ? 'text-sage' : '')}>
                          {l.variance > 0 ? `+${l.variance}` : l.variance}
                        </td>
                        <td className="py-1.5 pl-2 text-right tabular-nums">{formatVND(l.varianceValue)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </Card>
          ))
        )}
      </div>

      <Modal open={confirmId !== null} onClose={() => setConfirmId(null)} title="Xác nhận điều chỉnh kiểm kho">
        <div className="space-y-4">
          <div className="rounded-xl bg-amber-50 border border-amber-200 p-3 flex items-start gap-2 text-sm text-amber-900">
            <AlertTriangle className="w-5 h-5 shrink-0 mt-0.5 text-amber-600" />
            <p>
              Thao tác này sẽ cập nhật trực tiếp tồn kho theo số đếm thực tế và <strong>được ghi vào nhật ký Audit</strong>. Không thể hoàn tác sau khi xác nhận.
            </p>
          </div>
          <div className="flex justify-end gap-2">
            <Button variant="secondary" onClick={() => setConfirmId(null)}>Huỷ</Button>
            <Button variant="danger" loading={confirmMut.isPending} onClick={() => confirmId !== null && confirmMut.mutate(confirmId)}>
              Xác nhận điều chỉnh
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  );
}

function BomTab() {
  const qc = useQueryClient();
  const prodsQ = useQuery({
    queryKey: ['catalog', 'products', 'bom'],
    queryFn: () => catalogApi.products({ page: 0, size: 100 }),
  });
  const ingQ = useQuery({ queryKey: ['inventory', 'ingredients'], queryFn: () => inventoryApi.ingredients() });
  const [selectedProductId, setSelectedProductId] = useState<number>(0);

  useEffect(() => {
    if (selectedProductId === 0 && prodsQ.data && prodsQ.data.content.length > 0) {
      setSelectedProductId(prodsQ.data.content[0].id);
    }
  }, [prodsQ.data, selectedProductId]);

  const productDetailQ = useQuery({
    queryKey: ['catalog', 'product', selectedProductId],
    queryFn: () => catalogApi.product(selectedProductId),
    enabled: selectedProductId > 0,
  });

  const recipeQ = useQuery({
    queryKey: ['inventory', 'recipe', selectedProductId],
    queryFn: () => inventoryApi.getRecipe(selectedProductId),
    enabled: selectedProductId > 0,
    retry: false,
  });

  const [lines, setLines] = useState<RecipeLine[]>([]);
  const [adjustments, setAdjustments] = useState<RecipeAdjustment[]>([]);

  useEffect(() => {
    if (recipeQ.data) {
      setLines(recipeQ.data.lines);
      setAdjustments(recipeQ.data.optionAdjustments);
    } else if (recipeQ.isError) {
      setLines([]);
      setAdjustments([]);
    }
  }, [recipeQ.data, recipeQ.isError, selectedProductId]);

  const saveMut = useMutation({
    mutationFn: () => inventoryApi.saveRecipe(selectedProductId, { lines, optionAdjustments: adjustments }),
    onSuccess: (saved) => {
      qc.setQueryData(['inventory', 'recipe', selectedProductId], saved);
      toast.success('Đã lưu công thức (BOM)');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const allOptions = useMemo(() => {
    const list: { id: number; label: string }[] = [];
    for (const g of productDetailQ.data?.optionGroups ?? []) {
      for (const o of g.options) {
        list.push({ id: o.id, label: `${g.name}: ${o.name}` });
      }
    }
    return list;
  }, [productDetailQ.data]);

  const ingMap = useMemo(() => {
    const m = new Map<number, Ingredient>();
    for (const i of ingQ.data ?? []) m.set(i.id, i);
    return m;
  }, [ingQ.data]);

  const computedCost = useMemo(() => {
    if (recipeQ.data && lines === recipeQ.data.lines) return recipeQ.data.costPerUnit;
    return lines.reduce((sum, l) => sum + l.quantity * (ingMap.get(l.ingredientId)?.avgCost ?? 0), 0);
  }, [recipeQ.data, lines, ingMap]);

  const basePrice = productDetailQ.data?.basePrice ?? prodsQ.data?.content.find((p) => p.id === selectedProductId)?.basePrice ?? 0;
  const marginPct = basePrice > 0 ? ((basePrice - computedCost) / basePrice) * 100 : null;
  const noRecipeYet = (recipeQ.isError || (recipeQ.data && recipeQ.data.lines.length === 0)) && lines.length === 0;

  return (
    <div className="space-y-4">
      <Card className="p-5 space-y-4">
        <div className="grid sm:grid-cols-2 gap-4 items-end">
          <Field label="Chọn món">
            <Select
              aria-label="Chọn món"
              value={selectedProductId}
              onChange={(e) => setSelectedProductId(Number(e.target.value))}
            >
              {(prodsQ.data?.content ?? []).map((p) => (
                <option key={p.id} value={p.id}>
                  {p.name} ({formatVND(p.basePrice)})
                </option>
              ))}
            </Select>
          </Field>

          <div className="grid grid-cols-2 gap-3 text-sm">
            <div className="rounded-xl bg-cream/70 p-3">
              <p className="text-xs text-roast">Giá vốn công thức</p>
              <p className="text-base font-bold text-espresso tabular-nums">{formatVND(computedCost)}</p>
            </div>
            <div className="rounded-xl bg-cream/70 p-3">
              <p className="text-xs text-roast">Biên so với giá bán</p>
              <p className="text-base font-bold text-sage tabular-nums">
                {marginPct !== null ? `${marginPct.toFixed(1)}%` : '—'}
              </p>
            </div>
          </div>
        </div>

        {noRecipeYet && (
          <div className="rounded-xl bg-amber-50 border border-amber-200 p-3 flex items-center gap-2 text-sm text-amber-900">
            <AlertTriangle className="w-4 h-4 text-amber-600 shrink-0" />
            Món này chưa có công thức (BOM). Hãy thêm nguyên liệu bên dưới để tự động trừ kho khi bán.
          </div>
        )}

        {/* Base recipe lines */}
        <div className="space-y-2">
          <div className="flex items-center justify-between">
            <h3 className="font-semibold text-sm text-espresso">Định lượng cơ bản</h3>
            <Button
              type="button"
              size="sm"
              variant="secondary"
              onClick={() => setLines([...lines, { ingredientId: ingQ.data?.[0]?.id ?? 0, quantity: 1 }])}
            >
              <Plus className="w-4 h-4" />
              Thêm nguyên liệu
            </Button>
          </div>
          {lines.map((l, idx) => (
            <div key={idx} className="grid grid-cols-12 gap-2 items-center">
              <div className="col-span-7">
                <Select
                  aria-label={`Nguyên liệu BOM ${idx + 1}`}
                  value={l.ingredientId}
                  onChange={(e) => {
                    const next = [...lines];
                    next[idx] = { ...l, ingredientId: Number(e.target.value) };
                    setLines(next);
                  }}
                >
                  {(ingQ.data ?? []).map((ing) => (
                    <option key={ing.id} value={ing.id}>{ing.name} ({UNIT_LABEL[ing.unit]})</option>
                  ))}
                </Select>
              </div>
              <div className="col-span-4">
                <Input
                  aria-label={`Định lượng BOM ${idx + 1}`}
                  type="number"
                  min={0.01}
                  step="any"
                  value={l.quantity}
                  onChange={(e) => {
                    const next = [...lines];
                    next[idx] = { ...l, quantity: Number(e.target.value) };
                    setLines(next);
                  }}
                />
              </div>
              <div className="col-span-1 flex justify-end">
                <Button type="button" variant="ghost" size="sm" onClick={() => setLines(lines.filter((_, i) => i !== idx))}>
                  <Trash2 className="w-4 h-4 text-brick" />
                </Button>
              </div>
            </div>
          ))}
        </div>

        {/* Option adjustments (supports negative deltaQuantity) */}
        <div className="space-y-2 pt-3 border-t border-roast/10">
          <div className="flex items-center justify-between">
            <div>
              <h3 className="font-semibold text-sm text-espresso">Điều chỉnh theo tuỳ chọn (Option Adjustments)</h3>
              <p className="text-xs text-roast">Cho phép nhập số âm (VD: ít đường -10g, không sữa -30ml).</p>
            </div>
            <Button
              type="button"
              size="sm"
              variant="secondary"
              onClick={() =>
                setAdjustments([
                  ...adjustments,
                  { optionId: allOptions[0]?.id ?? 0, ingredientId: ingQ.data?.[0]?.id ?? 0, deltaQuantity: 0 },
                ])
              }
            >
              <Plus className="w-4 h-4" />
              Thêm điều chỉnh
            </Button>
          </div>
          {adjustments.map((adj, idx) => (
            <div key={idx} className="grid grid-cols-12 gap-2 items-center">
              <div className="col-span-4">
                {allOptions.length > 0 ? (
                  <Select
                    aria-label={`Tuỳ chọn điều chỉnh ${idx + 1}`}
                    value={adj.optionId}
                    onChange={(e) => {
                      const next = [...adjustments];
                      next[idx] = { ...adj, optionId: Number(e.target.value) };
                      setAdjustments(next);
                    }}
                  >
                    {allOptions.map((o) => (
                      <option key={o.id} value={o.id}>{o.label}</option>
                    ))}
                  </Select>
                ) : (
                  <Input
                    aria-label={`ID tuỳ chọn ${idx + 1}`}
                    type="number"
                    value={adj.optionId}
                    onChange={(e) => {
                      const next = [...adjustments];
                      next[idx] = { ...adj, optionId: Number(e.target.value) };
                      setAdjustments(next);
                    }}
                    placeholder="Option ID"
                  />
                )}
              </div>
              <div className="col-span-4">
                <Select
                  aria-label={`Nguyên liệu điều chỉnh ${idx + 1}`}
                  value={adj.ingredientId}
                  onChange={(e) => {
                    const next = [...adjustments];
                    next[idx] = { ...adj, ingredientId: Number(e.target.value) };
                    setAdjustments(next);
                  }}
                >
                  {(ingQ.data ?? []).map((ing) => (
                    <option key={ing.id} value={ing.id}>{ing.name} ({UNIT_LABEL[ing.unit]})</option>
                  ))}
                </Select>
              </div>
              <div className="col-span-3">
                <Input
                  aria-label={`Chênh lệch định lượng ${idx + 1}`}
                  type="number"
                  step="any"
                  value={adj.deltaQuantity}
                  onChange={(e) => {
                    const next = [...adjustments];
                    next[idx] = { ...adj, deltaQuantity: Number(e.target.value) };
                    setAdjustments(next);
                  }}
                  placeholder="VD: -10 hoặc +20"
                />
              </div>
              <div className="col-span-1 flex justify-end">
                <Button type="button" variant="ghost" size="sm" onClick={() => setAdjustments(adjustments.filter((_, i) => i !== idx))}>
                  <Trash2 className="w-4 h-4 text-brick" />
                </Button>
              </div>
            </div>
          ))}
        </div>

        <div className="flex justify-end pt-2">
          <Button onClick={() => saveMut.mutate()} loading={saveMut.isPending} disabled={selectedProductId <= 0}>
            Lưu công thức
          </Button>
        </div>
      </Card>
    </div>
  );
}

function AlertsTab() {
  const qc = useQueryClient();
  const q = useQuery({
    queryKey: ['inventory', 'alerts', false],
    queryFn: () => inventoryApi.alerts(false),
  });

  const ackMut = useMutation({
    mutationFn: (id: number) => inventoryApi.ackAlert(id),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['inventory', 'alerts'] });
      toast.success('Đã xác nhận cảnh báo');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  if (q.isLoading) return <div className="flex justify-center py-8"><Spinner /></div>;
  if (!q.data || q.data.length === 0) return <Empty title="Không có cảnh báo nào chưa xử lý" />;

  return (
    <div className="space-y-2.5">
      {q.data.map((a) => (
        <Card key={a.id} className="p-4 flex flex-wrap items-center justify-between gap-3">
          <div className="space-y-1">
            <div className="flex items-center gap-2">
              <Badge className={a.type === 'OUT_OF_STOCK' ? 'bg-brick/15 text-brick' : 'bg-amber-100 text-amber-800'}>
                {a.type}
              </Badge>
              <span className="font-semibold text-espresso">{a.ingredientName}</span>
              <span className="text-xs text-roast">{formatDateTime(a.createdAt)}</span>
            </div>
            <p className="text-sm text-roast">{a.message}</p>
          </div>
          <Button size="sm" variant="secondary" loading={ackMut.isPending} onClick={() => ackMut.mutate(a.id)}>
            <Check className="w-4 h-4" />
            Đã xem
          </Button>
        </Card>
      ))}
    </div>
  );
}

function VarianceTab() {
  const today = useMemo(() => todayVn(), []);
  const [from, setFrom] = useState(() => shiftIsoDate(today, -6));
  const [to, setTo] = useState(today);

  const q = useQuery({
    queryKey: ['inventory', 'variance', from, to],
    queryFn: () => inventoryApi.variance(from, to),
    enabled: Boolean(from && to && from <= to),
  });

  return (
    <div className="space-y-4">
      <Card className="p-4 flex flex-wrap items-center gap-3 text-sm">
        <label className="flex items-center gap-1.5">
          <span className="text-roast">Từ ngày</span>
          <Input type="date" value={from} max={to} onChange={(e) => setFrom(e.target.value)} className="w-auto py-1.5" />
        </label>
        <label className="flex items-center gap-1.5">
          <span className="text-roast">Đến ngày</span>
          <Input type="date" value={to} min={from} onChange={(e) => setTo(e.target.value)} className="w-auto py-1.5" />
        </label>
      </Card>

      {q.isLoading ? (
        <div className="flex justify-center py-8"><Spinner /></div>
      ) : !q.data || q.data.length === 0 ? (
        <Empty title="Chưa có dữ liệu hao hụt trong khoảng ngày này" />
      ) : (
        <Card className="overflow-x-auto">
          <table className="w-full text-sm text-left">
            <thead className="bg-roast/5 text-roast text-xs uppercase">
              <tr>
                <th className="p-3">#</th>
                <th className="p-3">Nguyên liệu</th>
                <th className="p-3 text-right">Lý thuyết</th>
                <th className="p-3 text-right">Thực tế</th>
                <th className="p-3 text-right">Chênh lệch</th>
                <th className="p-3 text-right">Giá trị hao hụt</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-roast/10">
              {q.data.map((row, idx) => (
                <tr key={row.ingredientId} className={clsx(idx < 3 && 'bg-brick/10 text-brick font-medium')}>
                  <td className="p-3">{idx + 1}</td>
                  <td className="p-3 font-semibold">{row.name}</td>
                  <td className="p-3 text-right tabular-nums">{row.theoretical}</td>
                  <td className="p-3 text-right tabular-nums">{row.actual}</td>
                  <td className="p-3 text-right tabular-nums">{row.variance}</td>
                  <td className="p-3 text-right tabular-nums">{formatVND(row.varianceValue)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}
    </div>
  );
}

function MovementsTab() {
  const ingQ = useQuery({ queryKey: ['inventory', 'ingredients'], queryFn: () => inventoryApi.ingredients() });
  const [ingredientId, setIngredientId] = useState<string>('');
  const [type, setType] = useState<string>('');
  const [from, setFrom] = useState<string>('');
  const [to, setTo] = useState<string>('');

  const q = useQuery({
    queryKey: ['inventory', 'movements', ingredientId, type, from, to],
    queryFn: () =>
      inventoryApi.movements({
        ingredientId: ingredientId ? Number(ingredientId) : undefined,
        type: type || undefined,
        from: from || undefined,
        to: to || undefined,
        page: 0,
        size: 50,
      }),
  });

  const ingNameMap = useMemo(() => {
    const m = new Map<number, string>();
    for (const i of ingQ.data ?? []) m.set(i.id, i.name);
    return m;
  }, [ingQ.data]);

  return (
    <div className="space-y-4">
      <Card className="p-4 grid grid-cols-1 sm:grid-cols-4 gap-3">
        <Select aria-label="Lọc nguyên liệu" value={ingredientId} onChange={(e) => setIngredientId(e.target.value)}>
          <option value="">Tất cả nguyên liệu</option>
          {(ingQ.data ?? []).map((i) => (
            <option key={i.id} value={i.id}>{i.name}</option>
          ))}
        </Select>
        <Select aria-label="Lọc loại giao dịch" value={type} onChange={(e) => setType(e.target.value)}>
          <option value="">Tất cả loại</option>
          {(Object.keys(MOVEMENT_TYPE_LABEL) as StockMovement['type'][]).map((k) => (
            <option key={k} value={k}>{MOVEMENT_TYPE_LABEL[k]}</option>
          ))}
        </Select>
        <Input type="date" aria-label="Sổ kho từ ngày" value={from} onChange={(e) => setFrom(e.target.value)} />
        <Input type="date" aria-label="Sổ kho đến ngày" value={to} onChange={(e) => setTo(e.target.value)} />
      </Card>

      {q.isLoading ? (
        <div className="flex justify-center py-8"><Spinner /></div>
      ) : !q.data || q.data.content.length === 0 ? (
        <Empty title="Chưa có biến động kho nào" />
      ) : (
        <Card className="overflow-x-auto">
          <table className="w-full text-sm text-left">
            <thead className="bg-roast/5 text-roast text-xs uppercase">
              <tr>
                <th className="p-3">Thời gian</th>
                <th className="p-3">Nguyên liệu</th>
                <th className="p-3">Loại</th>
                <th className="p-3 text-right">Số lượng</th>
                <th className="p-3 text-right">Chi phí</th>
                <th className="p-3">Ghi chú</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-roast/10">
              {q.data.content.map((m) => (
                <tr key={m.id}>
                  <td className="p-3 text-roast">{formatDateTime(m.createdAt)}</td>
                  <td className="p-3 font-medium text-espresso">{ingNameMap.get(m.ingredientId) ?? `#${m.ingredientId}`}</td>
                  <td className="p-3"><Badge>{MOVEMENT_TYPE_LABEL[m.type]}</Badge></td>
                  <td className={clsx('p-3 text-right tabular-nums font-medium', m.quantity < 0 ? 'text-brick' : 'text-sage')}>
                    {m.quantity > 0 ? `+${m.quantity}` : m.quantity}
                  </td>
                  <td className="p-3 text-right tabular-nums">{formatVND(m.cost)}</td>
                  <td className="p-3 text-roast">{m.note ?? (m.orderId ? `Đơn #${m.orderId}` : '—')}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}
    </div>
  );
}
