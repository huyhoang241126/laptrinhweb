import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowRight, Clock, MapPin, Phone, Plus, Sparkles } from 'lucide-react';
import { toast } from 'sonner';
import { cartApi, catalogApi, storeApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { useAuthStore } from '@/store/authStore';
import { formatVND } from '@/lib/format';
import { FLAVOR_LABEL } from '@/lib/labels';
import { Badge, Button, Card } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { ProductImage } from '@/components/ui/ProductImage';
import { ProductPickerModal } from './ProductPickerModal';

export function HomePage() {
  const [pickedId, setPickedId] = useState<number | null>(null);
  const user = useAuthStore((s) => s.user);
  const tableName = useAuthStore((s) => s.tableName);
  const nav = useNavigate();
  const qc = useQueryClient();

  const branchQ = useQuery({ queryKey: ['branch', 1], queryFn: () => storeApi.branch(1) });
  const popularQ = useQuery({ queryKey: ['popular'], queryFn: () => catalogApi.popular(8) });

  const addMut = useMutation({
    mutationFn: cartApi.add,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['cart'] });
      setPickedId(null);
      toast.success('Đã thêm vào giỏ hàng');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-8">
      {/* Hero */}
      <section className="rounded-3xl bg-espresso text-foam p-6 sm:p-10 relative overflow-hidden">
        <div className="max-w-xl space-y-4 relative z-10">
          <div className="flex flex-wrap items-center gap-2">
            <Badge className="bg-caramel text-white">Cà phê rang mộc thủ công</Badge>
            {branchQ.data && (
              <Badge className={branchQ.data.isOpenNow ? 'bg-sage/30 text-foam' : 'bg-brick/40 text-foam'}>
                {branchQ.data.isOpenNow ? 'Đang mở cửa' : 'Đang đóng cửa'}
              </Badge>
            )}
            {tableName && <Badge className="bg-foam/20 text-foam">Đang ngồi tại {tableName}</Badge>}
          </div>
          <h1 className="text-3xl sm:text-5xl font-heading font-bold leading-tight">
            Hương vị mộc mạc, pha chế chuẩn gu mỗi ngày.
          </h1>
          <p className="text-foam/80 text-sm sm:text-base">
            Đặt món nhanh tại bàn bằng mã QR hoặc hẹn giờ mang đi không cần chờ đợi.
          </p>
          <div className="flex flex-wrap gap-3 pt-2">
            <Link
              to="/menu"
              className="inline-flex items-center justify-center gap-2 rounded-xl px-6 py-3.5 text-base font-medium bg-caramel hover:bg-caramel/90 text-white transition-colors"
            >
              Khám phá thực đơn <ArrowRight className="w-4 h-4" />
            </Link>
            {!user && (
              <Link
                to="/login"
                className="inline-flex items-center justify-center gap-2 rounded-xl px-6 py-3.5 text-base font-medium bg-foam/10 hover:bg-foam/20 text-foam border border-foam/25 transition-colors"
              >
                Đăng nhập thành viên
              </Link>
            )}
          </div>
        </div>
      </section>

      {/* Branch Info */}
      {branchQ.data && (
        <Card className="p-4 sm:p-5 grid sm:grid-cols-3 gap-4 text-sm">
          <div className="flex items-start gap-2.5">
            <MapPin className="w-4 h-4 text-caramel mt-0.5 shrink-0" />
            <div>
              <div className="font-semibold text-espresso">{branchQ.data.name}</div>
              <div className="text-roast">{branchQ.data.address}</div>
            </div>
          </div>
          <div className="flex items-start gap-2.5">
            <Clock className="w-4 h-4 text-caramel mt-0.5 shrink-0" />
            <div>
              <div className="font-semibold text-espresso">Giờ mở cửa</div>
              <div className="text-roast">
                {branchQ.data.openingHours[0]?.open ?? '07:00'} – {branchQ.data.openingHours[0]?.close ?? '22:00'} hằng ngày
              </div>
            </div>
          </div>
          <div className="flex items-start gap-2.5">
            <Phone className="w-4 h-4 text-caramel mt-0.5 shrink-0" />
            <div>
              <div className="font-semibold text-espresso">Hotline</div>
              <div className="text-roast">{branchQ.data.phone}</div>
            </div>
          </div>
        </Card>
      )}

      {/* Popular */}
      <section className="space-y-4">
        <div className="flex items-center justify-between">
          <h2 className="text-2xl font-heading font-bold flex items-center gap-2">
            <Sparkles className="w-5 h-5 text-caramel" />Món được yêu thích
          </h2>
          <Link to="/menu" className="text-sm font-semibold text-caramel hover:underline">
            Xem tất cả →
          </Link>
        </div>

        <QueryBoundary q={popularQ}>
          {(items) => (
            <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 gap-4">
              {items.map((p) => (
                <Card key={p.id} className="overflow-hidden flex flex-col">
                  <Link to={`/menu/${p.id}`} className="relative block group">
                    <ProductImage imageUrl={p.imageUrl} alt={p.name} className="w-full h-36 sm:h-44 group-hover:scale-[1.02] transition-transform" />
                    {!p.available && (
                      <Badge className="absolute top-2 left-2 bg-brick text-white">Hết hàng</Badge>
                    )}
                  </Link>
                  <div className="p-3 flex-1 flex flex-col justify-between gap-2">
                    <div>
                      <Link to={`/menu/${p.id}`} className="hover:text-caramel transition-colors">
                        <h3 className="font-heading font-semibold text-base line-clamp-1">{p.name}</h3>
                      </Link>
                      <p className="text-xs text-roast/80 line-clamp-2 mt-0.5">{p.shortDescription}</p>
                      <div className="flex flex-wrap gap-1 mt-2">
                        {p.flavorTags.slice(0, 2).map((f) => (
                          <span key={f} className="text-[10px] px-1.5 py-0.5 rounded bg-roast/10 text-roast">
                            {FLAVOR_LABEL[f]}
                          </span>
                        ))}
                      </div>
                    </div>
                    <div className="flex items-center justify-between pt-1">
                      <span className="font-semibold text-espresso tabular-nums text-sm">{formatVND(p.basePrice)}</span>
                      <Button
                        size="sm"
                        disabled={!p.available}
                        onClick={() => {
                          if (!user) {
                            toast.info('Vui lòng đăng nhập hoặc quét QR tại bàn để đặt món');
                            nav('/login');
                            return;
                          }
                          setPickedId(p.id);
                        }}
                      >
                        <Plus className="w-4 h-4" />
                      </Button>
                    </div>
                  </div>
                </Card>
              ))}
            </div>
          )}
        </QueryBoundary>
      </section>

      <ProductPickerModal
        productId={pickedId}
        onClose={() => setPickedId(null)}
        submitting={addMut.isPending}
        onSubmit={(line) => addMut.mutate(line)}
      />
    </div>
  );
}

