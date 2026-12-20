import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { CheckCheck, Clock, Flame, Printer } from 'lucide-react';
import { toast } from 'sonner';
import { staffApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { formatCountdown } from '@/lib/format';
import { CHANNEL_LABEL, PREP_LABEL } from '@/lib/labels';
import type { PrepStatus } from '@/types/api';
import { Badge, Button, Card, Empty } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { CupLabelsModal } from '@/components/ui/CupLabelsModal';

function nextPrepStatus(cur: PrepStatus): PrepStatus {
  if (cur === 'QUEUED') return 'MAKING';
  if (cur === 'MAKING') return 'DONE';
  return 'MAKING';
}

export function KdsPage() {
  const qc = useQueryClient();
  const [now, setNow] = useState(Date.now());
  const [labelOrderId, setLabelOrderId] = useState<number | null>(null);

  useEffect(() => {
    const t = setInterval(() => setNow(Date.now()), 15000);
    return () => clearInterval(t);
  }, []);

  const q = useQuery({ queryKey: ['kds'], queryFn: staffApi.kdsTickets });

  const itemMut = useMutation({
    mutationFn: ({ itemId, to }: { itemId: number; to: PrepStatus }) => staffApi.kdsItem(itemId, to),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['kds'] }),
    onError: (e) => toast.error(errMsg(e)),
  });

  const bumpMut = useMutation({
    mutationFn: (orderId: number) => staffApi.bump(orderId),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['kds'] });
      qc.invalidateQueries({ queryKey: ['staff-orders'] });
      toast.success('Đã hoàn tất (Bump) ticket!');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-heading font-bold flex items-center gap-2">
            <Flame className="w-6 h-6 text-caramel" />Màn hình Bếp / Pha chế (KDS)
          </h1>
          <p className="text-sm text-roast">Sắp xếp theo hạn hoàn thành tăng dần. Chạm vào món để chuyển Chờ → Đang pha → Xong.</p>
        </div>
        <Button variant="secondary" size="sm" onClick={() => q.refetch()}>Làm mới</Button>
      </div>

      <QueryBoundary q={q}>
        {(tickets) => {
          const sorted = [...tickets].sort((a, b) => new Date(a.dueAt).getTime() - new Date(b.dueAt).getTime());
          if (sorted.length === 0) {
            return <Empty title="Quầy pha chế đang trống" hint="Các đơn đã xác nhận sẽ xuất hiện tại đây." />;
          }
          return (
            <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
              {sorted.map((t) => {
                const rush = t.priority === 'RUSH';
                return (
                  <Card
                    key={t.orderId}
                    className={`p-4 flex flex-col justify-between gap-3 ${rush ? 'border-2 border-brick bg-brick/5' : ''}`}
                  >
                    <div className="space-y-2.5">
                      <div className="flex items-start justify-between gap-2">
                        <div>
                          <div className="flex items-center gap-2">
                            <span className="font-mono font-bold text-base">{t.orderCode}</span>
                            {rush && <Badge className="bg-brick text-white">RUSH</Badge>}
                          </div>
                          <div className="text-xs text-roast mt-0.5">
                            <b>{t.label}</b> · {CHANNEL_LABEL[t.channel]}
                          </div>
                        </div>
                        <div className={`text-xs font-mono font-bold px-2 py-1 rounded-lg flex items-center gap-1 ${rush ? 'bg-brick text-white' : 'bg-roast/10 text-espresso'}`}>
                          <Clock className="w-3.5 h-3.5" />
                          {formatCountdown(t.dueAt, now)}
                        </div>
                      </div>

                      {t.orderNote && (
                        <div className="rounded-xl bg-amber-100 border border-amber-300 px-3 py-2 text-xs font-semibold text-amber-950">
                          Ghi chú đơn: {t.orderNote}
                        </div>
                      )}

                      <div className="space-y-2">
                        {t.items.map((it) => {
                          const cls =
                            it.prepStatus === 'DONE'
                              ? 'bg-sage/20 border-sage text-espresso line-through opacity-75'
                              : it.prepStatus === 'MAKING'
                              ? 'bg-orange-50 border-orange-400 text-espresso'
                              : 'bg-white border-roast/15 text-espresso';
                          return (
                            <button
                              key={it.orderItemId}
                              type="button"
                              onClick={() => itemMut.mutate({ itemId: it.orderItemId, to: nextPrepStatus(it.prepStatus) })}
                              className={`w-full text-left rounded-xl border p-2.5 transition-colors ${cls}`}
                            >
                              <div className="flex items-center justify-between gap-2">
                                <span className="font-semibold text-sm">{it.quantity}× {it.productName}</span>
                                <Badge className={it.prepStatus === 'DONE' ? 'bg-sage text-white' : it.prepStatus === 'MAKING' ? 'bg-orange-500 text-white' : 'bg-roast/10 text-roast'}>
                                  {PREP_LABEL[it.prepStatus]}
                                </Badge>
                              </div>
                              {it.options.length > 0 && (
                                <div className="text-xs text-roast mt-1">{it.options.join(' · ')}</div>
                              )}
                              {it.note && (
                                <div className="text-xs font-semibold text-brick mt-1 bg-amber-100/80 px-2 py-0.5 rounded inline-block">
                                  Lưu ý: {it.note}
                                </div>
                              )}
                            </button>
                          );
                        })}
                      </div>
                    </div>

                    <div className="flex gap-2 pt-2 border-t border-roast/10">
                      <Button variant="secondary" size="sm" onClick={() => setLabelOrderId(t.orderId)}>
                        <Printer className="w-4 h-4" />Tem ly
                      </Button>
                      <Button
                        size="sm"
                        className="flex-1 bg-sage hover:bg-sage/90 text-white"
                        loading={bumpMut.isPending}
                        onClick={() => bumpMut.mutate(t.orderId)}
                      >
                        <CheckCheck className="w-4 h-4" />Bump (Xong đơn)
                      </Button>
                    </div>
                  </Card>
                );
              })}
            </div>
          );
        }}
      </QueryBoundary>

      <CupLabelsModal orderId={labelOrderId} onClose={() => setLabelOrderId(null)} />
    </div>
  );
}

