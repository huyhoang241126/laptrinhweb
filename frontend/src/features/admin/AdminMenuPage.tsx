import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Edit3, ImagePlus, Plus, Trash2 } from 'lucide-react';
import { toast } from 'sonner';
import { catalogApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { formatVND } from '@/lib/format';
import { DIETARY, DIETARY_LABEL, FLAVORS, FLAVOR_LABEL } from '@/lib/labels';
import type { Category, DietaryTag, FlavorTag, OptionGroup, OptionGroupInput, Product, ProductInput } from '@/types/api';
import { Badge, Button, Card, Field, Input, Modal, Select, Tabs, Textarea } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { ProductImage } from '@/components/ui/ProductImage';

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
  const prodsQ = useQuery({ queryKey: ['admin-products'], queryFn: () => catalogApi.products({ size: 100 }) });
  const catsQ = useQuery({ queryKey: ['admin-categories'], queryFn: () => catalogApi.categories(true) });
  const groupsQ = useQuery({ queryKey: ['option-groups'], queryFn: catalogApi.optionGroups });

  const [editing, setEditing] = useState<{ id: number | null; form: ProductInput } | null>(null);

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
    mutationFn: ({ id, form }: { id: number | null; form: ProductInput }) =>
      id ? catalogApi.updateProduct(id, form) : catalogApi.createProduct(form),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['admin-products'] });
      qc.invalidateQueries({ queryKey: ['products'] });
      setEditing(null);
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
      <div className="flex justify-end">
        <Button size="sm" onClick={() => setEditing({ id: null, form: emptyProduct() })}>
          <Plus className="w-4 h-4" />Thêm món mới
        </Button>
      </div>

      <QueryBoundary q={prodsQ}>
        {(page) => (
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
                {page.content.map((p) => (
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
        )}
      </QueryBoundary>

      <Modal open={!!editing} onClose={() => setEditing(null)} title={editing?.id ? 'Sửa món' : 'Thêm món mới'} wide>
        {editing && (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              saveMut.mutate(editing);
            }}
            className="space-y-3"
          >
            <div className="grid sm:grid-cols-2 gap-3">
              <Field label="Tên món">
                <Input value={editing.form.name} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, name: e.target.value } })} required />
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
              <Input value={editing.form.shortDescription} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, shortDescription: e.target.value } })} />
            </Field>
            <Field label="Mô tả chi tiết">
              <Textarea rows={2} value={editing.form.description} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, description: e.target.value } })} />
            </Field>

            {editing.id && (
              <div className="flex items-center gap-3">
                <ProductImage imageUrl={editing.form.imageUrl} alt={editing.form.name} className="w-16 h-16 rounded-xl shrink-0" />
                <label className="inline-flex items-center gap-2 px-3 py-2 rounded-xl border border-roast/20 bg-white text-sm cursor-pointer hover:bg-roast/5">
                  <ImagePlus className="w-4 h-4 text-caramel" />
                  <span>{uploadMut.isPending ? 'Đang tải…' : 'Tải ảnh mới (≤ 2MB)'}</span>
                  <input
                    type="file"
                    accept="image/jpeg,image/png,image/webp"
                    className="hidden"
                    onChange={(e) => {
                      const f = e.target.files?.[0];
                      if (f && editing.id) uploadMut.mutate({ id: editing.id, file: f });
                    }}
                  />
                </label>
              </div>
            )}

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

