import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ChevronLeft, ChevronRight, Edit3, ImagePlus, Plus, Search, Sparkles, Trash2, X } from 'lucide-react';
import { toast } from 'sonner';
import { catalogApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { formatVND } from '@/lib/format';
import { DIETARY, DIETARY_LABEL, FLAVORS, FLAVOR_LABEL } from '@/lib/labels';
import type { Category, DietaryTag, FlavorTag, OptionGroup, OptionGroupInput, Product, ProductInput } from '@/types/api';
import { Badge, Button, Card, Empty, Field, Input, Modal, Select, Tabs, Textarea } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { ProductImage } from '@/components/ui/ProductImage';

const PAGE_SIZE = 10;
const SUGGESTED_PRICES = [29000, 35000, 42000, 45000, 49000, 55000];

interface ProductSuggestion {
  name: string;
  shortDescription: string;
  description: string;
  basePrice: number;
  prepSeconds: number;
  caffeineMg: number;
  flavorTags: FlavorTag[];
  dietaryTags: DietaryTag[];
  imageUrl: string;
  categoryKeyword: string;
}

const PRODUCT_SUGGESTIONS: ProductSuggestion[] = [
  {
    name: 'Cà phê kem phô mai',
    shortDescription: 'Cà phê phin đậm đà phủ lớp kem phô mai mặn béo.',
    description: 'Chiết xuất Robusta rang mộc hoà cùng lớp kem phô mai đánh mịn, béo ngậy cân bằng.',
    basePrice: 45000,
    prepSeconds: 150,
    caffeineMg: 90,
    flavorTags: ['STRONG', 'CREAMY'],
    dietaryTags: [],
    imageUrl: 'https://images.unsplash.com/photo-1559496417-e7f25cb247f3?auto=format&fit=crop&w=600&q=80',
    categoryKeyword: 'cà phê',
  },
  {
    name: 'Cold Brew vải thiều',
    shortDescription: 'Cà phê ủ lạnh thanh mát kết hợp vải thiều ngọt dịu.',
    description: 'Arabica Cầu Đất ủ lạnh 18 giờ hoà quyện hương vải tươi, ít đắng và giải nhiệt.',
    basePrice: 49000,
    prepSeconds: 120,
    caffeineMg: 105,
    flavorTags: ['FRUITY', 'REFRESHING'],
    dietaryTags: ['VEGAN', 'DAIRY_FREE', 'LOW_SUGAR'],
    imageUrl: 'https://images.unsplash.com/photo-1556679343-c7306c1976bc?auto=format&fit=crop&w=600&q=80',
    categoryKeyword: 'espresso',
  },
  {
    name: 'Trà ô long xoài kem sữa',
    shortDescription: 'Trà ô long thanh tao cùng mứt xoài và lớp kem sữa mịn.',
    description: 'Lá trà ô long ủ chuẩn nhiệt độ kết hợp xoài chín thơm và lớp kem sữa mặn nhẹ.',
    basePrice: 48000,
    prepSeconds: 150,
    caffeineMg: 30,
    flavorTags: ['FRUITY', 'CREAMY', 'REFRESHING'],
    dietaryTags: [],
    imageUrl: 'https://images.unsplash.com/photo-1556679343-c7306c1976bc?auto=format&fit=crop&w=600&q=80',
    categoryKeyword: 'trà',
  },
  {
    name: 'Matcha kem muối',
    shortDescription: 'Trà xanh Uji Nhật Bản phủ lớp kem muối béo mặn nhẹ.',
    description: 'Bột matcha nguyên chất đánh mịn cùng sữa tươi và lớp kem muối đặc trưng.',
    basePrice: 52000,
    prepSeconds: 150,
    caffeineMg: 55,
    flavorTags: ['CREAMY', 'MILKY'],
    dietaryTags: ['LOW_SUGAR'],
    imageUrl: 'https://images.unsplash.com/photo-1515823064-d6e0c04616a7?auto=format&fit=crop&w=600&q=80',
    categoryKeyword: 'matcha',
  },
  {
    name: 'Sinh tố bơ dừa',
    shortDescription: 'Bơ sáp Đắk Lắk xay mịn cùng cốt dừa thơm béo.',
    description: 'Bơ chín cây tuyển chọn xay cùng nước cốt dừa tươi, không caffeine, giàu dinh dưỡng.',
    basePrice: 49000,
    prepSeconds: 180,
    caffeineMg: 0,
    flavorTags: ['CREAMY', 'SWEET'],
    dietaryTags: ['CAFFEINE_FREE', 'VEGAN', 'DAIRY_FREE'],
    imageUrl: 'https://images.unsplash.com/photo-1610970881699-44a5587cabec?auto=format&fit=crop&w=600&q=80',
    categoryKeyword: 'sinh tố',
  },
  {
    name: 'Bánh Croissant hạnh nhân',
    shortDescription: 'Bánh sừng bò nướng giòn phủ hạnh nhân lát và kem bơ.',
    description: 'Bánh ngàn lớp nướng mới mỗi sáng, thơm bơ Pháp và hạnh nhân rang giòn.',
    basePrice: 42000,
    prepSeconds: 60,
    caffeineMg: 0,
    flavorTags: ['SWEET', 'CREAMY'],
    dietaryTags: ['CAFFEINE_FREE'],
    imageUrl: 'https://images.unsplash.com/photo-1555507036-ab1f4038808a?auto=format&fit=crop&w=600&q=80',
    categoryKeyword: 'bánh',
  },
];

export function AdminMenuPage() {
  const [tab, setTab] = useState<'products' | 'categories' | 'groups'>('products');
  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-heading font-bold">Quản lý thực đơn</h1>
      <Tabs
        value={tab}
        onChange={setTab}
        tabs={[
          { id: 'products', label: 'Đồ uống / Món' },
          { id: 'categories', label: 'Danh mục' },
          { id: 'groups', label: 'Nhóm tuỳ chọn' },
        ]}
      />
      {tab === 'products' && <ProductsTab />}
      {tab === 'categories' && <CategoriesTab />}
      {tab === 'groups' && <OptionGroupsTab />}
    </div>
  );
}

