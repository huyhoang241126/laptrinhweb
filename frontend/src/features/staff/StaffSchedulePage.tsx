import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  ArrowLeftRight,
  ChevronLeft,
  ChevronRight,
  Clock,
  LogIn,
  LogOut,
  Plus,
  Trash2,
  Wallet,
} from 'lucide-react';
import { toast } from 'sonner';
import { hrApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { usePerm } from '@/auth/guards';
import { useAuthStore } from '@/store/authStore';
import { formatTime, formatVND } from '@/lib/format';
import { ROLE_LABEL } from '@/lib/labels';
import type { Role, ScheduleSlot } from '@/types/api';
import { FeatureGate } from '@/components/ui/FeatureGate';
import { Badge, Button, Card, Empty, Field, Input, Modal, Select, Textarea } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';

const DAY_LABELS = ['Thứ 2', 'Thứ 3', 'Thứ 4', 'Thứ 5', 'Thứ 6', 'Thứ 7', 'Chủ Nhật'];
const STAFF_POSITIONS: Role[] = ['BARISTA', 'CASHIER', 'WAITER', 'SHIFT_MANAGER', 'OWNER'];

const POSITION_COLORS: Record<Role, string> = {
  BARISTA: 'bg-caramel/15 border-caramel/40 text-espresso',
  CASHIER: 'bg-sky-100 border-sky-300 text-sky-900',
  WAITER: 'bg-sage/20 border-sage/40 text-espresso',
  SHIFT_MANAGER: 'bg-indigo-100 border-indigo-300 text-indigo-900',
  OWNER: 'bg-amber-100 border-amber-300 text-amber-900',
  CUSTOMER: 'bg-roast/10 border-roast/20 text-roast',
  GUEST: 'bg-roast/10 border-roast/20 text-roast',
};

function toIsoDate(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

function getMonday(base: Date): Date {
  const d = new Date(base.getFullYear(), base.getMonth(), base.getDate());
  const dow = d.getDay(); // 0=Sun, 1=Mon
  const diff = dow === 0 ? -6 : 1 - dow;
  d.setDate(d.getDate() + diff);
  return d;
}

function addDays(d: Date, n: number): Date {
  const r = new Date(d.getFullYear(), d.getMonth(), d.getDate());
  r.setDate(r.getDate() + n);
  return r;
}

function formatDuration(minutes: number): string {
  const safe = Math.max(0, Math.round(minutes));
  const h = Math.floor(safe / 60);
  const m = safe % 60;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
}

function currentMonthStr(): string {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`;
}

export function StaffSchedulePage() {
  return (
    <FeatureGate feature="hr" tier={3} title="Lịch làm & Chấm công">
      <StaffScheduleContent />
    </FeatureGate>
  );
}

function StaffScheduleContent() {
  const qc = useQueryClient();
  const me = useAuthStore((s) => s.user);
  const canManageSchedule = usePerm('SCHEDULE_MANAGE');

  const today = useMemo(() => toIsoDate(new Date()), []);
  const [weekStart, setWeekStart] = useState<Date>(() => getMonday(new Date()));
  const weekDays = useMemo(() => Array.from({ length: 7 }, (_, i) => addDays(weekStart, i)), [weekStart]);
  const weekFrom = toIsoDate(weekDays[0]);
  const weekTo = toIsoDate(weekDays[6]);

  const [attendanceError, setAttendanceError] = useState<string | null>(null);

  // Schedule create/edit modal state
  const [slotModalOpen, setSlotModalOpen] = useState(false);
  const [editingSlot, setEditingSlot] = useState<ScheduleSlot | null>(null);
  const [slotUserId, setSlotUserId] = useState<string>('');
  const [slotDate, setSlotDate] = useState<string>(today);
  const [slotStart, setSlotStart] = useState('07:00');
  const [slotEnd, setSlotEnd] = useState('15:00');
  const [slotPosition, setSlotPosition] = useState<Role>('BARISTA');
  const [slotError, setSlotError] = useState<string | null>(null);

  // Swap modal state
  const [swapSlot, setSwapSlot] = useState<ScheduleSlot | null>(null);
  const [swapToUserId, setSwapToUserId] = useState<string>('');
  const [swapReason, setSwapReason] = useState('');

  // Payroll month
  const [payrollMonth, setPayrollMonth] = useState(currentMonthStr);

  const scheduleQ = useQuery({
    queryKey: ['hr', 'schedule', weekFrom, weekTo],
    queryFn: () => hrApi.schedule({ from: weekFrom, to: weekTo }),
  });

  const staffQ = useQuery({
    queryKey: ['hr', 'staff'],
    queryFn: hrApi.staff,
    enabled: canManageSchedule || swapSlot !== null,
  });

  const attendanceQ = useQuery({
    queryKey: ['hr', 'attendance', today],
    queryFn: () => hrApi.attendance({ from: today, to: today }),
  });

  const swapsQ = useQuery({
    queryKey: ['hr', 'swap-requests'],
    queryFn: () => hrApi.swapRequests(),
  });

  const payrollQ = useQuery({
    queryKey: ['hr', 'payroll', 'mine', payrollMonth],
    queryFn: () => hrApi.myPayroll(payrollMonth),
  });

  const todayRecord = useMemo(() => {
    const list = attendanceQ.data ?? [];
    if (!me) return list[0] ?? null;
    return list.find((a) => a.userId === me.id && a.date === today) ?? list[0] ?? null;
  }, [attendanceQ.data, me, today]);

  const checkInMut = useMutation({
    mutationFn: hrApi.checkIn,
    onSuccess: () => {
      setAttendanceError(null);
      qc.invalidateQueries({ queryKey: ['hr', 'attendance'] });
      toast.success('Đã chấm công vào');
    },
    onError: (e) => {
      const msg = errMsg(e);
      setAttendanceError(msg);
      toast.error(msg);
    },
  });

  const checkOutMut = useMutation({
    mutationFn: hrApi.checkOut,
    onSuccess: () => {
      setAttendanceError(null);
      qc.invalidateQueries({ queryKey: ['hr', 'attendance'] });
      toast.success('Đã chấm công ra');
    },
    onError: (e) => {
      const msg = errMsg(e);
      setAttendanceError(msg);
      toast.error(msg);
    },
  });

  const saveSlotMut = useMutation({
    mutationFn: () => {
      if (editingSlot) {
        return hrApi.updateSchedule(editingSlot.id, {
          date: slotDate,
          start: slotStart,
          end: slotEnd,
          position: slotPosition,
        });
      }
      return hrApi.createSchedule({
        userId: Number(slotUserId),
        date: slotDate,
        start: slotStart,
        end: slotEnd,
        position: slotPosition,
      });
    },
    onSuccess: () => {
      setSlotModalOpen(false);
      setSlotError(null);
      qc.invalidateQueries({ queryKey: ['hr', 'schedule'] });
      toast.success(editingSlot ? 'Đã cập nhật ca làm' : 'Đã thêm ca làm');
    },
    onError: (e) => {
      const msg = errMsg(e);
      setSlotError(msg);
      toast.error(msg);
    },
  });

  const deleteSlotMut = useMutation({
    mutationFn: (id: number) => hrApi.deleteSchedule(id),
    onSuccess: () => {
      setSlotModalOpen(false);
      qc.invalidateQueries({ queryKey: ['hr', 'schedule'] });
      toast.success('Đã xoá ca làm');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const createSwapMut = useMutation({
    mutationFn: () =>
      hrApi.createSwap({
        slotId: swapSlot!.id,
        toUserId: swapToUserId ? Number(swapToUserId) : null,
        reason: swapReason.trim(),
      }),
    onSuccess: () => {
      setSwapSlot(null);
      setSwapToUserId('');
      setSwapReason('');
      qc.invalidateQueries({ queryKey: ['hr', 'swap-requests'] });
      toast.success('Đã gửi yêu cầu đổi ca');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const respondSwapMut = useMutation({
    mutationFn: ({ id, accept }: { id: number; accept: boolean }) => hrApi.respondSwap(id, accept),
    onSuccess: (_, vars) => {
      qc.invalidateQueries({ queryKey: ['hr', 'swap-requests'] });
      toast.success(vars.accept ? 'Đã đồng ý đổi ca' : 'Đã từ chối yêu cầu đổi ca');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const decideSwapMut = useMutation({
    mutationFn: ({ id, approve }: { id: number; approve: boolean }) => hrApi.decideSwap(id, approve),
    onSuccess: (_, vars) => {
      qc.invalidateQueries({ queryKey: ['hr', 'swap-requests'] });
      qc.invalidateQueries({ queryKey: ['hr', 'schedule'] });
      toast.success(vars.approve ? 'Đã duyệt đổi ca' : 'Đã từ chối đổi ca');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const openCreateSlot = (dateStr?: string) => {
    setEditingSlot(null);
    setSlotUserId(staffQ.data?.[0] ? String(staffQ.data[0].userId) : '');
    setSlotDate(dateStr ?? weekFrom);
    setSlotStart('07:00');
    setSlotEnd('15:00');
    setSlotPosition('BARISTA');
    setSlotError(null);
    setSlotModalOpen(true);
  };

  const openEditSlot = (slot: ScheduleSlot) => {
    setEditingSlot(slot);
    setSlotUserId(String(slot.userId));
    setSlotDate(slot.date);
    setSlotStart(slot.start);
    setSlotEnd(slot.end);
    setSlotPosition(slot.position);
    setSlotError(null);
    setSlotModalOpen(true);
  };

  const swapsForMe = useMemo(
    () => (swapsQ.data ?? []).filter((s) => me && s.toUserId === me.id && s.status === 'PENDING'),
    [swapsQ.data, me],
  );

  const swapsPendingApproval = useMemo(
    () => (swapsQ.data ?? []).filter((s) => s.status === 'ACCEPTED' || (s.toUserId === null && s.status === 'PENDING')),
    [swapsQ.data],
  );

  const visibleSlots = useMemo(() => {
    const list = (scheduleQ.data ?? []).filter((s) => s.status !== 'CANCELLED');
    if (canManageSchedule || !me) return list;
    return list.filter((s) => s.userId === me.id);
  }, [scheduleQ.data, canManageSchedule, me]);

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-heading font-bold">Lịch làm & Chấm công</h1>
        {canManageSchedule && (
          <Button onClick={() => openCreateSlot()}>
            <Plus className="w-4 h-4" />
            Thêm ca làm
          </Button>
        )}
      </div>

      {/* Attendance today */}
      <Card className="p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="font-heading text-lg font-semibold flex items-center gap-2">
              <Clock className="w-5 h-5 text-caramel" />
              Chấm công hôm nay ({today})
            </h2>
            {todayRecord ? (
              <div className="flex flex-wrap items-center gap-3 text-sm text-roast mt-1">
                <span>Vào: <b className="text-espresso">{formatTime(todayRecord.checkIn)}</b></span>
                <span>Ra: <b className="text-espresso">{formatTime(todayRecord.checkOut)}</b></span>
                <span>
                  Giờ làm: <b className="text-caramel font-mono">{formatDuration(todayRecord.workedMinutes)}</b>
                </span>
                {todayRecord.late && <Badge className="bg-brick/15 text-brick">Đi muộn</Badge>}
              </div>
            ) : (
              <p className="text-sm text-roast mt-1">Bạn chưa chấm công hôm nay.</p>
            )}
          </div>

          <div className="flex flex-wrap gap-3">
            <Button
              size="lg"
              loading={checkInMut.isPending}
              onClick={() => checkInMut.mutate()}
            >
              <LogIn className="w-5 h-5" />
              Chấm công vào
            </Button>
            <Button
              size="lg"
              variant="secondary"
              loading={checkOutMut.isPending}
              onClick={() => checkOutMut.mutate()}
            >
              <LogOut className="w-5 h-5" />
              Chấm công ra
            </Button>
          </div>
        </div>

        {attendanceError && (
          <div role="alert" className="rounded-xl bg-brick/10 border border-brick/20 px-3 py-2 text-sm text-brick">
            {attendanceError}
          </div>
        )}
      </Card>

      {/* Weekly schedule grid */}
      <Card className="p-4 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="font-heading text-lg font-semibold">
            Lịch tuần ({weekFrom} → {weekTo})
          </h2>
          <div className="flex items-center gap-1.5">
            <Button
              variant="secondary"
              size="sm"
              onClick={() => setWeekStart((d) => addDays(d, -7))}
            >
              <ChevronLeft className="w-4 h-4" />
              Tuần trước
            </Button>
            <Button
              variant="secondary"
              size="sm"
              onClick={() => setWeekStart(getMonday(new Date()))}
            >
              Tuần này
            </Button>
            <Button
              variant="secondary"
              size="sm"
              onClick={() => setWeekStart((d) => addDays(d, 7))}
            >
              Tuần sau
              <ChevronRight className="w-4 h-4" />
            </Button>
          </div>
        </div>

        <QueryBoundary q={scheduleQ}>
          {() => (
            <div className="grid grid-cols-1 md:grid-cols-7 gap-2.5">
              {weekDays.map((day, idx) => {
                const iso = toIsoDate(day);
                const daySlots = visibleSlots
                  .filter((s) => s.date === iso)
                  .sort((a, b) => a.start.localeCompare(b.start));
                const isToday = iso === today;

                return (
                  <div
                    key={iso}
                    className={`rounded-xl border p-2.5 min-h-[140px] flex flex-col gap-2 ${
                      isToday ? 'border-caramel bg-caramel/5' : 'border-roast/10 bg-white'
                    }`}
                  >
                    <div className="flex items-center justify-between border-b border-roast/10 pb-1.5">
                      <div>
                        <div className="text-xs font-bold text-espresso">{DAY_LABELS[idx]}</div>
                        <div className="text-[11px] text-roast">{iso.slice(5)}</div>
                      </div>
                      {canManageSchedule && (
                        <button
                          type="button"
                          title="Thêm ca ngày này"
                          onClick={() => openCreateSlot(iso)}
                          className="p-1 rounded-lg hover:bg-roast/10 text-roast"
                        >
                          <Plus className="w-3.5 h-3.5" />
                        </button>
                      )}
                    </div>

                    {daySlots.length === 0 ? (
                      <div className="text-xs text-roast/50 text-center my-auto py-2">Trống</div>
                    ) : (
                      <div className="space-y-1.5">
                        {daySlots.map((slot) => (
                          <div
                            key={slot.id}
                            className={`rounded-lg border p-2 text-xs space-y-1 ${POSITION_COLORS[slot.position]}`}
                          >
                            <div className="font-mono font-bold">
                              {slot.start}–{slot.end}
                            </div>
                            <div className="font-medium truncate">{slot.userName}</div>
                            <div className="text-[11px] opacity-80">{ROLE_LABEL[slot.position]}</div>
                            <div className="flex flex-wrap gap-1 pt-1">
                              {canManageSchedule && (
                                <button
                                  type="button"
                                  onClick={() => openEditSlot(slot)}
                                  className="underline text-[11px] font-medium"
                                >
                                  Sửa
                                </button>
                              )}
                              {me && slot.userId === me.id && (
                                <button
                                  type="button"
                                  onClick={() => {
                                    setSwapSlot(slot);
                                    setSwapToUserId('');
                                    setSwapReason('');
                                  }}
                                  className="underline text-[11px] font-medium ml-auto"
                                >
                                  Xin đổi ca
                                </button>
                              )}
                            </div>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </QueryBoundary>
      </Card>

      {/* Swap requests */}
      <div className="grid lg:grid-cols-2 gap-4">
        <Card className="p-4 space-y-3">
          <h2 className="font-heading text-lg font-semibold flex items-center gap-2">
            <ArrowLeftRight className="w-5 h-5 text-caramel" />
            Yêu cầu đổi ca gửi cho tôi
          </h2>
          {swapsForMe.length === 0 ? (
            <Empty title="Không có yêu cầu đổi ca nào gửi cho bạn" />
          ) : (
            <div className="space-y-2.5">
              {swapsForMe.map((sw) => (
                <div key={sw.id} className="rounded-xl border border-roast/10 bg-white p-3 space-y-2 text-sm">
                  <div className="font-medium text-espresso">
                    {sw.slot.userName} muốn đổi ca ngày {sw.slot.date} ({sw.slot.start}–{sw.slot.end})
                  </div>
                  <div className="text-xs text-roast">Lý do: {sw.reason}</div>
                  <div className="flex gap-2">
                    <Button
                      size="sm"
                      loading={respondSwapMut.isPending}
                      onClick={() => respondSwapMut.mutate({ id: sw.id, accept: true })}
                    >
                      Đồng ý
                    </Button>
                    <Button
                      size="sm"
                      variant="danger"
                      loading={respondSwapMut.isPending}
                      onClick={() => respondSwapMut.mutate({ id: sw.id, accept: false })}
                    >
                      Từ chối
                    </Button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </Card>

        {canManageSchedule && (
          <Card className="p-4 space-y-3">
            <h2 className="font-heading text-lg font-semibold">Yêu cầu đổi ca chờ duyệt</h2>
            {swapsPendingApproval.length === 0 ? (
              <Empty title="Không có yêu cầu đổi ca nào chờ duyệt" />
            ) : (
              <div className="space-y-2.5">
                {swapsPendingApproval.map((sw) => (
                  <div key={sw.id} className="rounded-xl border border-roast/10 bg-white p-3 space-y-2 text-sm">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-medium text-espresso">
                        {sw.slot.userName} · {sw.slot.date} ({sw.slot.start}–{sw.slot.end})
                      </span>
                      <Badge className="bg-amber-100 text-amber-800">{sw.status}</Badge>
                    </div>
                    <div className="text-xs text-roast">Lý do: {sw.reason}</div>
                    <div className="flex gap-2">
                      <Button
                        size="sm"
                        loading={decideSwapMut.isPending}
                        onClick={() => decideSwapMut.mutate({ id: sw.id, approve: true })}
                      >
                        Duyệt
                      </Button>
                      <Button
                        size="sm"
                        variant="danger"
                        loading={decideSwapMut.isPending}
                        onClick={() => decideSwapMut.mutate({ id: sw.id, approve: false })}
                      >
                        Từ chối
                      </Button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </Card>
        )}
      </div>

      {/* My Monthly Payroll */}
      <Card className="p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="font-heading text-lg font-semibold flex items-center gap-2">
            <Wallet className="w-5 h-5 text-caramel" />
            Phiếu lương tháng của tôi
          </h2>
          <Input
            type="month"
            aria-label="Chọn tháng phiếu lương"
            value={payrollMonth}
            onChange={(e) => setPayrollMonth(e.target.value)}
            className="w-44"
          />
        </div>

        <QueryBoundary q={payrollQ}>
          {(p) => (
            <div className="space-y-3">
              <div className="flex items-center justify-between">
                <span className="text-sm text-roast">
                  Nhân viên: <b className="text-espresso">{p.name}</b> · Tháng {p.month}
                </span>
                <Badge className={p.finalized ? 'bg-sage/20 text-sage' : 'bg-amber-100 text-amber-800'}>
                  {p.finalized ? 'Đã chốt' : 'Tạm tính'}
                </Badge>
              </div>
              <div className="grid grid-cols-2 sm:grid-cols-5 gap-3 text-sm">
                <div className="rounded-xl bg-white border border-roast/10 p-3">
                  <div className="text-xs text-roast">Giờ chuẩn</div>
                  <div className="font-mono font-bold mt-0.5">{formatDuration(p.regularMinutes)}</div>
                </div>
                <div className="rounded-xl bg-white border border-roast/10 p-3">
                  <div className="text-xs text-roast">Giờ tăng ca</div>
                  <div className="font-mono font-bold mt-0.5">{formatDuration(p.overtimeMinutes)}</div>
                </div>
                <div className="rounded-xl bg-white border border-roast/10 p-3">
                  <div className="text-xs text-roast">Lương giờ</div>
                  <div className="font-bold tabular-nums mt-0.5">{formatVND(p.hourlyRate)}</div>
                </div>
                <div className="rounded-xl bg-white border border-roast/10 p-3">
                  <div className="text-xs text-roast">Tổng (Gross)</div>
                  <div className="font-bold tabular-nums mt-0.5">{formatVND(p.gross)}</div>
                </div>
                <div className="rounded-xl bg-caramel/10 border border-caramel/30 p-3">
                  <div className="text-xs text-roast">Thực nhận (Net)</div>
                  <div className="font-heading font-bold text-caramel tabular-nums mt-0.5">{formatVND(p.net)}</div>
                </div>
              </div>
            </div>
          )}
        </QueryBoundary>
      </Card>

      {/* Create / Edit schedule slot modal */}
      <Modal
        open={slotModalOpen}
        onClose={() => setSlotModalOpen(false)}
        title={editingSlot ? 'Sửa ca làm việc' : 'Thêm ca làm việc'}
      >
        <form
          onSubmit={(e) => {
            e.preventDefault();
            setSlotError(null);
            saveSlotMut.mutate();
          }}
          className="space-y-4"
        >
          {!editingSlot && (
            <Field label="Nhân viên">
              <Select
                aria-label="Chọn nhân viên"
                value={slotUserId}
                onChange={(e) => setSlotUserId(e.target.value)}
                required
              >
                <option value="">-- Chọn nhân viên --</option>
                {(staffQ.data ?? []).map((st) => (
                  <option key={st.userId} value={st.userId}>
                    {st.fullName} ({ROLE_LABEL[st.role]})
                  </option>
                ))}
              </Select>
            </Field>
          )}

          <Field label="Ngày làm">
            <Input type="date" value={slotDate} onChange={(e) => setSlotDate(e.target.value)} required />
          </Field>

          <div className="grid grid-cols-2 gap-3">
            <Field label="Giờ bắt đầu">
              <Input type="time" value={slotStart} onChange={(e) => setSlotStart(e.target.value)} required />
            </Field>
            <Field label="Giờ kết thúc">
              <Input type="time" value={slotEnd} onChange={(e) => setSlotEnd(e.target.value)} required />
            </Field>
          </div>

          <Field label="Vị trí">
            <Select value={slotPosition} onChange={(e) => setSlotPosition(e.target.value as Role)}>
              {STAFF_POSITIONS.map((r) => (
                <option key={r} value={r}>
                  {ROLE_LABEL[r]}
                </option>
              ))}
            </Select>
          </Field>

          {slotError && (
            <div role="alert" className="rounded-xl bg-brick/10 border border-brick/20 px-3 py-2 text-sm text-brick">
              {slotError}
            </div>
          )}

          <div className="flex items-center justify-between gap-2 pt-1">
            {editingSlot ? (
              <Button
                type="button"
                variant="danger"
                loading={deleteSlotMut.isPending}
                onClick={() => deleteSlotMut.mutate(editingSlot.id)}
              >
                <Trash2 className="w-4 h-4" />
                Xoá ca
              </Button>
            ) : (
              <span />
            )}
            <div className="flex gap-2">
              <Button type="button" variant="secondary" onClick={() => setSlotModalOpen(false)}>
                Đóng
              </Button>
              <Button type="submit" loading={saveSlotMut.isPending}>
                {editingSlot ? 'Lưu thay đổi' : 'Thêm ca'}
              </Button>
            </div>
          </div>
        </form>
      </Modal>

      {/* Swap request modal */}
      <Modal
        open={swapSlot !== null}
        onClose={() => setSwapSlot(null)}
        title="Xin đổi ca làm"
      >
        {swapSlot && (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              if (!swapReason.trim()) return;
              createSwapMut.mutate();
            }}
            className="space-y-4"
          >
            <div className="rounded-xl bg-roast/5 p-3 text-sm">
              Ca ngày <b>{swapSlot.date}</b> · {swapSlot.start}–{swapSlot.end} ({ROLE_LABEL[swapSlot.position]})
            </div>
            <Field label="Đổi với nhân viên (tuỳ chọn)">
              <Select value={swapToUserId} onChange={(e) => setSwapToUserId(e.target.value)}>
                <option value="">-- Nhờ quản lý sắp xếp --</option>
                {(staffQ.data ?? [])
                  .filter((st) => st.userId !== me?.id)
                  .map((st) => (
                    <option key={st.userId} value={st.userId}>
                      {st.fullName} ({ROLE_LABEL[st.role]})
                    </option>
                  ))}
              </Select>
            </Field>
            <Field label="Lý do đổi ca">
              <Textarea
                rows={3}
                value={swapReason}
                onChange={(e) => setSwapReason(e.target.value)}
                placeholder="Nhập lý do xin đổi ca…"
                required
              />
            </Field>
            <div className="flex justify-end gap-2">
              <Button type="button" variant="secondary" onClick={() => setSwapSlot(null)}>
                Đóng
              </Button>
              <Button type="submit" disabled={!swapReason.trim()} loading={createSwapMut.isPending}>
                Gửi yêu cầu
              </Button>
            </div>
          </form>
        )}
      </Modal>
    </div>
  );
}
