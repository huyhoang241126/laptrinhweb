import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertTriangle, Calendar, CheckCircle2, Clock, Users } from 'lucide-react';
import { toast } from 'sonner';
import { storeApi } from '@/api/endpoints';
import { errMsg, isApiError } from '@/api/errors';
import { ERROR_MESSAGES } from '@/lib/errorMessages';
import { formatDateTime, formatTime } from '@/lib/format';
import { useAuthStore } from '@/store/authStore';
import type { Reservation } from '@/types/api';
import { Button, Card, Field, Input, Textarea } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { FeatureGate } from '@/components/ui/FeatureGate';

export function todayVnISO(nowMs = Date.now()): string {
  return new Date(nowMs + 7 * 3600_000).toISOString().slice(0, 10);
}

export function addDaysISO(isoDate: string, days: number): string {
  const [y, m, d] = isoDate.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + days));
  return dt.toISOString().slice(0, 10);
}

export function ReservationNewPage() {
  return (
    <FeatureGate feature="reservations" tier={3} title="Đặt bàn trước">
      <ReservationNewContent />
    </FeatureGate>
  );
}

function ReservationNewContent() {
  const user = useAuthStore((s) => s.user);
  const qc = useQueryClient();

  const minDate = useMemo(() => todayVnISO(), []);
  const maxDate = useMemo(() => addDaysISO(minDate, 14), [minDate]);

  const [date, setDate] = useState(minDate);
  const [partySize, setPartySize] = useState(2);
  const [selectedStart, setSelectedStart] = useState<string | null>(null);
  const [customerName, setCustomerName] = useState(user?.fullName ?? '');
  const [phone, setPhone] = useState(user?.phone ?? '');
  const [note, setNote] = useState('');
  const [errorText, setErrorText] = useState<string | null>(null);
  const [created, setCreated] = useState<Reservation | null>(null);

  const availQ = useQuery({
    queryKey: ['reservations-availability', date, partySize],
    queryFn: () => storeApi.reservationsAvailability(date, partySize),
    enabled: !!date && partySize > 0,
  });

  const createMut = useMutation({
    mutationFn: () =>
      storeApi.createReservation({
        customerName: customerName.trim(),
        phone: phone.trim(),
        partySize,
        startAt: selectedStart!,
        durationMinutes: 90,
        note: note.trim() || null,
      }),
    onSuccess: (res) => {
      setErrorText(null);
      setCreated(res);
      qc.invalidateQueries({ queryKey: ['my-reservations'] });
      toast.success(`Đặt bàn thành công · Mã ${res.code}`);
    },
    onError: (e) => {
      const msg =
        isApiError(e) && e.code === 'RESERVATION_UNAVAILABLE'
          ? ERROR_MESSAGES.RESERVATION_UNAVAILABLE
          : errMsg(e);
      setErrorText(msg);
      toast.error(msg);
      availQ.refetch();
    },
  });

  if (created) {
    return (
      <div className="max-w-lg mx-auto py-6">
        <Card className="p-6 text-center space-y-4">
          <CheckCircle2 className="w-12 h-12 text-sage mx-auto" />
          <h1 className="font-heading text-2xl font-bold">Đã gửi yêu cầu đặt bàn</h1>
          <p className="text-sm text-roast">
            Mã đặt bàn <strong className="font-mono text-espresso">{created.code}</strong> cho{' '}
            <strong>{created.partySize} khách</strong> lúc{' '}
            <strong>{formatDateTime(created.startAt)}</strong>.
          </p>
          <div className="flex justify-center gap-2 pt-2">
            <Link to="/reservations">
              <Button>Xem lịch đặt của tôi</Button>
            </Link>
            <Button
              variant="secondary"
              onClick={() => {
                setCreated(null);
                setSelectedStart(null);
              }}
            >
              Đặt bàn khác
            </Button>
          </div>
        </Card>
      </div>
    );
  }

  return (
    <div className="max-w-2xl mx-auto space-y-5">
      <div className="flex items-center justify-between gap-2 flex-wrap">
        <h1 className="text-2xl sm:text-3xl font-heading font-bold">Đặt bàn trước</h1>
        <Link to="/reservations" className="text-sm font-medium text-caramel underline">
          Lịch hẹn của tôi
        </Link>
      </div>

      <Card className="p-6 space-y-5">
        {errorText && (
          <div role="alert" className="rounded-xl bg-brick/10 border border-brick/20 p-3 text-sm text-brick flex items-center gap-2">
            <AlertTriangle className="w-4 h-4 shrink-0" />
            <span>{errorText}</span>
          </div>
        )}

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <Field label="Ngày đặt (trong 14 ngày tới)">
            <div className="relative">
              <Calendar className="w-4 h-4 text-caramel absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
              <Input
                type="date"
                min={minDate}
                max={maxDate}
                value={date}
                onChange={(e) => {
                  setDate(e.target.value);
                  setSelectedStart(null);
                }}
                className="pl-9"
              />
            </div>
          </Field>

          <Field label="Số lượng khách">
            <div className="relative">
              <Users className="w-4 h-4 text-caramel absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
              <Input
                type="number"
                min={1}
                max={20}
                value={partySize}
                onChange={(e) => {
                  const n = Math.max(1, Math.min(20, Number(e.target.value) || 1));
                  setPartySize(n);
                  setSelectedStart(null);
                }}
                className="pl-9"
              />
            </div>
          </Field>
        </div>

        {/* Availability grid */}
        <div className="space-y-2">
          <span className="text-sm font-medium text-roast flex items-center gap-1.5">
            <Clock className="w-4 h-4 text-caramel" />Chọn khung giờ trống
          </span>
          <QueryBoundary q={availQ}>
            {(slots) =>
              slots.length === 0 ? (
                <p className="text-sm text-brick">Không có khung giờ trống cho ngày đã chọn.</p>
              ) : (
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
                  {slots.map((slot) => {
                    const isAvailable = slot.available && slot.tablesLeft > 0;
                    const selected = selectedStart === slot.start;
                    return (
                      <button
                        key={slot.start}
                        type="button"
                        disabled={!isAvailable}
                        onClick={() => setSelectedStart(slot.start)}
                        className={`px-3 py-2.5 rounded-xl border text-center transition-colors ${
                          selected
                            ? 'bg-espresso text-foam border-espresso'
                            : isAvailable
                            ? 'bg-white border-roast/20 text-espresso hover:border-caramel'
                            : 'bg-roast/5 border-roast/10 text-roast/40 cursor-not-allowed'
                        }`}
                      >
                        <div className="font-semibold text-sm tabular-nums">{formatTime(slot.start)}</div>
                        <div className="text-[11px] opacity-80">
                          {isAvailable ? `Còn ${slot.tablesLeft} bàn` : 'Hết chỗ'}
                        </div>
                      </button>
                    );
                  })}
                </div>
              )
            }
          </QueryBoundary>
        </div>

        {/* Contact info */}
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 pt-2 border-t border-roast/10">
          <Field label="Tên người đặt">
            <Input
              value={customerName}
              onChange={(e) => setCustomerName(e.target.value)}
              placeholder="Nguyễn Minh Anh"
              required
            />
          </Field>
          <Field label="Số điện thoại">
            <Input
              value={phone}
              onChange={(e) => setPhone(e.target.value)}
              placeholder="0901234567"
              required
            />
          </Field>
        </div>

        <Field label="Ghi chú (tuỳ chọn)">
          <Textarea
            rows={2}
            value={note}
            onChange={(e) => setNote(e.target.value)}
            placeholder="vd: Ngồi gần cửa sổ, có ghế trẻ em…"
          />
        </Field>

        <Button
          size="lg"
          className="w-full"
          loading={createMut.isPending}
          disabled={!selectedStart || !customerName.trim() || !phone.trim()}
          onClick={() => createMut.mutate()}
        >
          Xác nhận đặt bàn
        </Button>
      </Card>
    </div>
  );
}