function ProductsTab() {
  const qc = useQueryClient();
  const [qText, setQText] = useState('');
  const [categoryId, setCategoryId] = useState<number | undefined>(undefined);
  const [page, setPage] = useState(0);

  const prodsQ = useQuery({
    queryKey: ['admin-products', { q: qText, categoryId, page }],
    queryFn: () =>
      catalogApi.products({
        q: qText.trim() || undefined,
        categoryId,
        page,
        size: PAGE_SIZE,
      }),
  });
  const catsQ = useQuery({ queryKey: ['admin-categories'], queryFn: () => catalogApi.categories(true) });
  const groupsQ = useQuery({ queryKey: ['option-groups'], queryFn: catalogApi.optionGroups });

  const [editing, setEditing] = useState<{ id: number | null; form: ProductInput } | null>(null);
  const [pendingFile, setPendingFile] = useState<File | null>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);

  const clearPendingFile = () => {
    if (previewUrl) URL.revokeObjectURL(previewUrl);
    setPendingFile(null);
    setPreviewUrl(null);
  };

  const closeModal = () => {
    clearPendingFile();
    setEditing(null);
  };

  const handleFilePick = (file: File | undefined) => {
    if (!file) return;
    if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) {
      toast.error('Chỉ hỗ trợ ảnh định dạng JPEG, PNG hoặc WebP.');
      return;
    }
    if (file.size > 2 * 1024 * 1024) {
      toast.error('Ảnh vượt quá giới hạn 2 MB.');
      return;
    }
    if (editing?.id) {
      uploadMut.mutate({ id: editing.id, file });
    } else {
      if (previewUrl) URL.revokeObjectURL(previewUrl);
      setPendingFile(file);
      setPreviewUrl(URL.createObjectURL(file));
    }
  };

  const applySuggestion = (s: ProductSuggestion) => {
    const matchedCat =
      catsQ.data?.find((c) => c.name.toLowerCase().includes(s.categoryKeyword)) ?? catsQ.data?.[0];
    const isPastry = s.categoryKeyword === 'bánh';
    const defaultGroupIds = isPastry ? [] : (groupsQ.data?.map((g) => g.id) ?? []);
    setEditing({
      id: null,
      form: {
        name: s.name,
        slug: null,
        shortDescription: s.shortDescription,
        description: s.description,
        imageUrl: s.imageUrl,
        categoryId: matchedCat?.id ?? 1,
        basePrice: s.basePrice,
        dietaryTags: s.dietaryTags,
        flavorTags: s.flavorTags,
        caffeineMg: s.caffeineMg,
        prepSeconds: s.prepSeconds,
        optionGroupIds: defaultGroupIds,
        active: true,
      },
    });
  };

  const emptyProduct = (): ProductInput => ({
    name: '',
    slug: null,
    shortDescription: '',
    description: '',
    imageUrl: null,
    categoryId: catsQ.data?.[0]?.id ?? 1,
    basePrice: 35000,
    dietaryTags: [],
    flavorTags: [],
    caffeineMg: null,
    prepSeconds: 180,
    optionGroupIds: [],
    active: true,
  });

  const openEdit = async (id: number) => {
    try {
      const p: Product = await catalogApi.product(id);
      setEditing({
        id: p.id,
        form: {
          name: p.name,
          slug: p.slug,
          shortDescription: p.shortDescription,
          description: p.description,
          imageUrl: p.imageUrl,
          categoryId: p.categoryId,
          basePrice: p.basePrice,
          dietaryTags: p.dietaryTags,
          flavorTags: p.flavorTags,
          caffeineMg: p.caffeineMg,
          prepSeconds: p.prepSeconds,
          optionGroupIds: p.optionGroups.map((g) => g.id),
          active: p.active,
        },
      });
    } catch (e) {
      toast.error(errMsg(e));
    }
  };

  const saveMut = useMutation({
    mutationFn: async ({ id, form, file }: { id: number | null; form: ProductInput; file: File | null }) => {
      const saved = id ? await catalogApi.updateProduct(id, form) : await catalogApi.createProduct(form);
      if (!id && file) {
        await catalogApi.uploadImage(saved.id, file);
      }
      return saved;
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['admin-products'] });
      qc.invalidateQueries({ queryKey: ['products'] });
      closeModal();
      toast.success('Đã lưu món');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const delMut = useMutation({
    mutationFn: catalogApi.deleteProduct,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['admin-products'] });
      toast.success('Đã xoá món');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const uploadMut = useMutation({
    mutationFn: ({ id, file }: { id: number; file: File }) => catalogApi.uploadImage(id, file),
    onSuccess: (res) => {
      qc.invalidateQueries({ queryKey: ['admin-products'] });
      if (editing) setEditing({ ...editing, form: { ...editing.form, imageUrl: res.imageUrl } });
      toast.success('Đã tải ảnh lên');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-4">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div className="flex flex-col sm:flex-row gap-2 flex-1">
          <div className="relative flex-1 sm:max-w-xs">
            <Search className="w-4 h-4 text-roast/60 absolute left-3 top-1/2 -translate-y-1/2" />
            <Input
              aria-label="Tìm kiếm món"
              value={qText}
              onChange={(e) => {
                setQText(e.target.value);
                setPage(0);
              }}
              placeholder="Tìm theo tên hoặc mô tả món…"
              className="pl-9 pr-8"
            />
            {qText && (
              <button
                type="button"
                aria-label="Xoá từ khoá"
                onClick={() => {
                  setQText('');
                  setPage(0);
                }}
                className="absolute right-2.5 top-1/2 -translate-y-1/2 text-roast/60 hover:text-espresso"
              >
                <X className="w-4 h-4" />
              </button>
            )}
          </div>
          <Select
            aria-label="Lọc theo danh mục"
            value={categoryId ?? ''}
            onChange={(e) => {
              setCategoryId(e.target.value ? Number(e.target.value) : undefined);
              setPage(0);
            }}
            className="sm:w-48"
          >
            <option value="">Tất cả danh mục</option>
            {catsQ.data?.map((c) => (
              <option key={c.id} value={c.id}>{c.name}</option>
            ))}
          </Select>
        </div>

        <Button size="sm" onClick={() => setEditing({ id: null, form: emptyProduct() })}>
          <Plus className="w-4 h-4" />Thêm món mới
        </Button>
      </div>

      <QueryBoundary q={prodsQ}>
        {(pageData) => {
          if (pageData.content.length === 0) {
            return (
              <Card className="p-6">
                <Empty
                  title="Không tìm thấy món phù hợp"
                  hint={qText || categoryId ? 'Thử đổi từ khoá hoặc xoá bộ lọc danh mục.' : 'Bấm "Thêm món mới" để tạo món đầu tiên.'}
                >
                  {(qText || categoryId) && (
                    <Button
                      variant="secondary"
                      size="sm"
                      className="mt-3"
                      onClick={() => {
                        setQText('');
                        setCategoryId(undefined);
                        setPage(0);
                      }}
                    >
                      Xoá bộ lọc
                    </Button>
                  )}
                </Empty>
              </Card>
            );
          }

          const startIdx = pageData.page * pageData.size + 1;
          const endIdx = Math.min((pageData.page + 1) * pageData.size, pageData.totalElements);

          return (
            <div className="space-y-3">
              <Card className="overflow-x-auto">
                <table className="w-full text-sm text-left">
                  <thead className="bg-roast/5 text-roast text-xs uppercase">
                    <tr>
                      <th className="p-3">Món</th>
                      <th className="p-3">Giá gốc</th>
                      <th className="p-3">Trạng thái</th>
                      <th className="p-3 text-right">Thao tác</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-roast/10">
                    {pageData.content.map((p) => (
                      <tr key={p.id}>
                        <td className="p-3 flex items-center gap-3">
                          <ProductImage imageUrl={p.imageUrl} alt={p.name} className="w-11 h-11 rounded-xl shrink-0" />
                          <div>
                            <div className="font-semibold">{p.name}</div>
                            <div className="text-xs text-roast line-clamp-1">{p.shortDescription}</div>
                          </div>
                        </td>
                        <td className="p-3 tabular-nums font-medium">{formatVND(p.basePrice)}</td>
                        <td className="p-3">
                          <Badge className={p.available ? 'bg-sage/20 text-sage' : 'bg-brick/15 text-brick'}>
                            {p.available ? 'Đang bán' : 'Hết hàng'}
                          </Badge>
                        </td>
                        <td className="p-3 text-right whitespace-nowrap">
                          <Button variant="ghost" size="sm" onClick={() => openEdit(p.id)}><Edit3 className="w-4 h-4" /></Button>
                          <Button variant="ghost" size="sm" onClick={() => delMut.mutate(p.id)}><Trash2 className="w-4 h-4 text-brick" /></Button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </Card>

              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 text-sm text-roast">
                <span className="tabular-nums">
                  Hiển thị <b>{startIdx}–{endIdx}</b> trong tổng <b>{pageData.totalElements}</b> món
                </span>
                {pageData.totalPages > 1 && (
                  <div className="flex items-center gap-1.5 flex-wrap">
                    <Button
                      variant="secondary"
                      size="sm"
                      disabled={page === 0}
                      onClick={() => setPage((p) => Math.max(0, p - 1))}
                    >
                      <ChevronLeft className="w-4 h-4" />Trước
                    </Button>
                    {Array.from({ length: pageData.totalPages }, (_, idx) => (
                      <button
                        key={idx}
                        type="button"
                        onClick={() => setPage(idx)}
                        className={`min-w-8 h-8 px-2 rounded-lg text-xs font-semibold tabular-nums transition-colors ${
                          idx === page
                            ? 'bg-espresso text-foam'
                            : 'bg-foam border border-roast/15 text-roast hover:bg-roast/10'
                        }`}
                      >
                        {idx + 1}
                      </button>
                    ))}
                    <Button
                      variant="secondary"
                      size="sm"
                      disabled={page + 1 >= pageData.totalPages}
                      onClick={() => setPage((p) => p + 1)}
                    >
                      Sau<ChevronRight className="w-4 h-4" />
                    </Button>
                  </div>
                )}
              </div>
            </div>
          );
        }}
      </QueryBoundary>

      <Modal open={!!editing} onClose={closeModal} title={editing?.id ? 'Sửa món' : 'Thêm món mới'} wide>
        {editing && (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              saveMut.mutate({ ...editing, file: pendingFile });
            }}
            className="space-y-3"
          >
            {editing.id === null && (
              <div className="rounded-xl bg-caramel/10 border border-caramel/25 p-3 space-y-2">
                <div className="flex items-center gap-1.5 text-xs font-semibold text-espresso">
                  <Sparkles className="w-3.5 h-3.5 text-caramel" />
                  Gợi ý món nhanh (bấm để tự điền tên, mô tả, giá, hương vị & ảnh)
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {PRODUCT_SUGGESTIONS.map((s) => (
                    <button
                      key={s.name}
                      type="button"
                      onClick={() => applySuggestion(s)}
                      className={`px-2.5 py-1 rounded-lg text-xs font-medium border transition-colors ${
                        editing.form.name === s.name
                          ? 'bg-espresso text-foam border-espresso'
                          : 'bg-white text-espresso border-roast/20 hover:bg-caramel/15'
                      }`}
                    >
                      {s.name} · {formatVND(s.basePrice)}
                    </button>
                  ))}
                </div>
              </div>
            )}

            <div className="grid sm:grid-cols-2 gap-3">
              <Field label="Tên món">
                <Input
                  value={editing.form.name}
                  onChange={(e) => setEditing({ ...editing, form: { ...editing.form, name: e.target.value } })}
                  placeholder="vd: Cà phê kem phô mai"
                  required
                />
              </Field>
              <Field label="Danh mục">
                <Select
                  value={editing.form.categoryId}
                  onChange={(e) => setEditing({ ...editing, form: { ...editing.form, categoryId: Number(e.target.value) } })}
                >
                  {catsQ.data?.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
                </Select>
              </Field>
            </div>
            <div className="grid sm:grid-cols-2 gap-3">
              <div className="space-y-1.5">
                <Field label="Giá gốc (VND)">
                  <Input
                    type="number"
                    min={0}
                    step={1000}
                    value={editing.form.basePrice}
                    onChange={(e) => setEditing({ ...editing, form: { ...editing.form, basePrice: Number(e.target.value) } })}
                    required
                  />
                </Field>
                <div className="flex flex-wrap gap-1">
                  {SUGGESTED_PRICES.map((pr) => (
                    <button
                      key={pr}
                      type="button"
                      onClick={() => setEditing({ ...editing, form: { ...editing.form, basePrice: pr } })}
                      className="px-2 py-0.5 rounded bg-roast/10 hover:bg-roast/20 text-[11px] tabular-nums text-roast"
                    >
                      {formatVND(pr)}
                    </button>
                  ))}
                </div>
              </div>
              <Field label="Thời gian pha (giây)">
                <Input
                  type="number"
                  min={10}
                  value={editing.form.prepSeconds}
                  onChange={(e) => setEditing({ ...editing, form: { ...editing.form, prepSeconds: Number(e.target.value) } })}
                />
              </Field>
            </div>
            <Field label="Mô tả ngắn">
              <Input
                value={editing.form.shortDescription}
                onChange={(e) => setEditing({ ...editing, form: { ...editing.form, shortDescription: e.target.value } })}
                placeholder="1 câu ngắn gọn nổi bật hương vị món"
              />
            </Field>
            <Field label="Mô tả chi tiết">
              <Textarea rows={2} value={editing.form.description} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, description: e.target.value } })} />
            </Field>

            <div className="flex items-center gap-3">
              <ProductImage
                imageUrl={previewUrl ?? editing.form.imageUrl}
                alt={editing.form.name || 'Ảnh món'}
                className="w-16 h-16 rounded-xl shrink-0"
              />
              <div className="flex flex-wrap items-center gap-2">
                <label className="inline-flex items-center gap-2 px-3 py-2 rounded-xl border border-roast/20 bg-white text-sm cursor-pointer hover:bg-roast/5">
                  <ImagePlus className="w-4 h-4 text-caramel" />
                  <span>
                    {uploadMut.isPending
                      ? 'Đang tải…'
                      : pendingFile
                        ? `Đã chọn: ${pendingFile.name}`
                        : 'Chọn ảnh từ máy (≤ 2MB)'}
                  </span>
                  <input
                    type="file"
                    accept="image/jpeg,image/png,image/webp"
                    className="hidden"
                    onChange={(e) => {
                      handleFilePick(e.target.files?.[0]);
                      e.target.value = '';
                    }}
                  />
                </label>
                {pendingFile && (
                  <Button type="button" variant="ghost" size="sm" onClick={clearPendingFile}>
                    Bỏ file
                  </Button>
                )}
              </div>
            </div>

            <div>
              <span className="text-sm font-medium text-roast block mb-1.5">Nhóm tuỳ chọn áp dụng</span>
              <div className="flex flex-wrap gap-1.5">
                {groupsQ.data?.map((g) => {
                  const checked = editing.form.optionGroupIds.includes(g.id);
                  return (
                    <button
                      key={g.id}
                      type="button"
                      onClick={() =>
                        setEditing({
                          ...editing,
                          form: {
                            ...editing.form,
                            optionGroupIds: checked
                              ? editing.form.optionGroupIds.filter((x) => x !== g.id)
                              : [...editing.form.optionGroupIds, g.id],
                          },
                        })
                      }
                      className={`px-2.5 py-1 rounded-lg text-xs border ${checked ? 'bg-espresso text-foam border-espresso' : 'bg-white border-roast/20'}`}
                    >
                      {g.name}
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="grid sm:grid-cols-2 gap-3">
              <div>
                <span className="text-xs font-medium text-roast block mb-1">Hương vị</span>
                <div className="flex flex-wrap gap-1">
                  {FLAVORS.map((f: FlavorTag) => {
                    const checked = editing.form.flavorTags.includes(f);
                    return (
                      <button
                        key={f}
                        type="button"
                        onClick={() =>
                          setEditing({
                            ...editing,
                            form: {
                              ...editing.form,
                              flavorTags: checked
                                ? editing.form.flavorTags.filter((x) => x !== f)
                                : [...editing.form.flavorTags, f],
                            },
                          })
                        }
                        className={`px-2 py-0.5 rounded-full text-xs border ${checked ? 'bg-caramel text-white border-caramel' : 'bg-white border-roast/20'}`}
                      >
                        {FLAVOR_LABEL[f]}
                      </button>
                    );
                  })}
                </div>
              </div>
              <div>
                <span className="text-xs font-medium text-roast block mb-1">Chế độ</span>
                <div className="flex flex-wrap gap-1">
                  {DIETARY.map((d: DietaryTag) => {
                    const checked = editing.form.dietaryTags.includes(d);
                    return (
                      <button
                        key={d}
                        type="button"
                        onClick={() =>
                          setEditing({
                            ...editing,
                            form: {
                              ...editing.form,
                              dietaryTags: checked
                                ? editing.form.dietaryTags.filter((x) => x !== d)
                                : [...editing.form.dietaryTags, d],
                            },
                          })
                        }
                        className={`px-2 py-0.5 rounded-full text-xs border ${checked ? 'bg-sage text-white border-sage' : 'bg-white border-roast/20'}`}
                      >
                        {DIETARY_LABEL[d]}
                      </button>
                    );
                  })}
                </div>
              </div>
            </div>

            <div className="flex justify-end gap-2 pt-2">
              <Button type="button" variant="secondary" onClick={() => setEditing(null)}>Huỷ</Button>
              <Button type="submit" loading={saveMut.isPending}>Lưu món</Button>
            </div>
          </form>
        )}
      </Modal>
    </div>
  );
}

function CategoriesTab() {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['admin-categories'], queryFn: () => catalogApi.categories(true) });
  const [editing, setEditing] = useState<Partial<Category> & { name: string } | null>(null);

  const saveMut = useMutation({
    mutationFn: catalogApi.saveCategory,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['admin-categories'] });
      qc.invalidateQueries({ queryKey: ['categories'] });
      setEditing(null);
      toast.success('Đã lưu danh mục');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const delMut = useMutation({
    mutationFn: catalogApi.deleteCategory,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['admin-categories'] });
      toast.success('Đã xoá danh mục');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-4">
      <div className="flex justify-end">
        <Button size="sm" onClick={() => setEditing({ name: '', sortOrder: 1, active: true })}>
          <Plus className="w-4 h-4" />Thêm danh mục
        </Button>
      </div>
      <QueryBoundary q={q}>
        {(list) => (
          <Card className="divide-y divide-roast/10">
            {list.map((c) => (
              <div key={c.id} className="p-3.5 flex items-center justify-between">
                <div>
                  <span className="font-semibold">{c.name}</span>
                  <span className="text-xs text-roast ml-2">Thứ tự: {c.sortOrder}</span>
                  {!c.active && <Badge className="ml-2 bg-brick/15 text-brick">Ẩn</Badge>}
                </div>
                <div className="flex gap-1">
                  <Button variant="ghost" size="sm" onClick={() => setEditing(c)}><Edit3 className="w-4 h-4" /></Button>
                  <Button variant="ghost" size="sm" onClick={() => delMut.mutate(c.id)}><Trash2 className="w-4 h-4 text-brick" /></Button>
                </div>
              </div>
            ))}
          </Card>
        )}
      </QueryBoundary>

      <Modal open={!!editing} onClose={() => setEditing(null)} title={editing?.id ? 'Sửa danh mục' : 'Thêm danh mục'}>
        {editing && (
          <form onSubmit={(e) => { e.preventDefault(); saveMut.mutate(editing); }} className="space-y-3">
            <Field label="Tên danh mục">
              <Input value={editing.name} onChange={(e) => setEditing({ ...editing, name: e.target.value })} required />
            </Field>
            <Field label="Thứ tự hiển thị">
              <Input type="number" value={editing.sortOrder ?? 1} onChange={(e) => setEditing({ ...editing, sortOrder: Number(e.target.value) })} />
            </Field>
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={editing.active ?? true} onChange={(e) => setEditing({ ...editing, active: e.target.checked })} />
              Hiển thị trên thực đơn
            </label>
            <div className="flex justify-end gap-2">
              <Button type="button" variant="secondary" onClick={() => setEditing(null)}>Huỷ</Button>
              <Button type="submit" loading={saveMut.isPending}>Lưu</Button>
            </div>
          </form>
        )}
      </Modal>
    </div>
  );
}

function OptionGroupsTab() {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['option-groups'], queryFn: catalogApi.optionGroups });
  const [editing, setEditing] = useState<{ id: number | null; form: OptionGroupInput } | null>(null);

  const emptyGroup = (): OptionGroupInput => ({
    code: '',
    name: '',
    selectionType: 'SINGLE',
    required: false,
    minSelect: 0,
    maxSelect: 1,
    options: [{ id: null, name: '', extraPrice: 0, isDefault: false, available: true }],
  });

  const openEdit = (g: OptionGroup) =>
    setEditing({
      id: g.id,
      form: {
        code: g.code,
        name: g.name,
        selectionType: g.selectionType,
        required: g.required,
        minSelect: g.minSelect,
        maxSelect: g.maxSelect,
        options: g.options.map((o) => ({ id: o.id, name: o.name, extraPrice: o.extraPrice, isDefault: o.isDefault, available: o.available })),
      },
    });

  const saveMut = useMutation({
    mutationFn: ({ id, form }: { id: number | null; form: OptionGroupInput }) => catalogApi.saveOptionGroup(id, form),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['option-groups'] });
      setEditing(null);
      toast.success('Đã lưu nhóm tuỳ chọn');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const delMut = useMutation({
    mutationFn: catalogApi.deleteOptionGroup,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['option-groups'] });
      toast.success('Đã xoá nhóm tuỳ chọn');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-4">
      <div className="flex justify-end">
        <Button size="sm" onClick={() => setEditing({ id: null, form: emptyGroup() })}>
          <Plus className="w-4 h-4" />Thêm nhóm tuỳ chọn
        </Button>
      </div>
      <QueryBoundary q={q}>
        {(groups) => (
          <div className="grid gap-3 md:grid-cols-2">
            {groups.map((g) => (
              <Card key={g.id} className="p-4 space-y-2">
                <div className="flex items-start justify-between">
                  <div>
                    <div className="font-semibold">{g.name} <span className="text-xs font-mono text-roast">({g.code})</span></div>
                    <div className="text-xs text-roast">
                      {g.selectionType} · {g.required ? 'Bắt buộc' : 'Tuỳ chọn'} · {g.minSelect}–{g.maxSelect}
                    </div>
                  </div>
                  <div className="flex gap-1">
                    <Button variant="ghost" size="sm" onClick={() => openEdit(g)}><Edit3 className="w-4 h-4" /></Button>
                    <Button variant="ghost" size="sm" onClick={() => delMut.mutate(g.id)}><Trash2 className="w-4 h-4 text-brick" /></Button>
                  </div>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {g.options.map((o) => (
                    <Badge key={o.id} className="bg-roast/10 text-espresso">
                      {o.name}{o.extraPrice > 0 ? ` +${formatVND(o.extraPrice)}` : ''}
                    </Badge>
                  ))}
                </div>
              </Card>
            ))}
          </div>
        )}
      </QueryBoundary>

      <Modal open={!!editing} onClose={() => setEditing(null)} title={editing?.id ? 'Sửa nhóm tuỳ chọn' : 'Thêm nhóm tuỳ chọn'} wide>
        {editing && (
          <form onSubmit={(e) => { e.preventDefault(); saveMut.mutate(editing); }} className="space-y-3">
            <div className="grid sm:grid-cols-2 gap-3">
              <Field label="Mã nhóm (vd: SIZE, TOPPING)">
                <Input value={editing.form.code} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, code: e.target.value } })} required />
              </Field>
              <Field label="Tên hiển thị">
                <Input value={editing.form.name} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, name: e.target.value } })} required />
              </Field>
            </div>
            <div className="grid grid-cols-3 gap-2">
              <Field label="Kiểu chọn">
                <Select value={editing.form.selectionType} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, selectionType: e.target.value as 'SINGLE' | 'MULTI' } })}>
                  <option value="SINGLE">Chọn 1 (SINGLE)</option>
                  <option value="MULTI">Chọn nhiều (MULTI)</option>
                </Select>
              </Field>
              <Field label="Tối thiểu">
                <Input type="number" min={0} value={editing.form.minSelect} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, minSelect: Number(e.target.value) } })} />
              </Field>
              <Field label="Tối đa">
                <Input type="number" min={1} value={editing.form.maxSelect} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, maxSelect: Number(e.target.value) } })} />
              </Field>
            </div>
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={editing.form.required} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, required: e.target.checked } })} />
              Bắt buộc chọn
            </label>

            <div className="space-y-2 pt-2 border-t border-roast/10">
              <div className="flex items-center justify-between">
                <span className="text-sm font-semibold">Các lựa chọn</span>
                <Button
                  type="button"
                  size="sm"
                  variant="secondary"
                  onClick={() =>
                    setEditing({
                      ...editing,
                      form: {
                        ...editing.form,
                        options: [...editing.form.options, { id: null, name: '', extraPrice: 0, isDefault: false, available: true }],
                      },
                    })
                  }
                >
                  <Plus className="w-3.5 h-3.5" />Thêm dòng
                </Button>
              </div>
              {editing.form.options.map((o, idx) => (
                <div key={idx} className="grid grid-cols-12 gap-2 items-center">
                  <Input
                    className="col-span-5"
                    placeholder="Tên (vd: Size L)"
                    value={o.name}
                    onChange={(e) => {
                      const next = [...editing.form.options];
                      next[idx] = { ...o, name: e.target.value };
                      setEditing({ ...editing, form: { ...editing.form, options: next } });
                    }}
                    required
                  />
                  <Input
                    className="col-span-3"
                    type="number"
                    min={0}
                    step={1000}
                    placeholder="Giá thêm"
                    value={o.extraPrice}
                    onChange={(e) => {
                      const next = [...editing.form.options];
                      next[idx] = { ...o, extraPrice: Number(e.target.value) };
                      setEditing({ ...editing, form: { ...editing.form, options: next } });
                    }}
                  />
                  <label className="col-span-3 text-xs flex items-center gap-1">
                    <input
                      type="checkbox"
                      checked={o.isDefault}
                      onChange={(e) => {
                        const next = [...editing.form.options];
                        next[idx] = { ...o, isDefault: e.target.checked };
                        setEditing({ ...editing, form: { ...editing.form, options: next } });
                      }}
                    />
                    Mặc định
                  </label>
                  <button
                    type="button"
                    className="col-span-1 text-brick p-1"
                    onClick={() =>
                      setEditing({
                        ...editing,
                        form: { ...editing.form, options: editing.form.options.filter((_, i) => i !== idx) },
                      })
                    }
                  >
                    <Trash2 className="w-4 h-4" />
                  </button>
                </div>
              ))}
            </div>

            <div className="flex justify-end gap-2 pt-2">
              <Button type="button" variant="secondary" onClick={() => setEditing(null)}>Huỷ</Button>
              <Button type="submit" loading={saveMut.isPending}>Lưu nhóm</Button>
            </div>
          </form>
        )}
      </Modal>
    </div>
  );
}

