import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Check, X } from 'lucide-react';
import { toast } from 'sonner';
import { refundsApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { formatDateTime, formatVND } from '@/lib/format';
import { METHOD_LABEL } from '@/lib/labels';
import type { Refund, RefundStatus } from '@/types/api';
import { FeatureGate } from '@/components/ui/FeatureGate';
import { Badge, Button, Card, Empty, Field, Modal, Tabs, Textarea } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';

const REFUND_STATUS_LABEL: Record<RefundStatus, string> = {
  REQUESTED: 'Chờ duyệt',
  APPROVED: 'Đã duyệt',
  REJECTED: 'Từ chối',
  PROCESSED: 'Đã hoàn tiền',
};

const REFUND_STATUS_COLOR: Record<RefundStatus, string> = {
  REQUESTED: 'bg-amber-100 text-amber-800',
  APPROVED: 'bg-sky-100 text-sky-800',
  REJECTED: 'bg-brick/15 text-brick',
  PROCESSED: 'bg-sage/20 text-sage',
};

export function RefundsPage() {
  return (
    <FeatureGate feature="refunds" tier={2} title="Hoàn tiền">
      <RefundsContent />
    </FeatureGate>
  );
}

function RefundsContent() {
  const qc = useQueryClient();
  const [tab, setTab] = useState<'PENDING' | 'HISTORY'>('PENDING');
  const [page, setPage] = useState(0);

  const [actionTarget, setActionTarget] = useState<{ refund: Refund; mode: 'approve' | 'reject' } | null>(null);
  const [note, setNote] = useState('');
  const [noteError, setNoteError] = useState<string | null>(null);

  const q = useQuery({
    queryKey: ['refunds', tab, page],
    queryFn: () =>
      refundsApi.list({
        status: tab === 'PENDING' ? 'REQUESTED' : undefined,
        page,
        size: 20,
      }),
  });

  const approveMut = useMutation({
    mutationFn: ({ id, decisionNote }: { id: number; decisionNote: string | null }) =>
      refundsApi.approve(id, decisionNote),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['refunds'] });
      setActionTarget(null);
      setNote('');
      setNoteError(null);
      toast.success('Đã duyệt yêu cầu hoàn tiền');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const rejectMut = useMutation({
    mutationFn: ({ id, decisionNote }: { id: number; decisionNote: string }) =>
      refundsApi.reject(id, decisionNote),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['refunds'] });
      setActionTarget(null);
      setNote('');
      setNoteError(null);
      toast.success('Đã từ chối yêu cầu hoàn tiền');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const handleConfirm = (e: React.FormEvent) => {
    e.preventDefault();
    if (!actionTarget) return;
    if (actionTarget.mode === 'reject') {
      if (!note.trim()) {
        setNoteError('Vui lòng nhập lý do từ chối hoàn tiền.');
        return;
      }
      rejectMut.mutate({ id: actionTarget.refund.id, decisionNote: note.trim() });
    } else {
      approveMut.mutate({ id: actionTarget.refund.id, decisionNote: note.trim() || null });
    }
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-heading font-bold">Hoàn tiền</h1>
        <Button variant="secondary" size="sm" onClick={() => q.refetch()}>
          Làm mới
        </Button>
      </div>

      <Tabs
        value={tab}
        onChange={(t) => {
          setTab(t);
          setPage(0);
        }}
        tabs={[
          { id: 'PENDING', label: 'Chờ duyệt' },
          { id: 'HISTORY', label: 'Lịch sử' },
        ]}
      />

      <QueryBoundary q={q}>
        {(data) => {
          const items =
            tab === 'HISTORY'
              ? data.content.filter((r) => r.status !== 'REQUESTED')
              : data.content;

          if (items.length === 0) {
            return (
              <Empty
                title={tab === 'PENDING' ? 'Không có yêu cầu hoàn tiền nào đang chờ duyệt' : 'Chưa có lịch sử hoàn tiền'}
              />
            );
          }

          return (
            <>
              <div className="space-y-3">
                {items.map((r) => (
                  <Card key={r.id} className="p-4 flex flex-wrap items-start justify-between gap-4">
                    <div className="space-y-1.5 min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="font-mono font-bold text-espresso">{r.orderCode}</span>
                        <Badge className={REFUND_STATUS_COLOR[r.status]}>{REFUND_STATUS_LABEL[r.status]}</Badge>
                        <Badge>{METHOD_LABEL[r.method]}</Badge>
                      </div>
                      <div className="text-sm text-espresso">
                        Lý do: <span className="text-roast">{r.reason}</span>
                      </div>
                      <div className="text-xs text-roast">
                        Yêu cầu bởi <b>{r.requestedBy.name}</b> · {formatDateTime(r.createdAt)}
                      </div>
                      {r.decidedBy && (
                        <div className="text-xs text-roast">
                          Xử lý bởi <b>{r.decidedBy.name}</b> · {formatDateTime(r.decidedAt)}
                          {r.decisionNote ? ` — "${r.decisionNote}"` : ''}
                        </div>
                      )}
                    </div>

                    <div className="flex flex-col items-end gap-2 shrink-0">
                      <span className="font-heading font-bold text-lg text-caramel tabular-nums">
                        {formatVND(r.amount)}
                      </span>
                      {r.status === 'REQUESTED' && (
                        <div className="flex gap-2">
                          <Button
                            size="sm"
                            variant="danger"
                            onClick={() => {
                              setActionTarget({ refund: r, mode: 'reject' });
                              setNote('');
                              setNoteError(null);
                            }}
                          >
                            <X className="w-4 h-4" />
                            Từ chối
                          </Button>
                          <Button
                            size="sm"
                            onClick={() => {
                              setActionTarget({ refund: r, mode: 'approve' });
                              setNote('');
                              setNoteError(null);
                            }}
                          >
                            <Check className="w-4 h-4" />
                            Duyệt
                          </Button>
                        </div>
                      )}
                    </div>
                  </Card>
                ))}
              </div>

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
          );
        }}
      </QueryBoundary>

      <Modal
        open={actionTarget !== null}
        onClose={() => setActionTarget(null)}
        title={
          actionTarget?.mode === 'reject'
            ? `Từ chối hoàn tiền — ${actionTarget.refund.orderCode}`
            : `Duyệt hoàn tiền — ${actionTarget?.refund.orderCode ?? ''}`
        }
      >
        <form onSubmit={handleConfirm} className="space-y-4">
          {actionTarget && (
            <div className="rounded-xl bg-roast/5 p-3 text-sm flex justify-between">
              <span className="text-roast">Số tiền hoàn</span>
              <span className="font-bold text-caramel tabular-nums">{formatVND(actionTarget.refund.amount)}</span>
            </div>
          )}

          <Field
            label={actionTarget?.mode === 'reject' ? 'Lý do từ chối (bắt buộc)' : 'Ghi chú (tuỳ chọn)'}
            error={noteError ?? undefined}
          >
            <Textarea
              aria-label={actionTarget?.mode === 'reject' ? 'Lý do từ chối' : 'Ghi chú duyệt'}
              rows={3}
              value={note}
              onChange={(e) => {
                setNote(e.target.value);
                setNoteError(null);
              }}
              placeholder={
                actionTarget?.mode === 'reject'
                  ? 'Nhập lý do từ chối yêu cầu hoàn tiền…'
                  : 'Ghi chú thêm (nếu có)…'
              }
            />
          </Field>

          <div className="flex justify-end gap-2">
            <Button type="button" variant="secondary" onClick={() => setActionTarget(null)}>
              Huỷ
            </Button>
            <Button
              type="submit"
              variant={actionTarget?.mode === 'reject' ? 'danger' : 'primary'}
              loading={approveMut.isPending || rejectMut.isPending}
            >
              {actionTarget?.mode === 'reject' ? 'Xác nhận từ chối' : 'Xác nhận duyệt'}
            </Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
