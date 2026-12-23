import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Plus, Search, Star } from 'lucide-react';
import { toast } from 'sonner';
import { cartApi, catalogApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { useAuthStore } from '@/store/authStore';
import { formatVND } from '@/lib/format';
import { DIETARY, DIETARY_LABEL, FLAVORS, FLAVOR_LABEL } from '@/lib/labels';
import type { DietaryTag, FlavorTag } from '@/types/api';
import { Badge, Button, Card, Empty, Input, Select } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { ProductImage } from '@/components/ui/ProductImage';
import { ProductPickerModal } from './ProductPickerModal';

export function MenuPage() {
  const [categoryId, setCategoryId] = useState<number | undefined>(undefined);
  const [qText, setQText] = useState('');
  const [tags, setTags] = useState<DietaryTag[]>([]);
  const [flavors, setFlavors] = useState<FlavorTag[]>([]);
  const [sort, setSort] = useState('');
  const [page, setPage] = useState(0);
  const [pickedId, setPickedId] = useState<number | null>(null);

  const user = useAuthStore((s) => s.user);
  const nav = useNavigate();
  const qc = useQueryClient();

  const catsQ = useQuery({ queryKey: ['categories'], queryFn: () => catalogApi.categories(false) });
  const prodsQ = useQuery({
    queryKey: ['products', { categoryId, q: qText, tags, flavors, sort, page }],
    queryFn: () =>
      catalogApi.products({
        categoryId,
        q: qText.trim() || undefined,
        tags: tags.length ? tags : undefined,
        flavors: flavors.length ? flavors : undefined,
        sort: sort || undefined,
        page,
        size: 12,
      }),
  });

  const addMut = useMutation({
    mutationFn: cartApi.add,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['cart'] });
      setPickedId(null);
      toast.success('Đã thêm vào giỏ hàng');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const toggleTag = (t: DietaryTag) => {
    setPage(0);
    setTags((cur) => (cur.includes(t) ? cur.filter((x) => x !== t) : [...cur, t]));
  };
  const toggleFlavor = (f: FlavorTag) => {
    setPage(0);
    setFlavors((cur) => (cur.includes(f) ? cur.filter((x) => x !== f) : [...cur, f]));
  };

  const openPicker = (id: number) => {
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
    setPickedId(id);
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <h1 className="text-2xl sm:text-3xl font-heading font-bold">Thực đơn</h1>
        <div className="flex gap-2 w-full sm:w-auto">
          <div className="relative flex-1 sm:w-64">
            <Search className="w-4 h-4 text-roast/60 absolute left-3 top-1/2 -translate-y-1/2" />
            <Input
              value={qText}
              onChange={(e) => { setQText(e.target.value); setPage(0); }}
              placeholder="Tìm món (vd: bạc xỉu, matcha…)"
              className="pl-9"
            />
          </div>
          <Select
            value={sort}
            onChange={(e) => { setSort(e.target.value); setPage(0); }}
            className="w-40"
            aria-label="Sắp xếp"
          >
            <option value="">Mặc định</option>
            <option value="price,asc">Giá tăng dần</option>
            <option value="price,desc">Giá giảm dần</option>
            <option value="name,asc">Tên A–Z</option>
            <option value="rating,desc">Đánh giá cao</option>
          </Select>
        </div>
      </div>

      {/* Categories */}
      <div className="flex gap-2 overflow-x-auto pb-1">
        <button
          onClick={() => { setCategoryId(undefined); setPage(0); }}
          className={`px-4 py-2 rounded-full text-sm font-medium whitespace-nowrap transition-colors ${categoryId === undefined ? 'bg-espresso text-foam' : 'bg-foam border border-roast/15 text-roast hover:bg-roast/5'}`}
        >
          Tất cả
        </button>
        {catsQ.data?.map((c) => (
          <button
            key={c.id}
            onClick={() => { setCategoryId(c.id); setPage(0); }}
            className={`px-4 py-2 rounded-full text-sm font-medium whitespace-nowrap transition-colors ${categoryId === c.id ? 'bg-espresso text-foam' : 'bg-foam border border-roast/15 text-roast hover:bg-roast/5'}`}
          >
            {c.name}
          </button>
        ))}
      </div>

      {/* Filters: flavors & dietary */}
      <div className="flex flex-wrap gap-1.5 items-center text-xs">
        <span className="text-roast/70 font-medium mr-1">Vị:</span>
        {FLAVORS.map((f) => (
          <button
            key={f}
            onClick={() => toggleFlavor(f)}
            className={`px-2.5 py-1 rounded-full border transition-colors ${flavors.includes(f) ? 'bg-caramel text-white border-caramel' : 'bg-foam text-roast border-roast/15'}`}
          >
            {FLAVOR_LABEL[f]}
          </button>
        ))}
        <span className="text-roast/70 font-medium ml-2 mr-1">Chế độ:</span>
        {DIETARY.map((t) => (
          <button
            key={t}
            onClick={() => toggleTag(t)}
            className={`px-2.5 py-1 rounded-full border transition-colors ${tags.includes(t) ? 'bg-sage text-white border-sage' : 'bg-foam text-roast border-roast/15'}`}
          >
            {DIETARY_LABEL[t]}
          </button>
        ))}
      </div>

      <QueryBoundary q={prodsQ}>
        {(data) =>
          data.content.length === 0 ? (
            <Empty title="Không tìm thấy món phù hợp" hint="Hãy thử bỏ bớt bộ lọc hoặc đổi từ khoá tìm kiếm." />
          ) : (
            <>
              <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 gap-4">
                {data.content.map((p) => (
                  <Card key={p.id} className={`overflow-hidden flex flex-col ${!p.available ? 'opacity-70' : ''}`}>
                    <Link to={`/menu/${p.id}`} className="relative block group">
                      <ProductImage imageUrl={p.imageUrl} alt={p.name} className="w-full h-36 sm:h-44 group-hover:scale-[1.02] transition-transform" />
                      {!p.available && (
                        <Badge className="absolute top-2 left-2 bg-brick text-white">Hết hàng</Badge>
                      )}
                      {p.ratingCount > 0 && (
                        <span className="absolute bottom-2 right-2 bg-espresso/80 text-foam text-[11px] px-2 py-0.5 rounded-full inline-flex items-center gap-1">
                          <Star className="w-3 h-3 fill-caramel text-caramel" />{p.ratingAvg.toFixed(1)}
                        </span>
                      )}
                    </Link>
                    <div className="p-3 flex-1 flex flex-col justify-between gap-2">
                      <div>
                        <Link to={`/menu/${p.id}`} className="hover:text-caramel transition-colors">
                          <h3 className="font-heading font-semibold text-base line-clamp-1">{p.name}</h3>
                        </Link>
                        <p className="text-xs text-roast/80 line-clamp-2 mt-0.5">{p.shortDescription}</p>
                        <div className="flex flex-wrap gap-1 mt-2">
                          {p.dietaryTags.map((t) => (
                            <span key={t} className="text-[10px] px-1.5 py-0.5 rounded bg-sage/15 text-sage">{DIETARY_LABEL[t]}</span>
                          ))}
                        </div>
                      </div>
                      <div className="flex items-center justify-between pt-1">
                        <span className="font-semibold text-espresso tabular-nums text-sm">{formatVND(p.basePrice)}</span>
                        <Button size="sm" disabled={!p.available} onClick={() => openPicker(p.id)}>
                          <Plus className="w-4 h-4" />Chọn
                        </Button>
                      </div>
                    </div>
                  </Card>
                ))}
              </div>

              {data.totalPages > 1 && (
                <div className="flex items-center justify-center gap-3 pt-4">
                  <Button variant="secondary" size="sm" disabled={page <= 0} onClick={() => setPage((p) => p - 1)}>
                    Trang trước
                  </Button>
                  <span className="text-sm text-roast tabular-nums">
                    Trang {data.page + 1} / {data.totalPages}
                  </span>
                  <Button variant="secondary" size="sm" disabled={page + 1 >= data.totalPages} onClick={() => setPage((p) => p + 1)}>
                    Trang sau
                  </Button>
                </div>
              )}
            </>
          )
        }
      </QueryBoundary>

      <ProductPickerModal
        productId={pickedId}
        onClose={() => setPickedId(null)}
        submitting={addMut.isPending}
        showReviews
        onSubmit={(line) => addMut.mutate(line)}
      />
    </div>
  );
}

