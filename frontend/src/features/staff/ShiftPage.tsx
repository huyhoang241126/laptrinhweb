import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertTriangle, Banknote, Delete, DoorOpen, Lock, Printer, Unlock } from 'lucide-react';
import { toast } from 'sonner';
import { shiftsApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { usePerm } from '@/auth/guards';
import { formatDateTime, formatVND, parseVND } from '@/lib/format';
import { METHOD_LABEL } from '@/lib/labels';
import type { CashShift, PaymentMethod } from '@/types/api';
import { FeatureGate } from '@/components/ui/FeatureGate';
import { Badge, Button, Card, Field, Input, Modal, Textarea } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';

const VARIANCE_NOTE_THRESHOLD = 50_000;
const QUICK_AMOUNTS = [500_000, 1_000_000, 2_000_000, 3_000_000];
const DRAWER_REASONS = [
  'Đổi tiền lẻ cho khách',
  'Kiểm tiền giữa ca',
  'Bổ sung tiền lẻ vào két',
  'Bàn giao tiền mặt',
];
const LAST_FLOAT_KEY = 'moc:lastShiftClosingCash';
const KEYPAD_KEYS = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '000', '0'];

function readLastFloat(): string {
  try {
    const v = localStorage.getItem(LAST_FLOAT_KEY);
    if (v && /^\d+$/.test(v)) return v;
  } catch { /* ignore */ }
  return '1000000';
}

function saveLastFloat(amount: number) {
  try {
    localStorage.setItem(LAST_FLOAT_KEY, String(Math.max(0, Math.round(amount))));
  } catch { /* ignore */ }
}

export function ShiftPage() {
  return (
    <FeatureGate feature="shifts" tier={2} title="Ca tiền mặt">
      <ShiftContent />
    </FeatureGate>
  );
}

