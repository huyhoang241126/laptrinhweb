import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { ChevronRight } from 'lucide-react';
import { orderApi } from '@/api/endpoints';
import { formatDateTime, formatVND } from '@/lib/format';
import { CHANNEL_LABEL } from '@/lib/labels';
import type { OrderStatus } from '@/types/api';
import { Button, Card, Empty, Select } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { OrderStatusBadge, PaymentBadge } from '@/components/ui/StatusBadge';

export function OrdersPage() {
  const [status, setStatus] = useState<OrderStatus | ''>('');
  const [page, setPage] = useState(0);

  const q = useQuery({
    queryKey: ['my-orders', { status, page }],
    queryFn: () => orderApi.mine({ status: status || undefined, page, size: 15 }),
  });

  return (
    <div className="max-w-3xl mx-auto space-y-4">
      <div className="flex items-center justify-between gap-3">
        <h1 className="text-2xl font-heading font-bold">Đơn hàng của tôi</h1>
        <Select
          value={status}
          onChange={(e) => { setStatus(e.target.value as OrderStatus | ''); setPage(0); }}
          className="w-44"
          aria-label="Lọc trạng thái"
        >
          <option value="">Tất cả trạng thái</option>
          <option value="PENDING">Chờ xác nhận</option>
          <option value="CONFIRMED">Đã xác nhận</option>
          <option value="PREPARING">Đang pha chế</option>
          <option value="READY">Sẵn sàng</option>
          <option value="COMPLETED">Hoàn tất</option>
          <option value="CANCELLED">Đã huỷ</option>
          <option value="REJECTED">Bị từ chối</option>
        </Select>
      </div>

      <QueryBoundary q={q}>
        {(data) =>
          data.content.length === 0 ? (
            <Empty title="Chưa có đơn hàng nào" hint="Đơn hàng bạn đặt sẽ hiển thị và cập nhật tự động tại đây.">
              <Link to="/menu" className="inline-block mt-4"><Button>Đặt món ngay</Button></Link>
            </Empty>
          ) : (
            <div className="space-y-3">
              {data.content.map((o) => (
                <Link key={o.id} to={`/orders/${o.id}`} className="block">
                  <Card className="p-4 hover:border-caramel/50 transition-colors">
                    <div className="flex items-start justify-between gap-2">
                      <div>
                        <div className="flex items-center gap-2 flex-wrap">
                          <span className="font-mono font-bold text-sm">{o.code}</span>
                          <OrderStatusBadge s={o.status} />
                          <PaymentBadge s={o.paymentStatus} />
                        </div>
                        <p className="text-sm text-espresso mt-1.5">
                          {o.firstItemName}{o.itemCount > 1 ? ` và ${o.itemCount - 1} món khác` : ''}
                        </p>
                        <p className="text-xs text-roast mt-1">
                          {CHANNEL_LABEL[o.channel]}{o.tableName ? ` · ${o.tableName}` : ''} · {formatDateTime(o.createdAt)}
                        </p>
                      </div>
                      <div className="flex items-center gap-2 shrink-0">
                        <span className="font-semibold tabular-nums">{formatVND(o.total)}</span>
                        <ChevronRight className="w-4 h-4 text-roast/50" />
                      </div>
                    </div>
                  </Card>
                </Link>
              ))}

              {data.totalPages > 1 && (
                <div className="flex items-center justify-center gap-3 pt-2">
                  <Button variant="secondary" size="sm" disabled={page <= 0} onClick={() => setPage((p) => p - 1)}>Trước</Button>
                  <span className="text-sm text-roast">Trang {data.page + 1}/{data.totalPages}</span>
                  <Button variant="secondary" size="sm" disabled={page + 1 >= data.totalPages} onClick={() => setPage((p) => p + 1)}>Sau</Button>
                </div>
              )}
            </div>
          )
        }
      </QueryBoundary>
    </div>
  );
}

