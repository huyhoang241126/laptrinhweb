import { Link } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Calendar, Clock, Plus, Users, XCircle } from 'lucide-react';
import { toast } from 'sonner';
import { storeApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { formatDateTime } from '@/lib/format';
import type { Reservation } from '@/types/api';
import { Badge, Button, Card, Empty } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { FeatureGate } from '@/components/ui/FeatureGate';

const STATUS_LABEL: Record<Reservation['status'], string> = {
  PENDING: 'Chờ xác nhận',
  CONFIRMED: 'Đã xác nhận',
  SEATED: 'Đã nhận bàn',
  CANCELLED: 'Đã huỷ',
  NO_SHOW: 'Không đến',
};

const STATUS_COLOR: Record<Reservation['status'], string> = {
  PENDING: 'bg-amber-100 text-amber-800',
  CONFIRMED: 'bg-sage/20 text-sage',
  SEATED: 'bg-sky-100 text-sky-800',
  CANCELLED: 'bg-brick/15 text-brick',
  NO_SHOW: 'bg-roast/15 text-roast',
};

export function ReservationsPage() {
  return (
    <FeatureGate feature="reservations" tier={3} title="Đặt bàn trước">
      <ReservationsContent />
    </FeatureGate>
  );
}

function ReservationsContent() {
  const qc = useQueryClient();
  const listQ = useQuery({
    queryKey: ['my-reservations'],
    queryFn: storeApi.myReservations,
  });

  const cancelMut = useMutation({
    mutationFn: (id: number) => storeApi.cancelMyReservation(id),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['my-reservations'] });
      toast.success('Đã huỷ lịch đặt bàn');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="max-w-3xl mx-auto space-y-5">
      <div className="flex items-center justify-between gap-2 flex-wrap">
        <h1 className="text-2xl sm:text-3xl font-heading font-bold">Lịch đặt bàn của tôi</h1>
        <Link to="/reservations/new">
          <Button size="sm">
            <Plus className="w-4 h-4" />Đặt bàn mới
          </Button>
        </Link>
      </div>

      <QueryBoundary q={listQ}>
        {(list) =>
          list.length === 0 ? (
            <Empty title="Bạn chưa có lịch đặt bàn nào" hint="Đặt bàn trước để giữ chỗ đẹp tại Mộc Coffee.">
              <Link to="/reservations/new" className="inline-block mt-4">
                <Button>Đặt bàn ngay</Button>
              </Link>
            </Empty>
          ) : (
            <div className="space-y-3">
              {list.map((r) => {
                const canCancel = r.status === 'PENDING' || r.status === 'CONFIRMED';
                return (
                  <Card key={r.id} className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                    <div className="space-y-1.5">
                      <div className="flex items-center gap-2 flex-wrap">
                        <span className="font-mono font-bold text-sm text-caramel">{r.code}</span>
                        <Badge className={STATUS_COLOR[r.status]}>{STATUS_LABEL[r.status]}</Badge>
                      </div>
                      <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-espresso">
                        <span className="inline-flex items-center gap-1">
                          <Calendar className="w-4 h-4 text-caramel" />
                          {formatDateTime(r.startAt)}
                        </span>
                        <span className="inline-flex items-center gap-1">
                          <Users className="w-4 h-4 text-caramel" />
                          {r.partySize} khách
                        </span>
                        <span className="inline-flex items-center gap-1 text-xs text-roast">
                          <Clock className="w-3.5 h-3.5" />
                          {r.durationMinutes} phút
                        </span>
                      </div>
                      <p className="text-xs text-roast">
                        {r.customerName} · {r.phone}
                        {r.note ? ` · Ghi chú: ${r.note}` : ''}
                      </p>
                    </div>
                    {canCancel && (
                      <Button
                        variant="secondary"
                        size="sm"
                        loading={cancelMut.isPending}
                        onClick={() => cancelMut.mutate(r.id)}
                      >
                        <XCircle className="w-4 h-4 text-brick" />Huỷ đặt bàn
                      </Button>
                    )}
                  </Card>
                );
              })}
            </div>
          )
        }
      </QueryBoundary>
    </div>
  );
}
