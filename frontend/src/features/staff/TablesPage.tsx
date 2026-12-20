import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowRightLeft, BellRing, Combine, DoorOpen, Split, Users } from 'lucide-react';
import { toast } from 'sonner';
import { storeApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { usePerm } from '@/auth/guards';
import { formatVND } from '@/lib/format';
import { TABLE_STATUS_COLOR, TABLE_STATUS_LABEL } from '@/lib/labels';
import type { DiningTable } from '@/types/api';
import { Badge, Button, Field, Modal, Select } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';

export function TablesPage() {
  const qc = useQueryClient();
  const canManage = usePerm('TABLE_MANAGE');
  const [selected, setSelected] = useState<DiningTable | null>(null);
  const [moveTargetId, setMoveTargetId] = useState<number | ''>('');
  const [mergeIds, setMergeIds] = useState<number[]>([]);

  const q = useQuery({ queryKey: ['tables'], queryFn: storeApi.tables });

  const grouped = useMemo(() => {
    const map = new Map<string, DiningTable[]>();
    for (const t of q.data ?? []) {
      const arr = map.get(t.zone) ?? [];
      arr.push(t);
      map.set(t.zone, arr);
    }
    return Array.from(map.entries());
  }, [q.data]);

  const onDone = (msg: string) => {
    qc.invalidateQueries({ queryKey: ['tables'] });
    toast.success(msg);
    setSelected(null);
    setMoveTargetId('');
    setMergeIds([]);
  };

  const seatMut = useMutation({ mutationFn: storeApi.seat, onSuccess: () => onDone('Đã xếp khách vào bàn'), onError: (e) => toast.error(errMsg(e)) });
  const reqBillMut = useMutation({ mutationFn: storeApi.requestBill, onSuccess: () => onDone('Đã chuyển chờ thanh toán'), onError: (e) => toast.error(errMsg(e)) });
  const releaseMut = useMutation({ mutationFn: storeApi.release, onSuccess: () => onDone('Đã trả bàn trống'), onError: (e) => toast.error(errMsg(e)) });
  const moveMut = useMutation({
    mutationFn: ({ id, to }: { id: number; to: number }) => storeApi.move(id, to),
    onSuccess: () => onDone('Đã chuyển bàn thành công'),
    onError: (e) => toast.error(errMsg(e)),
  });
  const mergeMut = useMutation({
    mutationFn: ({ id, ids }: { id: number; ids: number[] }) => storeApi.merge(id, ids),
    onSuccess: () => onDone('Đã gộp bàn'),
    onError: (e) => toast.error(errMsg(e)),
  });
  const unmergeMut = useMutation({ mutationFn: storeApi.unmerge, onSuccess: () => onDone('Đã tách bàn'), onError: (e) => toast.error(errMsg(e)) });

  const emptyTables = (q.data ?? []).filter((t) => t.status === 'EMPTY' && !t.mergedIntoId && t.id !== selected?.id);
  const mergeCandidates = (q.data ?? []).filter((t) => t.id !== selected?.id && !t.mergedIntoId);

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-heading font-bold">Sơ đồ bàn</h1>
          <div className="flex flex-wrap gap-2 mt-1 text-xs">
            {(['EMPTY', 'OCCUPIED', 'AWAITING_PAYMENT', 'RESERVED'] as const).map((s) => (
              <Badge key={s} className={TABLE_STATUS_COLOR[s]}>{TABLE_STATUS_LABEL[s]}</Badge>
            ))}
          </div>
        </div>
        <Button variant="secondary" size="sm" onClick={() => q.refetch()}>Làm mới</Button>
      </div>

      <QueryBoundary q={q}>
        {() => (
          <div className="space-y-6">
            {grouped.map(([zone, tables]) => (
              <section key={zone} className="space-y-3">
                <h2 className="font-heading font-semibold text-lg text-roast">{zone}</h2>
                <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-3">
                  {tables.map((t) => (
                    <button
                      key={t.id}
                      type="button"
                      onClick={() => {
                        setSelected(t);
                        setMoveTargetId('');
                        setMergeIds([]);
                      }}
                      className={`text-left rounded-2xl border-2 p-4 transition-all hover:shadow-md ${TABLE_STATUS_COLOR[t.status]}`}
                    >
                      <div className="flex items-start justify-between gap-1">
                        <span className="font-heading font-bold text-lg text-espresso">{t.name}</span>
                        <span className="text-xs inline-flex items-center gap-0.5 text-roast">
                          <Users className="w-3.5 h-3.5" />{t.seats}
                        </span>
                      </div>
                      <div className="text-xs font-medium mt-1">{TABLE_STATUS_LABEL[t.status]}</div>
                      {t.mergedIntoId && <div className="text-[11px] text-roast mt-1">Gộp vào bàn #{t.mergedIntoId}</div>}
                      {t.mergedWithIds.length > 0 && <div className="text-[11px] text-roast mt-1">Gộp cùng: {t.mergedWithIds.length} bàn</div>}
                      {t.amountDue > 0 && (
                        <div className="mt-2 pt-2 border-t border-current/15 font-bold text-sm text-espresso tabular-nums">
                          Cần thu: {formatVND(t.amountDue)}
                        </div>
                      )}
                    </button>
                  ))}
                </div>
              </section>
            ))}
          </div>
        )}
      </QueryBoundary>

      <Modal open={!!selected} onClose={() => setSelected(null)} title={selected ? `${selected.name} (${selected.zone})` : ''}>
        {selected && (
          <div className="space-y-4 text-sm">
            <div className="flex items-center justify-between">
              <Badge className={TABLE_STATUS_COLOR[selected.status]}>{TABLE_STATUS_LABEL[selected.status]}</Badge>
              <span className="text-roast">{selected.seats} chỗ · {selected.openOrderIds.length} đơn mở</span>
            </div>

            {selected.amountDue > 0 && (
              <div className="rounded-xl bg-brick/10 text-brick px-3 py-2 font-semibold tabular-nums">
                Còn cần thu: {formatVND(selected.amountDue)}
              </div>
            )}

            {!canManage ? (
              <p className="text-xs text-roast">Bạn chỉ có quyền xem sơ đồ bàn.</p>
            ) : (
              <div className="space-y-4">
                <div className="flex flex-wrap gap-2">
                  {selected.status === 'EMPTY' && (
                    <Button size="sm" loading={seatMut.isPending} onClick={() => seatMut.mutate(selected.id)}>
                      <Users className="w-4 h-4" />Xếp khách (Seat)
                    </Button>
                  )}
                  {selected.status === 'OCCUPIED' && (
                    <Button size="sm" variant="secondary" loading={reqBillMut.isPending} onClick={() => reqBillMut.mutate(selected.id)}>
                      <BellRing className="w-4 h-4" />Yêu cầu tính tiền
                    </Button>
                  )}
                  {selected.status !== 'EMPTY' && (
                    <Button size="sm" variant="danger" loading={releaseMut.isPending} onClick={() => releaseMut.mutate(selected.id)}>
                      <DoorOpen className="w-4 h-4" />Trả bàn (Release)
                    </Button>
                  )}
                  {(selected.mergedWithIds.length > 0 || selected.mergedIntoId) && (
                    <Button size="sm" variant="secondary" loading={unmergeMut.isPending} onClick={() => unmergeMut.mutate(selected.id)}>
                      <Split className="w-4 h-4" />Tách bàn (Unmerge)
                    </Button>
                  )}
                </div>

                {/* Move table */}
                {selected.status !== 'EMPTY' && !selected.mergedIntoId && (
                  <div className="pt-3 border-t border-roast/10 space-y-2">
                    <Field label="Chuyển bàn sang bàn trống">
                      <div className="flex gap-2">
                        <Select value={moveTargetId} onChange={(e) => setMoveTargetId(e.target.value ? Number(e.target.value) : '')}>
                          <option value="">-- Chọn bàn đích --</option>
                          {emptyTables.map((t) => (
                            <option key={t.id} value={t.id}>{t.name} ({t.zone})</option>
                          ))}
                        </Select>
                        <Button
                          size="sm"
                          disabled={!moveTargetId}
                          loading={moveMut.isPending}
                          onClick={() => moveTargetId && moveMut.mutate({ id: selected.id, to: Number(moveTargetId) })}
                        >
                          <ArrowRightLeft className="w-4 h-4" />Chuyển
                        </Button>
                      </div>
                    </Field>
                  </div>
                )}

                {/* Merge tables */}
                {!selected.mergedIntoId && mergeCandidates.length > 0 && (
                  <div className="pt-3 border-t border-roast/10 space-y-2">
                    <span className="text-sm font-medium text-roast block">Gộp thêm bàn khác vào {selected.name}</span>
                    <div className="flex flex-wrap gap-1.5">
                      {mergeCandidates.map((t) => {
                        const checked = mergeIds.includes(t.id);
                        return (
                          <button
                            key={t.id}
                            type="button"
                            onClick={() => setMergeIds((cur) => (checked ? cur.filter((x) => x !== t.id) : [...cur, t.id]))}
                            className={`px-2.5 py-1 rounded-lg text-xs border ${checked ? 'bg-espresso text-foam border-espresso' : 'bg-white border-roast/20'}`}
                          >
                            {t.name}
                          </button>
                        );
                      })}
                    </div>
                    <Button
                      size="sm"
                      variant="secondary"
                      disabled={mergeIds.length === 0}
                      loading={mergeMut.isPending}
                      onClick={() => mergeMut.mutate({ id: selected.id, ids: mergeIds })}
                    >
                      <Combine className="w-4 h-4" />Gộp {mergeIds.length > 0 ? `${mergeIds.length} bàn` : ''}
                    </Button>
                  </div>
                )}
              </div>
            )}
          </div>
        )}
      </Modal>
    </div>
  );
}

