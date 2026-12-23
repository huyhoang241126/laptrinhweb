import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, Clock, Flame, ShoppingBag, Sparkles, Star } from 'lucide-react';
import { toast } from 'sonner';
import { cartApi, catalogApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { useAuthStore } from '@/store/authStore';
import { formatVND } from '@/lib/format';
import { DIETARY_LABEL, FLAVOR_LABEL } from '@/lib/labels';
import type { Product } from '@/types/api';
import { Badge, Button, Card, Field, Input } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { OptionGroups, QtyStepper, toSelections, useOptionState } from '@/components/ui/OptionPicker';
import { ProductImage } from '@/components/ui/ProductImage';
import { ProductReviewsSection } from './ProductReviewsSection';

export function ProductDetailPage() {
  const { id } = useParams<{ id: string }>();
  const productId = Number(id);

  const productQ = useQuery({
    queryKey: ['product', productId],
    queryFn: () => catalogApi.product(productId),
    enabled: Number.isFinite(productId) && productId > 0,
  });

  const similarQ = useQuery({
    queryKey: ['similar', productId],
    queryFn: () => catalogApi.similar(productId, 4),
    enabled: Number.isFinite(productId) && productId > 0,
  });

  return (
    <div className="space-y-8">
      <div>
        <Link
          to="/menu"
          className="inline-flex items-center gap-1.5 text-sm font-medium text-roast hover:text-espresso transition-colors"
        >
          <ArrowLeft className="w-4 h-4" />
          Quay lại thực đơn
        </Link>
      </div>

      <QueryBoundary q={productQ}>
        {(product) => <ProductDetailBody key={product.id} product={product} />}
      </QueryBoundary>

      {similarQ.data && similarQ.data.length > 0 && (
        <section className="space-y-4">
          <h2 className="text-xl font-heading font-bold flex items-center gap-2">
            <Sparkles className="w-5 h-5 text-caramel" />
            Món tương tự bạn có thể thích
          </h2>
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-4">
            {similarQ.data.map((p) => (
              <Link key={p.id} to={`/menu/${p.id}`} className="group">
                <Card className="overflow-hidden h-full flex flex-col hover:border-caramel/40 transition-colors">
                  <ProductImage imageUrl={p.imageUrl} alt={p.name} className="w-full h-36 group-hover:scale-[1.02] transition-transform" />
                  <div className="p-3 flex-1 flex flex-col justify-between gap-1.5">
                    <div>
                      <h3 className="font-heading font-semibold text-sm line-clamp-1 group-hover:text-caramel transition-colors">
                        {p.name}
                      </h3>
                      <p className="text-xs text-roast/80 line-clamp-2 mt-0.5">{p.shortDescription}</p>
                    </div>
                    <div className="font-semibold text-espresso tabular-nums text-sm pt-1">
                      {formatVND(p.basePrice)}
                    </div>
                  </div>
                </Card>
              </Link>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}

function ProductDetailBody({ product }: { product: Product }) {
  const user = useAuthStore((s) => s.user);
  const nav = useNavigate();
  const qc = useQueryClient();
  const st = useOptionState(product);
  const [note, setNote] = useState('');

  const addMut = useMutation({
    mutationFn: cartApi.add,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['cart'] });
      toast.success(`Đã thêm ${st.qty} ${product.name} vào giỏ hàng`);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const handleAdd = () => {
    if (!user) {
      toast.info('Vui lòng đăng nhập hoặc quét QR tại bàn để đặt món');
      nav('/login');
      return;
    }
    if (user.role !== 'GUEST' && user.role !== 'CUSTOMER') {
      toast.info('Tài khoản nhân viên đặt món tại màn POS');
      nav('/staff/pos');
      return;
    }
    addMut.mutate({
      productId: product.id,
      quantity: st.qty,
      selections: toSelections(st.sel),
      note: note.trim() || null,
    });
  };

  const prepMinutes = Math.max(1, Math.round(product.prepSeconds / 60));

  return (
    <div className="space-y-8">
      <div className="grid lg:grid-cols-12 gap-6 items-start">
        {/* Left: photo & quick attributes */}
        <div className="lg:col-span-5 space-y-4">
          <Card className="overflow-hidden relative">
            <ProductImage
              imageUrl={product.imageUrl}
              alt={product.name}
              className="w-full h-72 sm:h-96"
            />
            {!product.available && (
              <Badge className="absolute top-3 left-3 bg-brick text-white">
                {product.unavailableReason === 'OUT_OF_STOCK' ? 'Hết nguyên liệu' : 'Tạm hết hàng'}
              </Badge>
            )}
            {product.ratingCount > 0 && (
              <span className="absolute bottom-3 right-3 bg-espresso/85 text-foam text-xs px-3 py-1 rounded-full inline-flex items-center gap-1 font-medium">
                <Star className="w-3.5 h-3.5 fill-caramel text-caramel" />
                {product.ratingAvg.toFixed(1)} ({product.ratingCount} đánh giá)
              </span>
            )}
          </Card>

          <div className="grid grid-cols-2 gap-3 text-sm">
            <Card className="p-3 flex items-center gap-2.5">
              <Clock className="w-4 h-4 text-caramel shrink-0" />
              <div>
                <div className="text-xs text-roast/70">Thời gian pha</div>
                <div className="font-semibold text-espresso">~{prepMinutes} phút</div>
              </div>
            </Card>
            <Card className="p-3 flex items-center gap-2.5">
              <Flame className="w-4 h-4 text-caramel shrink-0" />
              <div>
                <div className="text-xs text-roast/70">Caffeine</div>
                <div className="font-semibold text-espresso">
                  {product.caffeineMg && product.caffeineMg > 0 ? `${product.caffeineMg} mg` : 'Không caffeine'}
                </div>
              </div>
            </Card>
          </div>

          {(product.flavorTags.length > 0 || product.dietaryTags.length > 0) && (
            <Card className="p-4 space-y-2.5">
              {product.flavorTags.length > 0 && (
                <div className="flex flex-wrap items-center gap-1.5">
                  <span className="text-xs font-medium text-roast/70 mr-1">Hương vị:</span>
                  {product.flavorTags.map((f) => (
                    <Badge key={f} className="bg-caramel/15 text-espresso">{FLAVOR_LABEL[f]}</Badge>
                  ))}
                </div>
              )}
              {product.dietaryTags.length > 0 && (
                <div className="flex flex-wrap items-center gap-1.5">
                  <span className="text-xs font-medium text-roast/70 mr-1">Phù hợp:</span>
                  {product.dietaryTags.map((t) => (
                    <Badge key={t} className="bg-sage/15 text-sage">{DIETARY_LABEL[t]}</Badge>
                  ))}
                </div>
              )}
            </Card>
          )}
        </div>

        {/* Right: info, options, add to cart */}
        <Card className="lg:col-span-7 p-5 sm:p-6 space-y-5">
          <div className="space-y-2 border-b border-roast/10 pb-4">
            <div className="flex flex-wrap items-start justify-between gap-2">
              <h1 className="text-2xl sm:text-3xl font-heading font-bold text-espresso">{product.name}</h1>
              <span className="text-xl sm:text-2xl font-bold text-caramel tabular-nums">
                {formatVND(product.basePrice)}
              </span>
            </div>
            {product.shortDescription && (
              <p className="text-sm font-medium text-roast">{product.shortDescription}</p>
            )}
            {product.description && product.description !== product.shortDescription && (
              <p className="text-sm text-roast/80 leading-relaxed">{product.description}</p>
            )}
          </div>

          <OptionGroups product={product} st={st} />

          <Field label="Ghi chú cho quầy pha chế">
            <Input
              value={note}
              onChange={(e) => setNote(e.target.value)}
              placeholder="vd: Ít đá riêng, không ống hút, thêm giấy ăn…"
              maxLength={200}
            />
          </Field>

          <div className="flex flex-wrap items-center justify-between gap-3 pt-4 border-t border-roast/10">
            <QtyStepper value={st.qty} onChange={st.setQty} />
            <Button
              size="lg"
              disabled={!st.valid || !product.available}
              loading={addMut.isPending}
              onClick={handleAdd}
              className="flex-1 sm:flex-initial"
            >
              <ShoppingBag className="w-4 h-4" />
              {product.available ? `Thêm vào giỏ · ${formatVND(st.total)}` : 'Tạm hết hàng'}
            </Button>
          </div>
        </Card>
      </div>

      {/* Reviews */}
      <Card className="p-5 sm:p-6">
        <ProductReviewsSection productId={product.id} />
      </Card>
    </div>
  );
}
