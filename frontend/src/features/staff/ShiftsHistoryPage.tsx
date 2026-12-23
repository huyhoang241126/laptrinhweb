import { useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Search } from 'lucide-react';
import { shiftsApi } from '@/api/endpoints';
import { formatDateTime, formatVND } from '@/lib/format';
import { METHOD_LABEL } from '@/lib/labels';
import type { CashShift, PaymentMethod } from '@/types/api';
import { FeatureGate } from '@/components/ui/FeatureGate';
import { Badge, Button, Card, Empty, Field, Input, Modal } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';

export function ShiftsHistoryPage() {
  return (
    <FeatureGate feature="shifts" tier={2} title="Lịch sử ca tiền mặt">
      <ShiftsHistoryContent />
    </FeatureGate>
  );
}

function ShiftsHistoryContent() {
  const [cashierFilter, setCashierFilter] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [page, setPage] = useState(0);
  const [selectedId, setSelectedId] = useState<number | null>(null);

  const q = useQuery({
    queryKey: ['shifts', 'list', { from, to, page }],
    queryFn: () =>
      shiftsApi.list({
        from: from || undefined,
        to: to || undefined,
        page,
        size: 20,
      }),
  });

  const detailQ = useQuery({
    queryKey: ['shifts', 'detail', selectedId],
    queryFn: () => shiftsApi.get(selectedId!),
    enabled: selectedId !== null,
  });

  const filtered = useMemo(() => {
    const list = q.data?.content ?? [];
    const term = cashierFilter.trim().toLowerCase();
    if (!term) return list;
    return list.filter(
      (s) => s.cashierName.toLowerCase().includes(term) || String(s.cashierId) === term,
    );
  }, [q.data, cashierFilter]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-heading font-bold">Lịch sử ca tiền mặt</h1>
        <Button variant="secondary" size="sm" onClick={() => q.refetch()}>
          Làm mới
        </Button>
      </div>

      <Card className="p-3 grid sm:grid-cols-3 gap-3">
        <Field label="Thu ngân">
          <div className="relative">
            <Search className="w-4 h-4 text-roast/60 absolute left-3 top-1/2 -translate-y-1/2" />
            <Input
              value={cashierFilter}
              onChange={(e) => setCashierFilter(e.target.value)}
              placeholder="Tên hoặc ID thu ngân…"
              className="pl-9"
            />
          </div>
        </Field>
        <Field label="Từ ngày">
          <Input
            type="date"
            value={from}
            onChange={(e) => {
              setFrom(e.target.value);
              setPage(0);
            }}
          />
        </Field>
        <Field label="Đến ngày">
          <Input
            type="date"
            value={to}
            onChange={(e) => {
              setTo(e.target.value);
              setPage(0);
            }}
          />
        </Field>
      </Card>

      <QueryBoundary q={q}>
        {(data) =>
          filtered.length === 0 ? (
            <Empty title="Không có ca làm việc nào khớp bộ lọc" />
          ) : (
            <>
              <Card className="overflow-x-auto">
                <table className="w-full text-sm text-left">
                  <thead className="bg-roast/5 text-roast text-xs uppercase">
                    <tr>
                      <th className="p-3">Ca</th>
                      <th className="p-3">Thu ngân</th>
                      <th className="p-3">Mở / Đóng</th>
                      <th className="p-3 text-right">Đầu ca</th>
                      <th className="p-3 text-right">Dự kiến</th>
                      <th className="p-3 text-right">Thực kiểm</th>
                      <th className="p-3 text-right">Chênh lệch</th>
                      <th className="p-3">Trạng thái</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-roast/10">
                    {filtered.map((s) => (
                      <tr
                        key={s.id}
                        onClick={() => setSelectedId(s.id)}
                        className="hover:bg-caramel/5 cursor-pointer"
                      >
                        <td className="p-3 font-mono font-semibold">#{s.id}</td>
                        <td className="p-3 font-medium">{s.cashierName}</td>
                        <td className="p-3 text-xs text-roast">
                          <div>Mở: {formatDateTime(s.openedAt)}</div>
                          {s.closedAt && <div>Đóng: {formatDateTime(s.closedAt)}</div>}
                        </td>
                        <td className="p-3 text-right tabular-nums">{formatVND(s.openingFloat)}</td>
                        <td className="p-3 text-right tabular-nums font-medium">{formatVND(s.expectedCash)}</td>
                        <td className="p-3 text-right tabular-nums">{formatVND(s.countedCash)}</td>
                        <td
                          className={`p-3 text-right tabular-nums font-semibold ${
                            s.variance && s.variance !== 0 ? 'text-brick' : 'text-sage'
                          }`}
                        >
                          {s.variance === null
                            ? '—'
                            : s.variance > 0
                              ? `+${formatVND(s.variance)}`
                              : formatVND(s.variance)}
                        </td>
                        <td className="p-3">
                          <Badge className={s.status === 'OPEN' ? 'bg-sage/20 text-sage' : 'bg-roast/10 text-roast'}>
                            {s.status === 'OPEN' ? 'Đang mở' : 'Đã đóng'}
                          </Badge>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </Card>

              {data.totalPages > 1 && (
                <div className="flex items-center justify-center gap-3">
                  <Button variant="secondary" size="sm" disabled={page <= 0} onClick={() => setPage((p) => p - 1)}>
                    Trước
                  </Button>
                  <span className="text-sm text-roast">
                    Trang {data.page + 1}/{data.totalPages}
                  </span>
                  <Button
                    variant="secondary"
                    size="sm"
                    disabled={page + 1 >= data.totalPages}
                    onClick={() => setPage((p) => p + 1)}
                  >
                    Sau
                  </Button>
                </div>
              )}
            </>
          )
        }
      </QueryBoundary>

      <Modal
        open={selectedId !== null}
        onClose={() => setSelectedId(null)}
        title={detailQ.data ? `Chi tiết ca #${detailQ.data.id}` : 'Chi tiết ca'}
        wide
      >
        <QueryBoundary q={detailQ}>
          {(s: CashShift) => (
            <div className="space-y-4 text-sm">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <div className="font-semibold text-espresso">{s.cashierName}</div>
                  <div className="text-xs text-roast">
                    Mở: {formatDateTime(s.openedAt)} · Đóng: {formatDateTime(s.closedAt)}
                  </div>
                </div>
                <Badge className={s.status === 'OPEN' ? 'bg-sage/20 text-sage' : 'bg-roast/10 text-roast'}>
                  {s.status === 'OPEN' ? 'Đang mở' : 'Đã đóng'}
                </Badge>
              </div>

              <div className="grid grid-cols-2 sm:grid-cols-3 gap-2.5">
                <InfoCell label="Tiền đầu ca" value={formatVND(s.openingFloat)} />
                <InfoCell label="Thu tiền mặt" value={formatVND(s.cashIn)} />
                <InfoCell label="Hoàn tiền mặt" value={formatVND(s.cashRefunded)} />
                <InfoCell label="Tiền mặt dự kiến" value={formatVND(s.expectedCash)} />
                <InfoCell label="Tiền mặt thực kiểm" value={formatVND(s.countedCash)} />
                <InfoCell
                  label="Chênh lệch"
                  value={s.variance === null ? '—' : s.variance > 0 ? `+${formatVND(s.variance)}` : formatVND(s.variance)}
                  className={s.variance && s.variance !== 0 ? 'text-brick' : 'text-sage'}
                />
              </div>

              <div className="rounded-xl border border-roast/10 bg-white p-3 space-y-1.5">
                <div className="text-xs font-semibold uppercase text-roast">Tổng theo phương thức ({s.orderCount} đơn)</div>
                {(['CASH', 'VIETQR', 'E_WALLET'] as PaymentMethod[]).map((m) => (
                  <div key={m} className="flex justify-between">
                    <span className="text-roast">{METHOD_LABEL[m]}</span>
                    <span className="font-semibold tabular-nums">{formatVND(s.totalsByMethod?.[m] ?? 0)}</span>
                  </div>
                ))}
              </div>

              {s.note && (
                <div className="rounded-xl bg-roast/5 p-3">
                  <span className="font-medium text-espresso">Ghi chú: </span>
                  <span className="text-roast">{s.note}</span>
                </div>
              )}
            </div>
          )}
        </QueryBoundary>
      </Modal>
    </div>
  );
}

function InfoCell({ label, value, className }: { label: string; value: string; className?: string }) {
  return (
    <div className="rounded-xl bg-white border border-roast/10 p-3">
      <div className="text-xs text-roast">{label}</div>
      <div className={`font-bold tabular-nums mt-0.5 ${className ?? 'text-espresso'}`}>{value}</div>
    </div>
  );
}
