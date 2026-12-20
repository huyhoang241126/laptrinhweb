import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Search } from 'lucide-react';
import { toast } from 'sonner';
import { catalogApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { formatVND } from '@/lib/format';
import { Badge, Card, Input, Tabs } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';

export function MenuTogglePage() {
  const qc = useQueryClient();
  const [tab, setTab] = useState<'products' | 'options'>('products');
  const [qText, setQText] = useState('');

  const prodsQ = useQuery({
    queryKey: ['toggle-products', qText],
    queryFn: () => catalogApi.products({ q: qText.trim() || undefined, size: 100 }),
  });
  const groupsQ = useQuery({
    queryKey: ['option-groups'],
    queryFn: catalogApi.optionGroups,
  });

  const prodMut = useMutation({
    mutationFn: ({ id, available }: { id: number; available: boolean }) => catalogApi.setAvailable(id, available),
    onSuccess: (p) => {
      qc.invalidateQueries({ queryKey: ['toggle-products'] });
      qc.invalidateQueries({ queryKey: ['products'] });
      toast.success(`${p.name}: ${p.available ? 'Còn hàng' : 'Đã tắt (Hết hàng)'}`);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const optMut = useMutation({
    mutationFn: ({ id, available }: { id: number; available: boolean }) => catalogApi.setOptionAvailable(id, available),
    onSuccess: (o) => {
      qc.invalidateQueries({ queryKey: ['option-groups'] });
      qc.invalidateQueries({ queryKey: ['products'] });
      toast.success(`${o.name}: ${o.available ? 'Còn' : 'Hết'}`);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-heading font-bold">Bật / tắt nhanh hết món</h1>
          <p className="text-sm text-roast">Thay đổi có hiệu lực ngay lập tức trên thực đơn khách và POS.</p>
        </div>
        {tab === 'products' && (
          <div className="relative w-full sm:w-64">
            <Search className="w-4 h-4 text-roast/60 absolute left-3 top-1/2 -translate-y-1/2" />
            <Input value={qText} onChange={(e) => setQText(e.target.value)} placeholder="Tìm tên món…" className="pl-9" />
          </div>
        )}
      </div>

      <Tabs
        value={tab}
        onChange={setTab}
        tabs={[
          { id: 'products', label: 'Đồ uống / Món' },
          { id: 'options', label: 'Topping / Tuỳ chọn' },
        ]}
      />

      {tab === 'products' ? (
        <QueryBoundary q={prodsQ}>
          {(page) => (
            <div className="grid gap-2.5 sm:grid-cols-2 lg:grid-cols-3">
              {page.content.map((p) => (
                <Card key={p.id} className="p-3.5 flex items-center justify-between gap-3">
                  <div className="min-w-0">
                    <div className="font-medium text-sm truncate">{p.name}</div>
                    <div className="text-xs text-roast tabular-nums">{formatVND(p.basePrice)}</div>
                  </div>
                  <button
                    type="button"
                    disabled={prodMut.isPending}
                    onClick={() => prodMut.mutate({ id: p.id, available: !p.available })}
                    className={`px-3 py-1.5 rounded-full text-xs font-semibold transition-colors shrink-0 ${
                      p.available ? 'bg-sage text-white' : 'bg-brick/15 text-brick'
                    }`}
                  >
                    {p.available ? 'Còn hàng' : 'Hết hàng'}
                  </button>
                </Card>
              ))}
            </div>
          )}
        </QueryBoundary>
      ) : (
        <QueryBoundary q={groupsQ}>
          {(groups) => (
            <div className="space-y-4">
              {groups.map((g) => (
                <Card key={g.id} className="p-4 space-y-3">
                  <div className="flex items-center gap-2">
                    <h2 className="font-heading font-semibold text-base">{g.name}</h2>
                    <Badge>{g.code}</Badge>
                  </div>
                  <div className="grid gap-2 sm:grid-cols-2 md:grid-cols-3">
                    {g.options.map((o) => (
                      <div key={o.id} className="flex items-center justify-between gap-2 rounded-xl border border-roast/10 bg-white px-3 py-2 text-sm">
                        <span>{o.name}</span>
                        <button
                          type="button"
                          disabled={optMut.isPending}
                          onClick={() => optMut.mutate({ id: o.id, available: !o.available })}
                          className={`px-2.5 py-1 rounded-full text-xs font-semibold ${
                            o.available ? 'bg-sage text-white' : 'bg-brick/15 text-brick'
                          }`}
                        >
                          {o.available ? 'Còn' : 'Hết'}
                        </button>
                      </div>
                    ))}
                  </div>
                </Card>
              ))}
            </div>
          )}
        </QueryBoundary>
      )}
    </div>
  );
}

