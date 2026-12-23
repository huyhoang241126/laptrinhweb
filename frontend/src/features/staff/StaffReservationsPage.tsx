import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { CalendarDays, Check, Clock, Phone, UserCheck, Users, UserX, X } from 'lucide-react';
import { toast } from 'sonner';
import { storeApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { formatTime } from '@/lib/format';
import type { DiningTable, Reservation } from '@/types/api';
import { FeatureGate } from '@/components/ui/FeatureGate';
import { Badge, Button, Card, Empty, Field, Input, Modal, Select, Textarea } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';

const RES_STATUS_LABEL: Record<Reservation['status'], string> = {
  PENDING: 'Chờ xác nhận',
  CONFIRMED: 'Đã xác nhận',
  SEATED: 'Đã nhận bàn',
  CANCELLED: 'Đã huỷ',
  NO_SHOW: 'Không đến',
};

const RES_STATUS_COLOR: Record<Reservation['status'], string> = {
  PENDING: 'bg-amber-100 text-amber-800',
  CONFIRMED: 'bg-sky-100 text-sky-800',
  SEATED: 'bg-sage/20 text-sage',
  CANCELLED: 'bg-brick/15 text-brick',
  NO_SHOW: 'bg-roast/15 text-roast',
};

function todayIso(): string {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function StaffReservationsPage() {
  return (
    <FeatureGate feature="reservations" tier={3} title="Quản lý đặt bàn">
      <StaffReservationsContent />
    </FeatureGate>
  );
}

function StaffReservationsContent() {
  const qc = useQueryClient();
  const [date, setDate] = useState(todayIso);
  const [statusFilter, setStatusFilter] = useState<Reservation['status'] | ''>('');

  const [confirmTarget, setConfirmTarget] = useState<Reservation | null>(null);
  const [selectedTableId, setSelectedTableId] = useState<string>('');

  const [cancelTarget, setCancelTarget] = useState<Reservation | null>(null);
  const [cancelReason, setCancelReason] = useState('');

  const resQ = useQuery({
    queryKey: ['staff-reservations', date],
    queryFn: () => storeApi.staffReservations({ date }),
  });

  const tablesQ = useQuery({
    queryKey: ['tables'],
    queryFn: storeApi.tables,
  });

  const tableById = useMemo(() => {
    const m = new Map<number, DiningTable>();
    tablesQ.data?.forEach((t) => m.set(t.id, t));
    return m;
  }, [tablesQ.data]);

  const eligibleTables = useMemo(() => {
    if (!confirmTarget || !tablesQ.data) return [];
    return tablesQ.data.filter(
      (t) => t.status === 'EMPTY' && t.seats >= confirmTarget.partySize && !t.mergedIntoId,
    );
  }, [confirmTarget, tablesQ.data]);

  const invalidate = () => {
    qc.invalidateQueries({ queryKey: ['staff-reservations'] });
    qc.invalidateQueries({ queryKey: ['tables'] });
  };

  const confirmMut = useMutation({
    mutationFn: ({ id, tableId }: { id: number; tableId: number }) =>
      storeApi.confirmReservation(id, tableId),
    onSuccess: () => {
      invalidate();
      setConfirmTarget(null);
      setSelectedTableId('');
      toast.success('Đã xác nhận đặt bàn');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const cancelMut = useMutation({
    mutationFn: ({ id, reason }: { id: number; reason: string }) =>
      storeApi.cancelReservation(id, reason),
    onSuccess: () => {
      invalidate();
      setCancelTarget(null);
      setCancelReason('');
      toast.success('Đã huỷ đặt bàn');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const seatMut = useMutation({
    mutationFn: (r: Reservation) => storeApi.seatReservation(r.id, r.tableId),
    onSuccess: () => {
      invalidate();
      toast.success('Đã nhận bàn cho khách');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const noShowMut = useMutation({
    mutationFn: (id: number) => storeApi.noShowReservation(id),
    onSuccess: () => {
      invalidate();
      toast.success('Đã đánh dấu khách không đến');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-heading font-bold">Quản lý đặt bàn</h1>
        <Button variant="secondary" size="sm" onClick={() => resQ.refetch()}>
          Làm mới
        </Button>
      </div>

      <Card className="p-3 grid sm:grid-cols-2 gap-3">
        <Field label="Ngày đặt bàn">
          <Input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
        </Field>
        <Field label="Trạng thái">
          <Select
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value as Reservation['status'] | '')}
          >
            <option value="">Tất cả trạng thái</option>
            <option value="PENDING">Chờ xác nhận</option>
            <option value="CONFIRMED">Đã xác nhận</option>
            <option value="SEATED">Đã nhận bàn</option>
            <option value="CANCELLED">Đã huỷ</option>
            <option value="NO_SHOW">Không đến</option>
          </Select>
        </Field>
      </Card>

      <QueryBoundary q={resQ}>
        {(list) => {
          const sorted = [...list]
            .filter((r) => !statusFilter || r.status === statusFilter)
            .sort((a, b) => new Date(a.startAt).getTime() - new Date(b.startAt).getTime());

          if (sorted.length === 0) {
            return (
              <Empty
                title="Không có lịch đặt bàn nào"
                hint={`Ngày ${date} chưa có khách đặt bàn khớp bộ lọc.`}
              />
            );
          }

          return (
            <div className="relative pl-6 space-y-4 before:content-[''] before:absolute before:left-2.5 before:top-2 before:bottom-2 before:w-0.5 before:bg-roast/15">
              {sorted.map((r) => {
                const table = r.tableId ? tableById.get(r.tableId) : null;
                return (
                  <div key={r.id} className="relative">
                    <div className="absolute -left-[22px] top-4 w-3.5 h-3.5 rounded-full bg-caramel border-2 border-foam" />
                    <Card className="p-4 flex flex-wrap items-start justify-between gap-4">
                      <div className="space-y-1.5 min-w-0">
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="inline-flex items-center gap-1 font-mono font-bold text-base text-espresso">
                            <Clock className="w-4 h-4 text-caramel" />
                            {formatTime(r.startAt)}
                          </span>
                          <span className="text-xs text-roast">({r.durationMinutes} phút)</span>
                          <Badge className={RES_STATUS_COLOR[r.status]}>{RES_STATUS_LABEL[r.status]}</Badge>
                          <span className="font-mono text-xs text-roast">{r.code}</span>
                        </div>

                        <div className="flex flex-wrap items-center gap-3 text-sm text-espresso">
                          <span className="font-semibold">{r.customerName}</span>
                          <span className="inline-flex items-center gap-1 text-roast">
                            <Phone className="w-3.5 h-3.5" />
                            {r.phone}
                          </span>
                          <span className="inline-flex items-center gap-1 text-roast">
                            <Users className="w-3.5 h-3.5" />
                            {r.partySize} khách
                          </span>
                          {table && (
                            <Badge className="bg-caramel/15 text-roast">
                              <CalendarDays className="w-3 h-3 mr-1" />
                              {table.name} ({table.seats} chỗ)
                            </Badge>
                          )}
                        </div>

                        {r.note && (
                          <p className="text-xs text-roast bg-roast/5 px-2.5 py-1.5 rounded-lg">
                            Ghi chú: {r.note}
                          </p>
                        )}
                      </div>

                      <div className="flex flex-wrap gap-2 shrink-0">
                        {r.status === 'PENDING' && (
                          <>
                            <Button
                              size="sm"
                              onClick={() => {
                                setConfirmTarget(r);
                                setSelectedTableId('');
                              }}
                            >
                              <Check className="w-4 h-4" />
                              Xác nhận
                            </Button>
                            <Button
                              size="sm"
                              variant="danger"
                              onClick={() => {
                                setCancelTarget(r);
                                setCancelReason('');
                              }}
                            >
                              <X className="w-4 h-4" />
                              Huỷ
                            </Button>
                          </>
                        )}
                        {r.status === 'CONFIRMED' && (
                          <>
                            <Button
                              size="sm"
                              loading={seatMut.isPending}
                              onClick={() => seatMut.mutate(r)}
                            >
                              <UserCheck className="w-4 h-4" />
                              Khách đến
                            </Button>
                            <Button
                              size="sm"
                              variant="danger"
                              loading={noShowMut.isPending}
                              onClick={() => noShowMut.mutate(r.id)}
                            >
                              <UserX className="w-4 h-4" />
                              Không đến
                            </Button>
                          </>
                        )}
                      </div>
                    </Card>
                  </div>
                );
              })}
            </div>
          );
        }}
      </QueryBoundary>

      {/* Confirm & assign table modal */}
      <Modal
        open={confirmTarget !== null}
        onClose={() => setConfirmTarget(null)}
        title={`Xác nhận đặt bàn — ${confirmTarget?.customerName ?? ''}`}
      >
        {confirmTarget && (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              if (!selectedTableId) return;
              confirmMut.mutate({ id: confirmTarget.id, tableId: Number(selectedTableId) });
            }}
            className="space-y-4"
          >
            <div className="rounded-xl bg-roast/5 p-3 text-sm space-y-1">
              <div>
                Khách: <b>{confirmTarget.customerName}</b> ({confirmTarget.partySize} khách)
              </div>
              <div className="text-xs text-roast">
                Giờ đến: {formatTime(confirmTarget.startAt)} · Thời lượng {confirmTarget.durationMinutes} phút
              </div>
            </div>

            {eligibleTables.length === 0 ? (
              <div role="alert" className="rounded-xl bg-brick/10 text-brick p-3 text-sm">
                Hiện không có bàn trống nào có sức chứa từ {confirmTarget.partySize} chỗ trở lên.
              </div>
            ) : (
              <Field label={`Chọn bàn trống (≥ ${confirmTarget.partySize} chỗ)`}>
                <Select
                  value={selectedTableId}
                  onChange={(e) => setSelectedTableId(e.target.value)}
                  required
                >
                  <option value="">-- Chọn bàn --</option>
                  {eligibleTables.map((t) => (
                    <option key={t.id} value={t.id}>
                      {t.name} — {t.zone} ({t.seats} chỗ)
                    </option>
                  ))}
                </Select>
              </Field>
            )}

            <div className="flex justify-end gap-2">
              <Button type="button" variant="secondary" onClick={() => setConfirmTarget(null)}>
                Đóng
              </Button>
              <Button
                type="submit"
                disabled={!selectedTableId || eligibleTables.length === 0}
                loading={confirmMut.isPending}
              >
                Xác nhận gán bàn
              </Button>
            </div>
          </form>
        )}
      </Modal>

      {/* Cancel modal */}
      <Modal
        open={cancelTarget !== null}
        onClose={() => setCancelTarget(null)}
        title={`Huỷ đặt bàn — ${cancelTarget?.code ?? ''}`}
      >
        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (!cancelTarget || !cancelReason.trim()) return;
            cancelMut.mutate({ id: cancelTarget.id, reason: cancelReason.trim() });
          }}
          className="space-y-4"
        >
          <Field label="Lý do huỷ đặt bàn">
            <Textarea
              rows={3}
              value={cancelReason}
              onChange={(e) => setCancelReason(e.target.value)}
              placeholder="vd: Khách báo đổi kế hoạch / hết bàn…"
              required
            />
          </Field>
          <div className="flex justify-end gap-2">
            <Button type="button" variant="secondary" onClick={() => setCancelTarget(null)}>
              Đóng
            </Button>
            <Button
              type="submit"
              variant="danger"
              disabled={!cancelReason.trim()}
              loading={cancelMut.isPending}
            >
              Xác nhận huỷ
            </Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
