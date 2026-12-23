import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Calendar, Check, ChevronLeft, ChevronRight, Clock, Download, Edit3, Lock, Plus, Trash2, Users, X,
} from 'lucide-react';
import { toast } from 'sonner';
import { hrApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import type { PayrollLine, Role, ScheduleSlot, StaffProfile } from '@/types/api';
import { Badge, Button, Card, Empty, Field, Input, Modal, Select, Spinner, Tabs } from '@/components/ui/kit';
import { FeatureGate } from '@/components/ui/FeatureGate';
import { formatTime, formatVND } from '@/lib/format';
import { ROLE_LABEL } from '@/lib/labels';
import { shiftIsoDate, todayVn } from './AdminReportsPage';

type HrTab = 'staff' | 'schedule' | 'swaps' | 'attendance' | 'payroll';

const STAFF_POSITIONS: Role[] = ['WAITER', 'BARISTA', 'CASHIER', 'SHIFT_MANAGER', 'OWNER'];
const DAY_LABELS = ['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN'];

function getMondayOfWeek(isoDate: string): string {
  const [y, m, d] = isoDate.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  const dow = dt.getUTCDay(); // 0=Sun..6=Sat
  const diffToMon = dow === 0 ? -6 : 1 - dow;
  return shiftIsoDate(isoDate, diffToMon);
}

export function AdminHrPage() {
  const [tab, setTab] = useState<HrTab>('staff');

  return (
    <FeatureGate feature="hr" tier={3} title="Nhân sự & Bảng lương">
      <div className="space-y-4 max-w-6xl mx-auto">
        <div>
          <h1 className="text-2xl font-heading font-bold flex items-center gap-2">
            <Users className="w-6 h-6 text-caramel" />
            Nhân sự &amp; Bảng lương
          </h1>
          <p className="text-sm text-roast mt-0.5">
            Quản lý hồ sơ nhân sự, xếp lịch ca tuần, duyệt đổi ca, chấm công và bảng lương tháng.
          </p>
        </div>

        <Tabs
          value={tab}
          onChange={setTab}
          tabs={[
            { id: 'staff', label: 'Hồ sơ nhân sự' },
            { id: 'schedule', label: 'Xếp lịch tuần' },
            { id: 'swaps', label: 'Duyệt đổi ca' },
            { id: 'attendance', label: 'Chấm công' },
            { id: 'payroll', label: 'Bảng lương' },
          ]}
        />

        {tab === 'staff' && <StaffProfilesTab />}
        {tab === 'schedule' && <WeeklyScheduleTab />}
        {tab === 'swaps' && <SwapRequestsTab />}
        {tab === 'attendance' && <AttendanceTab />}
        {tab === 'payroll' && <PayrollTab />}
      </div>
    </FeatureGate>
  );
}

function StaffProfilesTab() {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['hr', 'staff'], queryFn: hrApi.staff });
  const [editing, setEditing] = useState<StaffProfile | null>(null);

  const saveMut = useMutation({
    mutationFn: (s: StaffProfile) =>
      hrApi.updateStaff(s.userId, { hourlyRate: s.hourlyRate, active: s.active, phone: s.phone }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['hr', 'staff'] });
      setEditing(null);
      toast.success('Đã cập nhật hồ sơ nhân sự');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  if (q.isLoading) return <div className="flex justify-center py-8"><Spinner /></div>;
  if (!q.data || q.data.length === 0) return <Empty title="Chưa có hồ sơ nhân sự" />;

  return (
    <>
      <Card className="overflow-x-auto">
        <table className="w-full text-sm text-left">
          <thead className="bg-roast/5 text-roast text-xs uppercase">
            <tr>
              <th className="p-3">Nhân viên</th>
              <th className="p-3">Vai trò</th>
              <th className="p-3">SĐT</th>
              <th className="p-3 text-right">Lương giờ</th>
              <th className="p-3">Trạng thái</th>
              <th className="p-3 text-right">Thao tác</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-roast/10">
            {q.data.map((s) => (
              <tr key={s.userId} className="hover:bg-cream/60">
                <td className="p-3 font-semibold text-espresso">{s.fullName}</td>
                <td className="p-3"><Badge>{ROLE_LABEL[s.role] ?? s.role}</Badge></td>
                <td className="p-3">{s.phone ?? '—'}</td>
                <td className="p-3 text-right tabular-nums font-medium">{formatVND(s.hourlyRate)}/h</td>
                <td className="p-3">
                  <Badge className={s.active ? 'bg-sage/20 text-sage' : 'bg-brick/15 text-brick'}>
                    {s.active ? 'Đang làm' : 'Tạm nghỉ'}
                  </Badge>
                </td>
                <td className="p-3 text-right">
                  <Button variant="ghost" size="sm" onClick={() => setEditing({ ...s })}>
                    <Edit3 className="w-4 h-4" />
                  </Button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </Card>

      <Modal open={!!editing} onClose={() => setEditing(null)} title={`Sửa hồ sơ · ${editing?.fullName ?? ''}`}>
        {editing && (
          <form onSubmit={(e) => { e.preventDefault(); saveMut.mutate(editing); }} className="space-y-3">
            <Field label="Lương giờ (₫/giờ)">
              <Input
                type="number"
                min={0}
                step={1000}
                value={editing.hourlyRate}
                onChange={(e) => setEditing({ ...editing, hourlyRate: Number(e.target.value) })}
                required
              />
            </Field>
            <label className="flex items-center gap-2 text-sm">
              <input
                type="checkbox"
                checked={editing.active}
                onChange={(e) => setEditing({ ...editing, active: e.target.checked })}
              />
              Đang hoạt động (active)
            </label>
            <div className="flex justify-end gap-2 pt-2">
              <Button type="button" variant="secondary" onClick={() => setEditing(null)}>Huỷ</Button>
              <Button type="submit" loading={saveMut.isPending}>Lưu</Button>
            </div>
          </form>
        )}
      </Modal>
    </>
  );
}

function WeeklyScheduleTab() {
  const qc = useQueryClient();
  const [weekStart, setWeekStart] = useState(() => getMondayOfWeek(todayVn()));
  const weekDays = useMemo(() => Array.from({ length: 7 }, (_, i) => shiftIsoDate(weekStart, i)), [weekStart]);
  const weekEnd = weekDays[6];

  const staffQ = useQuery({ queryKey: ['hr', 'staff'], queryFn: hrApi.staff });
  const schedQ = useQuery({
    queryKey: ['hr', 'schedule', weekStart, weekEnd],
    queryFn: () => hrApi.schedule({ from: weekStart, to: weekEnd }),
  });

  const [editing, setEditing] = useState<{
    id: number | null;
    userId: number;
    date: string;
    start: string;
    end: string;
    position: Role;
  } | null>(null);

  const saveMut = useMutation({
    mutationFn: (d: { id: number | null; userId: number; date: string; start: string; end: string; position: Role }) =>
      d.id
        ? hrApi.updateSchedule(d.id, { date: d.date, start: d.start, end: d.end, position: d.position })
        : hrApi.createSchedule({ userId: d.userId, date: d.date, start: d.start, end: d.end, position: d.position }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['hr', 'schedule'] });
      setEditing(null);
      toast.success('Đã lưu lịch ca');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const delMut = useMutation({
    mutationFn: (id: number) => hrApi.deleteSchedule(id),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['hr', 'schedule'] });
      setEditing(null);
      toast.success('Đã xoá ca làm');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const slotsByKey = useMemo(() => {
    const map = new Map<string, ScheduleSlot[]>();
    for (const s of schedQ.data ?? []) {
      const k = `${s.userId}_${s.date}`;
      const list = map.get(k) ?? [];
      list.push(s);
      map.set(k, list);
    }
    return map;
  }, [schedQ.data]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <Button size="sm" variant="secondary" onClick={() => setWeekStart(shiftIsoDate(weekStart, -7))}>
            <ChevronLeft className="w-4 h-4" />
          </Button>
          <span className="text-sm font-semibold text-espresso flex items-center gap-1.5">
            <Calendar className="w-4 h-4 text-caramel" />
            Tuần {weekStart.slice(5)} – {weekEnd.slice(5)}
          </span>
          <Button size="sm" variant="secondary" onClick={() => setWeekStart(shiftIsoDate(weekStart, 7))}>
            <ChevronRight className="w-4 h-4" />
          </Button>
        </div>
        <Button
          size="sm"
          onClick={() =>
            setEditing({
              id: null,
              userId: staffQ.data?.[0]?.userId ?? 0,
              date: weekStart,
              start: '07:00',
              end: '15:00',
              position: staffQ.data?.[0]?.role ?? 'BARISTA',
            })
          }
          disabled={!staffQ.data || staffQ.data.length === 0}
        >
          <Plus className="w-4 h-4" />
          Thêm ca
        </Button>
      </div>

      {staffQ.isLoading || schedQ.isLoading ? (
        <div className="flex justify-center py-8"><Spinner /></div>
      ) : (
        <Card className="overflow-x-auto">
          <table className="w-full text-xs text-left border-collapse">
            <thead className="bg-roast/5 text-roast uppercase">
              <tr>
                <th className="p-2.5 min-w-[140px]">Nhân viên</th>
                {weekDays.map((d, i) => (
                  <th key={d} className="p-2.5 text-center min-w-[110px]">
                    <div>{DAY_LABELS[i]}</div>
                    <div className="font-mono text-[11px] text-roast/70">{d.slice(5)}</div>
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-roast/10">
              {(staffQ.data ?? []).map((st) => (
                <tr key={st.userId}>
                  <td className="p-2.5 font-semibold text-espresso">
                    <div>{st.fullName}</div>
                    <div className="text-[11px] font-normal text-roast">{ROLE_LABEL[st.role]}</div>
                  </td>
                  {weekDays.map((day) => {
                    const cellSlots = slotsByKey.get(`${st.userId}_${day}`) ?? [];
                    return (
                      <td key={day} className="p-1.5 align-top border-l border-roast/10">
                        <div className="space-y-1">
                          {cellSlots.map((slot) => (
                            <button
                              key={slot.id}
                              type="button"
                              onClick={() =>
                                setEditing({
                                  id: slot.id,
                                  userId: slot.userId,
                                  date: slot.date,
                                  start: slot.start,
                                  end: slot.end,
                                  position: slot.position,
                                })
                              }
                              className="w-full text-left rounded-lg bg-caramel/15 hover:bg-caramel/25 px-2 py-1 text-espresso"
                            >
                              <div className="font-mono font-semibold">{slot.start}–{slot.end}</div>
                              <div className="text-[10px] text-roast">{ROLE_LABEL[slot.position]}</div>
                            </button>
                          ))}
                          <button
                            type="button"
                            onClick={() =>
                              setEditing({
                                id: null,
                                userId: st.userId,
                                date: day,
                                start: '07:00',
                                end: '15:00',
                                position: st.role,
                              })
                            }
                            className="w-full rounded-lg border border-dashed border-roast/20 py-0.5 text-[11px] text-roast/60 hover:text-espresso hover:border-caramel"
                          >
                            +
                          </button>
                        </div>
                      </td>
                    );
                  })}
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}

      <Modal open={!!editing} onClose={() => setEditing(null)} title={editing?.id ? 'Sửa ca làm' : 'Thêm ca làm'}>
        {editing && (
          <form onSubmit={(e) => { e.preventDefault(); saveMut.mutate(editing); }} className="space-y-3">
            <Field label="Nhân viên">
              <Select
                value={editing.userId}
                disabled={editing.id !== null}
                onChange={(e) => setEditing({ ...editing, userId: Number(e.target.value) })}
              >
                {(staffQ.data ?? []).map((st) => (
                  <option key={st.userId} value={st.userId}>{st.fullName}</option>
                ))}
              </Select>
            </Field>
            <Field label="Ngày">
              <Input type="date" value={editing.date} onChange={(e) => setEditing({ ...editing, date: e.target.value })} required />
            </Field>
            <div className="grid grid-cols-2 gap-3">
              <Field label="Bắt đầu">
                <Input type="time" value={editing.start} onChange={(e) => setEditing({ ...editing, start: e.target.value })} required />
              </Field>
              <Field label="Kết thúc">
                <Input type="time" value={editing.end} onChange={(e) => setEditing({ ...editing, end: e.target.value })} required />
              </Field>
            </div>
            <Field label="Vị trí (position)">
              <Select value={editing.position} onChange={(e) => setEditing({ ...editing, position: e.target.value as Role })}>
                {STAFF_POSITIONS.map((pos) => (
                  <option key={pos} value={pos}>{ROLE_LABEL[pos]}</option>
                ))}
              </Select>
            </Field>
            <div className="flex items-center justify-between pt-2">
              {editing.id !== null ? (
                <Button type="button" variant="danger" size="sm" loading={delMut.isPending} onClick={() => delMut.mutate(editing.id!)}>
                  <Trash2 className="w-4 h-4" />
                  Xoá ca
                </Button>
              ) : <span />}
              <div className="flex gap-2">
                <Button type="button" variant="secondary" onClick={() => setEditing(null)}>Huỷ</Button>
                <Button type="submit" loading={saveMut.isPending}>Lưu</Button>
              </div>
            </div>
          </form>
        )}
      </Modal>
    </div>
  );
}

function SwapRequestsTab() {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['hr', 'swaps'], queryFn: () => hrApi.swapRequests() });

  const decideMut = useMutation({
    mutationFn: ({ id, approve }: { id: number; approve: boolean }) => hrApi.decideSwap(id, approve),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['hr', 'swaps'] });
      qc.invalidateQueries({ queryKey: ['hr', 'schedule'] });
      toast.success('Đã xử lý yêu cầu đổi ca');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  if (q.isLoading) return <div className="flex justify-center py-8"><Spinner /></div>;
  if (!q.data || q.data.length === 0) return <Empty title="Không có yêu cầu đổi ca nào" />;

  return (
    <div className="space-y-3">
      {q.data.map((sw) => {
        const canDecide = sw.status === 'PENDING' || sw.status === 'ACCEPTED';
        return (
          <Card key={sw.id} className="p-4 flex flex-wrap items-center justify-between gap-3">
            <div className="space-y-1">
              <div className="flex items-center gap-2">
                <span className="font-semibold text-espresso">{sw.slot.userName}</span>
                <Badge>{sw.slot.date} ({sw.slot.start}–{sw.slot.end})</Badge>
                <Badge className={
                  sw.status === 'APPROVED' ? 'bg-sage/20 text-sage'
                    : sw.status === 'REJECTED' ? 'bg-brick/15 text-brick'
                      : 'bg-amber-100 text-amber-800'
                }>
                  {sw.status}
                </Badge>
              </div>
              <p className="text-sm text-roast">Lý do: {sw.reason}</p>
            </div>
            {canDecide && (
              <div className="flex gap-2">
                <Button size="sm" onClick={() => decideMut.mutate({ id: sw.id, approve: true })} loading={decideMut.isPending}>
                  <Check className="w-4 h-4" />
                  Duyệt (APPROVED)
                </Button>
                <Button size="sm" variant="danger" onClick={() => decideMut.mutate({ id: sw.id, approve: false })} loading={decideMut.isPending}>
                  <X className="w-4 h-4" />
                  Từ chối (REJECTED)
                </Button>
              </div>
            )}
          </Card>
        );
      })}
    </div>
  );
}

function AttendanceTab() {
  const [date, setDate] = useState(() => todayVn());
  const staffQ = useQuery({ queryKey: ['hr', 'staff'], queryFn: hrApi.staff });
  const q = useQuery({
    queryKey: ['hr', 'attendance', date],
    queryFn: () => hrApi.attendance({ from: date, to: date }),
  });

  const staffNameMap = useMemo(() => {
    const m = new Map<number, string>();
    for (const s of staffQ.data ?? []) m.set(s.userId, s.fullName);
    return m;
  }, [staffQ.data]);

  return (
    <div className="space-y-4">
      <Card className="p-4 flex items-center gap-3">
        <Clock className="w-4 h-4 text-caramel" />
        <label className="flex items-center gap-2 text-sm">
          <span className="text-roast">Ngày chấm công</span>
          <Input type="date" value={date} onChange={(e) => setDate(e.target.value)} className="w-auto py-1.5" />
        </label>
      </Card>

      {q.isLoading ? (
        <div className="flex justify-center py-8"><Spinner /></div>
      ) : !q.data || q.data.length === 0 ? (
        <Empty title="Chưa có dữ liệu chấm công trong ngày này" />
      ) : (
        <Card className="overflow-x-auto">
          <table className="w-full text-sm text-left">
            <thead className="bg-roast/5 text-roast text-xs uppercase">
              <tr>
                <th className="p-3">Nhân viên</th>
                <th className="p-3">Giờ vào</th>
                <th className="p-3">Giờ ra</th>
                <th className="p-3 text-right">Số phút làm</th>
                <th className="p-3">Ghi chú</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-roast/10">
              {q.data.map((a) => (
                <tr key={a.id}>
                  <td className="p-3 font-medium text-espresso">{staffNameMap.get(a.userId) ?? `NV #${a.userId}`}</td>
                  <td className="p-3 font-mono">{formatTime(a.checkIn)}</td>
                  <td className="p-3 font-mono">{formatTime(a.checkOut)}</td>
                  <td className="p-3 text-right tabular-nums">{a.workedMinutes} phút</td>
                  <td className="p-3">
                    {a.late ? <Badge className="bg-brick/15 text-brick">Đi muộn</Badge> : <Badge className="bg-sage/20 text-sage">Đúng giờ</Badge>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}
    </div>
  );
}

function PayrollTab() {
  const qc = useQueryClient();
  const [month, setMonth] = useState(() => todayVn().slice(0, 7));
  const [confirmOpen, setConfirmOpen] = useState(false);

  const q = useQuery({
    queryKey: ['hr', 'payroll', month],
    queryFn: () => hrApi.payroll(month),
    enabled: Boolean(month),
  });

  const finalizeMut = useMutation({
    mutationFn: () => hrApi.finalizePayroll(month),
    onSuccess: (updated) => {
      qc.setQueryData(['hr', 'payroll', month], updated);
      qc.invalidateQueries({ queryKey: ['hr', 'payroll', month] });
      setConfirmOpen(false);
      toast.success(`Đã chốt bảng lương tháng ${month}`);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const lines: PayrollLine[] = q.data ?? [];
  const isFinalized = lines.length > 0 && lines.every((l) => l.finalized);

  const exportCsv = () => {
    const header = ['Mã NV', 'Họ tên', 'Tháng', 'Phút thường', 'Phút tăng ca', 'Lương giờ', 'Gross', 'Net', 'Đã chốt'];
    const csvRows = [
      header.join(','),
      ...lines.map((l) =>
        [
          l.userId,
          `"${l.name.replace(/"/g, '""')}"`,
          l.month,
          l.regularMinutes,
          l.overtimeMinutes,
          l.hourlyRate,
          l.gross,
          l.net,
          l.finalized ? 'YES' : 'NO',
        ].join(','),
      ),
    ];
    const bom = '\uFEFF';
    const blob = new Blob([bom + csvRows.join('\n')], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `payroll-${month}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
    toast.success('Đã xuất bảng lương CSV');
  };

  return (
    <div className="space-y-4">
      <Card className="p-4 flex flex-wrap items-center justify-between gap-3">
        <label className="flex items-center gap-2 text-sm">
          <span className="text-roast font-medium">Tháng lương</span>
          <Input
            type="month"
            aria-label="Tháng lương"
            value={month}
            onChange={(e) => setMonth(e.target.value)}
            className="w-auto py-1.5"
          />
        </label>

        <div className="flex flex-wrap items-center gap-2">
          <Button variant="secondary" size="sm" onClick={exportCsv} disabled={lines.length === 0}>
            <Download className="w-4 h-4" />
            Xuất CSV
          </Button>
          <Button
            size="sm"
            variant={isFinalized ? 'secondary' : 'primary'}
            disabled={isFinalized || lines.length === 0 || finalizeMut.isPending}
            onClick={() => setConfirmOpen(true)}
            data-testid="finalize-payroll-btn"
          >
            <Lock className="w-4 h-4" />
            {isFinalized ? 'Đã chốt lương' : 'Chốt lương'}
          </Button>
        </div>
      </Card>

      {q.isLoading ? (
        <div className="flex justify-center py-8"><Spinner /></div>
      ) : lines.length === 0 ? (
        <Empty title="Chưa có dữ liệu bảng lương cho tháng này" />
      ) : (
        <Card className="overflow-x-auto">
          <table className="w-full text-sm text-left">
            <thead className="bg-roast/5 text-roast text-xs uppercase">
              <tr>
                <th className="p-3">Nhân viên</th>
                <th className="p-3 text-right">Phút thường</th>
                <th className="p-3 text-right">Tăng ca</th>
                <th className="p-3 text-right">Lương giờ</th>
                <th className="p-3 text-right">Gross</th>
                <th className="p-3 text-right">Net</th>
                <th className="p-3">Trạng thái</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-roast/10">
              {lines.map((l) => (
                <tr key={l.userId} className="hover:bg-cream/60">
                  <td className="p-3 font-semibold text-espresso">{l.name}</td>
                  <td className="p-3 text-right tabular-nums">{l.regularMinutes.toLocaleString('vi-VN')}</td>
                  <td className="p-3 text-right tabular-nums">{l.overtimeMinutes.toLocaleString('vi-VN')}</td>
                  <td className="p-3 text-right tabular-nums">{formatVND(l.hourlyRate)}</td>
                  <td className="p-3 text-right tabular-nums">{formatVND(l.gross)}</td>
                  <td className="p-3 text-right tabular-nums font-bold text-espresso">{formatVND(l.net)}</td>
                  <td className="p-3">
                    <Badge className={l.finalized ? 'bg-sage/20 text-sage' : 'bg-amber-100 text-amber-800'}>
                      {l.finalized ? 'Đã chốt' : 'Chưa chốt'}
                    </Badge>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}

      <Modal open={confirmOpen} onClose={() => setConfirmOpen(false)} title={`Chốt bảng lương tháng ${month}`}>
        <div className="space-y-4">
          <p className="text-sm text-roast">
            Sau khi chốt lương, bảng lương tháng <strong>{month}</strong> sẽ bị khoá và không thể chỉnh sửa. Bạn có chắc muốn tiếp tục?
          </p>
          <div className="flex justify-end gap-2">
            <Button variant="secondary" onClick={() => setConfirmOpen(false)}>Huỷ</Button>
            <Button onClick={() => finalizeMut.mutate()} loading={finalizeMut.isPending}>
              Xác nhận chốt lương
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  );
}