function ShiftContent() {
  const qc = useQueryClient();
  const canOpenDrawer = usePerm('CASH_DRAWER_OPEN');

  const [openingStr, setOpeningStr] = useState<string>(() => readLastFloat());
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [drawerReason, setDrawerReason] = useState(DRAWER_REASONS[0]);
  const [drawerError, setDrawerError] = useState<string | null>(null);

  const [closeOpen, setCloseOpen] = useState(false);
  const [countedStr, setCountedStr] = useState('');
  const [closeNote, setCloseNote] = useState('');
  const [closeError, setCloseError] = useState<string | null>(null);

  const [closedReport, setClosedReport] = useState<CashShift | null>(null);

  const q = useQuery({
    queryKey: ['shifts', 'current'],
    queryFn: shiftsApi.current,
  });

  const openMut = useMutation({
    mutationFn: (openingFloat: number) => shiftsApi.open(openingFloat),
    onSuccess: (shift) => {
      setClosedReport(null);
      qc.setQueryData(['shifts', 'current'], shift);
      qc.invalidateQueries({ queryKey: ['shifts'] });
      toast.success('Đã mở ca tiền mặt');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const drawerMut = useMutation({
    mutationFn: (reason: string) => shiftsApi.drawerOpen(reason),
    onSuccess: () => {
      setDrawerOpen(false);
      setDrawerReason('');
      setDrawerError(null);
      toast.success('Đã ghi nhận mở két tiền');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const closeMut = useMutation({
    mutationFn: ({ countedCash, note }: { countedCash: number; note: string | null }) =>
      shiftsApi.close(countedCash, note),
    onSuccess: (closed) => {
      const nextFloat = closed.countedCash ?? closed.expectedCash;
      saveLastFloat(nextFloat);
      setOpeningStr(String(nextFloat));
      setCloseOpen(false);
      setCloseError(null);
      setClosedReport(closed);
      qc.setQueryData(['shifts', 'current'], null);
      qc.invalidateQueries({ queryKey: ['shifts'] });
      toast.success('Đã đóng ca thành công');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const handleKeypad = (key: string) => {
    setOpeningStr((cur) => {
      const next = (cur === '0' ? '' : cur) + key;
      return next.slice(0, 10);
    });
  };

  const handleBackspace = () => {
    setOpeningStr((cur) => cur.slice(0, -1));
  };

  if (closedReport) {
    return (
      <div className="max-w-2xl mx-auto space-y-4">
        <div className="flex items-center justify-between gap-3 print:hidden">
          <h1 className="text-2xl font-heading font-bold">Báo cáo đóng ca</h1>
          <div className="flex gap-2">
            <Button variant="secondary" onClick={() => window.print()}>
              <Printer className="w-4 h-4" />
              In báo cáo ca
            </Button>
            <Button onClick={() => setClosedReport(null)}>Mở ca mới</Button>
          </div>
        </div>
        <ShiftReportCard shift={closedReport} />
      </div>
    );
  }

  return (
    <div className="max-w-3xl mx-auto space-y-5">
      <div className="flex items-center justify-between gap-3">
        <h1 className="text-2xl font-heading font-bold">Ca tiền mặt</h1>
      </div>

      <QueryBoundary q={q}>
        {(shift) => {
          if (!shift || shift.status === 'CLOSED') {
            const openingFloat = parseVND(openingStr);
            return (
              <Card className="p-6 max-w-lg mx-auto space-y-5">
                <div className="flex items-center gap-3">
                  <div className="w-11 h-11 rounded-2xl bg-caramel/15 text-caramel flex items-center justify-center">
                    <Unlock className="w-5 h-5" />
                  </div>
                  <div>
                    <h2 className="font-heading text-xl font-semibold">Mở ca mới</h2>
                    <p className="text-sm text-roast">Nhập số tiền mặt đầu ca trong két trước khi bắt đầu thu tiền.</p>
                  </div>
                </div>

                <form
                  onSubmit={(e) => {
                    e.preventDefault();
                    openMut.mutate(openingFloat);
                  }}
                  className="space-y-4"
                >
                  <Field label="Tiền đầu ca (VND)">
                    <Input
                      aria-label="Tiền đầu ca"
                      inputMode="numeric"
                      value={openingStr}
                      onChange={(e) => setOpeningStr(e.target.value.replace(/[^\d]/g, ''))}
                      placeholder="0"
                      className="text-right font-mono text-xl font-bold"
                    />
                  </Field>

                  <div className="text-right text-sm text-caramel font-semibold tabular-nums">
                    {formatVND(openingFloat)}
                  </div>

                  {/* Quick presets */}
                  <div className="flex flex-wrap gap-1.5">
                    {QUICK_AMOUNTS.map((v) => (
                      <button
                        key={v}
                        type="button"
                        onClick={() => setOpeningStr(String(v))}
                        className="px-3 py-1.5 rounded-lg text-xs font-medium bg-roast/10 hover:bg-roast/20 tabular-nums"
                      >
                        {formatVND(v)}
                      </button>
                    ))}
                  </div>

                  {/* Quick numeric keypad */}
                  <div className="grid grid-cols-3 gap-2">
                    {KEYPAD_KEYS.map((k) => (
                      <button
                        key={k}
                        type="button"
                        onClick={() => handleKeypad(k)}
                        className="py-3 rounded-xl bg-white border border-roast/15 font-mono font-semibold text-base hover:bg-caramel/10 active:scale-[0.98] transition"
                      >
                        {k}
                      </button>
                    ))}
                    <button
                      type="button"
                      aria-label="Xoá số"
                      onClick={handleBackspace}
                      className="py-3 rounded-xl bg-white border border-roast/15 flex items-center justify-center text-brick hover:bg-brick/10"
                    >
                      <Delete className="w-5 h-5" />
                    </button>
                  </div>

                  <Button type="submit" size="lg" className="w-full" loading={openMut.isPending}>
                    <Unlock className="w-4 h-4" />
                    Mở ca
                  </Button>
                </form>
              </Card>
            );
          }

          const countedCash = parseVND(countedStr);
          const hasCounted = countedStr.trim().length > 0;
          const variance = hasCounted ? countedCash - shift.expectedCash : 0;
          const needsNote = hasCounted && Math.abs(variance) > VARIANCE_NOTE_THRESHOLD;

          return (
            <>
              <Card className="p-5 space-y-5">
                <div className="flex flex-wrap items-center justify-between gap-3 border-b border-roast/10 pb-4">
                  <div>
                    <div className="flex items-center gap-2">
                      <h2 className="font-heading text-xl font-bold">Ca #{shift.id}</h2>
                      <Badge className="bg-sage/20 text-sage">Đang mở</Badge>
                    </div>
                    <p className="text-sm text-roast mt-0.5">
                      Thu ngân: <b>{shift.cashierName}</b> · Mở lúc {formatDateTime(shift.openedAt)}
                    </p>
                  </div>
                  <div className="flex flex-wrap gap-2">
                    {canOpenDrawer && (
                      <Button
                        variant="secondary"
                        onClick={() => {
                          setDrawerReason(DRAWER_REASONS[0]);
                          setDrawerError(null);
                          setDrawerOpen(true);
                        }}
                      >
                        <DoorOpen className="w-4 h-4" />
                        Mở két
                      </Button>
                    )}
                    <Button
                      variant="danger"
                      onClick={() => {
                        setCountedStr(String(shift.expectedCash));
                        setCloseNote('');
                        setCloseError(null);
                        setCloseOpen(true);
                      }}
                    >
                      <Lock className="w-4 h-4" />
                      Đóng ca
                    </Button>
                  </div>
                </div>

                {/* Cash summary metrics */}
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                  <MetricBox label="Tiền đầu ca" value={formatVND(shift.openingFloat)} />
                  <MetricBox label="Thu tiền mặt" value={formatVND(shift.cashIn)} />
                  <MetricBox label="Hoàn tiền mặt" value={formatVND(shift.cashRefunded)} valueClass="text-brick" />
                  <MetricBox
                    label="Tiền mặt dự kiến"
                    value={formatVND(shift.expectedCash)}
                    valueClass="text-caramel"
                    highlight
                  />
                </div>

                {/* Totals by method & order count */}
                <div className="grid sm:grid-cols-2 gap-4 pt-2">
                  <div className="rounded-xl border border-roast/10 bg-white p-4 space-y-2">
                    <div className="text-xs font-semibold uppercase text-roast">Doanh thu theo phương thức</div>
                    <div className="divide-y divide-roast/10 text-sm">
                      {(['CASH', 'VIETQR', 'E_WALLET'] as PaymentMethod[]).map((m) => (
                        <div key={m} className="py-1.5 flex justify-between">
                          <span className="text-roast">{METHOD_LABEL[m]}</span>
                          <span className="font-semibold tabular-nums">{formatVND(shift.totalsByMethod?.[m] ?? 0)}</span>
                        </div>
                      ))}
                    </div>
                  </div>

                  <div className="rounded-xl border border-roast/10 bg-white p-4 flex flex-col justify-between">
                    <div className="text-xs font-semibold uppercase text-roast">Thống kê đơn hàng</div>
                    <div className="flex items-center gap-3 py-3">
                      <div className="w-10 h-10 rounded-xl bg-caramel/15 text-caramel flex items-center justify-center">
                        <Banknote className="w-5 h-5" />
                      </div>
                      <div>
                        <div className="text-2xl font-heading font-bold tabular-nums">{shift.orderCount}</div>
                        <div className="text-xs text-roast">Đơn hàng trong ca</div>
                      </div>
                    </div>
                  </div>
                </div>
              </Card>

              {/* Drawer open modal */}
              <Modal open={drawerOpen} onClose={() => setDrawerOpen(false)} title="Mở két tiền">
                <form
                  onSubmit={(e) => {
                    e.preventDefault();
                    if (drawerReason.trim().length < 2) {
                      setDrawerError('Vui lòng nhập lý do mở két.');
                      return;
                    }
                    drawerMut.mutate(drawerReason.trim());
                  }}
                  className="space-y-4"
                >
                  <Field label="Lý do mở két (tự động điền, có thể chọn nhanh hoặc sửa)" error={drawerError ?? undefined}>
                    <Input
                      value={drawerReason}
                      onChange={(e) => {
                        setDrawerReason(e.target.value);
                        setDrawerError(null);
                      }}
                      placeholder="vd: Đổi tiền lẻ cho khách"
                    />
                  </Field>
                  <div className="flex flex-wrap gap-1.5">
                    {DRAWER_REASONS.map((r) => (
                      <button
                        key={r}
                        type="button"
                        onClick={() => {
                          setDrawerReason(r);
                          setDrawerError(null);
                        }}
                        className={`px-2.5 py-1 rounded-lg text-xs font-medium transition-colors ${
                          drawerReason === r ? 'bg-espresso text-foam' : 'bg-roast/10 text-roast hover:bg-roast/20'
                        }`}
                      >
                        {r}
                      </button>
                    ))}
                  </div>
                  <div className="flex justify-end gap-2">
                    <Button type="button" variant="secondary" onClick={() => setDrawerOpen(false)}>
                      Huỷ
                    </Button>
                    <Button type="submit" loading={drawerMut.isPending}>
                      Xác nhận mở két
                    </Button>
                  </div>
                </form>
              </Modal>

              {/* Close shift modal */}
              <Modal open={closeOpen} onClose={() => setCloseOpen(false)} title="Đóng ca tiền mặt">
                <form
                  onSubmit={(e) => {
                    e.preventDefault();
                    if (!hasCounted) {
                      setCloseError('Vui lòng nhập số tiền mặt thực kiểm.');
                      return;
                    }
                    if (needsNote && !closeNote.trim()) {
                      setCloseError('Chênh lệch vượt quá 50.000 ₫, bắt buộc nhập ghi chú giải trình.');
                      return;
                    }
                    setCloseError(null);
                    closeMut.mutate({ countedCash, note: closeNote.trim() || null });
                  }}
                  className="space-y-4"
                >
                  <div className="flex items-center justify-between rounded-xl bg-roast/5 px-3 py-2.5 text-sm">
                    <span className="text-roast">Tiền mặt dự kiến</span>
                    <div className="flex items-center gap-2">
                      <span className="font-bold tabular-nums">{formatVND(shift.expectedCash)}</span>
                      {countedCash !== shift.expectedCash && (
                        <button
                          type="button"
                          onClick={() => {
                            setCountedStr(String(shift.expectedCash));
                            setCloseError(null);
                          }}
                          className="text-xs font-medium text-caramel hover:underline"
                        >
                          Khớp dự kiến
                        </button>
                      )}
                    </div>
                  </div>

                  <Field
                    label="Tiền mặt thực kiểm (VND)"
                    hint="Đã tự động điền đúng tiền mặt dự kiến — bạn có thể bấm Xác nhận ngay hoặc chỉnh sửa nếu thực kiểm khác."
                  >
                    <Input
                      aria-label="Tiền mặt thực kiểm"
                      inputMode="numeric"
                      value={countedStr}
                      onChange={(e) => {
                        setCountedStr(e.target.value.replace(/[^\d]/g, ''));
                        setCloseError(null);
                      }}
                      className="text-right font-mono text-lg font-bold"
                    />
                  </Field>

                  <div className="flex items-center justify-between rounded-xl border border-roast/15 px-3 py-2.5 text-sm">
                    <span className="text-roast">Chênh lệch</span>
                    <span
                      data-testid="shift-variance"
                      className={`font-bold tabular-nums ${variance !== 0 ? 'text-brick' : 'text-sage'}`}
                    >
                      {variance > 0 ? `+${formatVND(variance)}` : formatVND(variance)}
                    </span>
                  </div>

                  {needsNote && (
                    <div className="flex items-start gap-2 rounded-xl bg-brick/10 text-brick px-3 py-2 text-xs">
                      <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" />
                      <span>Chênh lệch lớn hơn 50.000 ₫ — bắt buộc nhập ghi chú giải trình trước khi đóng ca.</span>
                    </div>
                  )}

                  <Field
                    label={needsNote ? 'Ghi chú giải trình (bắt buộc)' : 'Ghi chú (tuỳ chọn)'}
                    error={closeError ?? undefined}
                  >
                    <Textarea
                      aria-label="Ghi chú đóng ca"
                      rows={3}
                      value={closeNote}
                      onChange={(e) => {
                        setCloseNote(e.target.value);
                        setCloseError(null);
                      }}
                      placeholder="Ghi chú tình trạng két tiền hoặc lý do chênh lệch…"
                    />
                  </Field>

                  <div className="flex justify-end gap-2">
                    <Button type="button" variant="secondary" onClick={() => setCloseOpen(false)}>
                      Huỷ
                    </Button>
                    <Button type="submit" variant="danger" loading={closeMut.isPending}>
                      Xác nhận đóng ca
                    </Button>
                  </div>
                </form>
              </Modal>
            </>
          );
        }}
      </QueryBoundary>
    </div>
  );
}

function MetricBox({
  label,
  value,
  valueClass = 'text-espresso',
  highlight = false,
}: {
  label: string;
  value: string;
  valueClass?: string;
  highlight?: boolean;
}) {
  return (
    <div className={`rounded-xl p-3.5 border ${highlight ? 'bg-caramel/10 border-caramel/30' : 'bg-white border-roast/10'}`}>
      <div className="text-xs text-roast">{label}</div>
      <div className={`font-heading font-bold text-lg tabular-nums mt-1 ${valueClass}`}>{value}</div>
    </div>
  );
}

function ShiftReportCard({ shift }: { shift: CashShift }) {
  const variance = shift.variance ?? 0;
  return (
    <Card className="p-6 space-y-5 bg-white">
      <div className="text-center border-b border-roast/15 pb-4">
        <h2 className="font-heading text-xl font-bold text-espresso">BÁO CÁO KẾT CA THU NGÂN</h2>
        <p className="text-sm text-roast mt-1">
          Ca #{shift.id} · Thu ngân: <b>{shift.cashierName}</b>
        </p>
        <p className="text-xs text-roast mt-0.5">
          Mở ca: {formatDateTime(shift.openedAt)} — Đóng ca: {formatDateTime(shift.closedAt)}
        </p>
      </div>

      <div className="divide-y divide-roast/10 text-sm">
        <ReportRow label="Tiền đầu ca" value={formatVND(shift.openingFloat)} />
        <ReportRow label="Thu tiền mặt" value={formatVND(shift.cashIn)} />
        <ReportRow label="Hoàn tiền mặt" value={formatVND(shift.cashRefunded)} />
        <ReportRow label="Tiền mặt dự kiến" value={formatVND(shift.expectedCash)} bold />
        <ReportRow label="Tiền mặt thực kiểm" value={formatVND(shift.countedCash)} bold />
        <ReportRow
          label="Chênh lệch"
          value={variance > 0 ? `+${formatVND(variance)}` : formatVND(variance)}
          valueClass={variance !== 0 ? 'text-brick font-bold' : 'text-sage font-bold'}
        />
        <ReportRow label="Số đơn hàng" value={String(shift.orderCount)} />
      </div>

      <div className="border-t border-roast/10 pt-3 space-y-1.5 text-sm">
        <div className="text-xs font-semibold uppercase text-roast">Tổng thu theo phương thức</div>
        {(['CASH', 'VIETQR', 'E_WALLET'] as PaymentMethod[]).map((m) => (
          <ReportRow key={m} label={METHOD_LABEL[m]} value={formatVND(shift.totalsByMethod?.[m] ?? 0)} />
        ))}
      </div>

      {shift.note && (
        <div className="rounded-xl bg-roast/5 p-3 text-sm">
          <span className="font-medium text-espresso">Ghi chú: </span>
          <span className="text-roast">{shift.note}</span>
        </div>
      )}

      {/* Signature lines for print */}
      <div className="grid grid-cols-2 gap-8 pt-8 text-center text-sm">
        <div className="space-y-12">
          <div className="font-medium text-espresso">Thu ngân</div>
          <div className="border-t border-dashed border-roast/40 pt-1 text-xs text-roast">
            (Ký và ghi rõ họ tên)
          </div>
        </div>
        <div className="space-y-12">
          <div className="font-medium text-espresso">Quản lý ca</div>
          <div className="border-t border-dashed border-roast/40 pt-1 text-xs text-roast">
            (Ký và ghi rõ họ tên)
          </div>
        </div>
      </div>
    </Card>
  );
}

function ReportRow({
  label,
  value,
  bold,
  valueClass,
}: {
  label: string;
  value: string;
  bold?: boolean;
  valueClass?: string;
}) {
  return (
    <div className="py-2 flex items-center justify-between">
      <span className={bold ? 'font-semibold text-espresso' : 'text-roast'}>{label}</span>
      <span className={`tabular-nums ${bold ? 'font-bold text-espresso' : ''} ${valueClass ?? ''}`}>{value}</span>
    </div>
  );
}
