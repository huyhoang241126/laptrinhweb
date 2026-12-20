import { useParams, useNavigate } from 'react-router-dom';
import { useMutation, useQuery } from '@tanstack/react-query';
import { Coffee, MapPin, ArrowRight } from 'lucide-react';
import { toast } from 'sonner';
import { authApi, storeApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { useAuthStore } from '@/store/authStore';
import { Button, Card, Badge } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';

export function TableLandingPage() {
  const { qrToken = '' } = useParams();
  const nav = useNavigate();
  const setSession = useAuthStore((s) => s.setSession);
  const setTable = useAuthStore((s) => s.setTable);

  const q = useQuery({
    queryKey: ['table-landing', qrToken],
    queryFn: () => storeApi.landing(qrToken),
    enabled: !!qrToken,
  });

  const startMut = useMutation({
    mutationFn: () => authApi.guest(qrToken),
    onSuccess: (res) => {
      setSession(res);
      if (q.data) setTable(qrToken, q.data.table.name);
      toast.success(`Chào mừng đến ${q.data?.table.name ?? 'Mộc Coffee'}!`);
      nav('/menu', { replace: true });
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="min-h-screen bg-cream flex items-center justify-center p-4">
      <Card className="w-full max-w-md p-6 sm:p-8 text-center">
        <div className="w-14 h-14 rounded-2xl bg-caramel/15 text-caramel flex items-center justify-center mx-auto mb-4">
          <Coffee className="w-8 h-8" />
        </div>
        <QueryBoundary q={q}>
          {(data) => (
            <div className="space-y-4">
              <div>
                <p className="text-sm text-roast flex items-center justify-center gap-1">
                  <MapPin className="w-4 h-4 text-caramel" />
                  {data.branch.name}
                </p>
                <h1 className="text-3xl font-heading font-bold text-espresso mt-1">{data.table.name}</h1>
                <p className="text-sm text-roast/80 mt-0.5">Khu vực: {data.table.zone}</p>
              </div>

              <div>
                <Badge className={data.branch.isOpenNow ? 'bg-sage/20 text-sage' : 'bg-brick/15 text-brick'}>
                  {data.branch.isOpenNow ? 'Đang mở cửa phục vụ' : 'Hiện đang đóng cửa'}
                </Badge>
              </div>

              <p className="text-sm text-roast">
                Quét QR thành công. Bạn có thể gọi món trực tiếp tại bàn và theo dõi tiến độ pha chế theo thời gian thực.
              </p>

              <Button
                size="lg"
                className="w-full"
                loading={startMut.isPending}
                onClick={() => startMut.mutate()}
              >
                Bắt đầu gọi món <ArrowRight className="w-4 h-4" />
              </Button>
            </div>
          )}
        </QueryBoundary>
      </Card>
    </div>
  );
}

