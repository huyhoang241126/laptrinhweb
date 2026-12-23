import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { CheckCircle2, Eye, EyeOff, MessageSquareReply, Star, UserCheck } from 'lucide-react';
import { toast } from 'sonner';
import { reviewsApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { formatDateTime } from '@/lib/format';
import type { Review, ReviewCase } from '@/types/api';
import { FeatureGate } from '@/components/ui/FeatureGate';
import { Badge, Button, Card, Empty, Field, Modal, Select, Tabs, Textarea } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';

const CASE_STATUS_LABEL: Record<ReviewCase['status'], string> = {
  OPEN: 'Mới',
  IN_PROGRESS: 'Đang xử lý',
  RESOLVED: 'Đã xử lý',
};

const CASE_STATUS_COLOR: Record<ReviewCase['status'], string> = {
  OPEN: 'bg-brick/15 text-brick',
  IN_PROGRESS: 'bg-amber-100 text-amber-800',
  RESOLVED: 'bg-sage/20 text-sage',
};

export function ReviewsModerationPage() {
  return (
    <FeatureGate feature="reviews" tier={2} title="Xử lý đánh giá">
      <ReviewsModerationContent />
    </FeatureGate>
  );
}

function ReviewsModerationContent() {
  const qc = useQueryClient();
  const [tab, setTab] = useState<'CASES' | 'ALL'>('CASES');
  const [maxRating, setMaxRating] = useState<string>('');
  const [hiddenFilter, setHiddenFilter] = useState<string>('');
  const [page, setPage] = useState(0);

  const [replyTarget, setReplyTarget] = useState<{ reviewId: number; title: string; existing?: string | null } | null>(null);
  const [replyText, setReplyText] = useState('');

  const [resolveTarget, setResolveTarget] = useState<ReviewCase | null>(null);
  const [resolutionNote, setResolutionNote] = useState('');

  const [hideTarget, setHideTarget] = useState<{ reviewId: number; hidden: boolean; label: string } | null>(null);

  const casesQ = useQuery({
    queryKey: ['review-cases'],
    queryFn: () => reviewsApi.cases(),
    enabled: tab === 'CASES',
  });

  const allReviewsQ = useQuery({
    queryKey: ['admin-reviews', { maxRating, hiddenFilter, page }],
    queryFn: () =>
      reviewsApi.adminList({
        maxRating: maxRating ? Number(maxRating) : undefined,
        hidden: hiddenFilter === '' ? undefined : hiddenFilter === 'true',
        page,
        size: 20,
      }),
  });

  const reviewById = useMemo(() => {
    const m = new Map<number, Review>();
    allReviewsQ.data?.content.forEach((r) => m.set(r.id, r));
    return m;
  }, [allReviewsQ.data]);

  const invalidate = () => {
    qc.invalidateQueries({ queryKey: ['review-cases'] });
    qc.invalidateQueries({ queryKey: ['admin-reviews'] });
  };

  const updateCaseMut = useMutation({
    mutationFn: ({ id, status, note }: { id: number; status: ReviewCase['status']; note?: string | null }) =>
      reviewsApi.updateCase(id, { status, resolutionNote: note ?? null }),
    onSuccess: () => {
      invalidate();
      setResolveTarget(null);
      setResolutionNote('');
      toast.success('Đã cập nhật trạng thái xử lý');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const replyMut = useMutation({
    mutationFn: ({ reviewId, reply }: { reviewId: number; reply: string }) =>
      reviewsApi.reply(reviewId, reply),
    onSuccess: () => {
      invalidate();
      setReplyTarget(null);
      setReplyText('');
      toast.success('Đã gửi phản hồi đánh giá');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const hideMut = useMutation({
    mutationFn: ({ reviewId, hidden }: { reviewId: number; hidden: boolean }) =>
      reviewsApi.setHidden(reviewId, hidden),
    onSuccess: (_, vars) => {
      invalidate();
      setHideTarget(null);
      toast.success(vars.hidden ? 'Đã ẩn đánh giá' : 'Đã hiện lại đánh giá');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-heading font-bold">Xử lý đánh giá</h1>
        <Button
          variant="secondary"
          size="sm"
          onClick={() => {
            casesQ.refetch();
            allReviewsQ.refetch();
          }}
        >
          Làm mới
        </Button>
      </div>

      <Tabs
        value={tab}
        onChange={setTab}
        tabs={[
          { id: 'CASES', label: 'Cần xử lý' },
          { id: 'ALL', label: 'Tất cả' },
        ]}
      />

      {tab === 'CASES' ? (
        <QueryBoundary q={casesQ}>
          {(cases) => {
            const activeCases = cases.filter((c) => c.status === 'OPEN' || c.status === 'IN_PROGRESS');
            if (activeCases.length === 0) {
              return <Empty title="Không có đánh giá nào cần xử lý" hint="Các đánh giá thấp (1–3 sao) sẽ xuất hiện tại đây." />;
            }
            return (
              <div className="space-y-3">
                {activeCases.map((c) => {
                  const fullReview = reviewById.get(c.reviewId);
                  return (
                    <Card key={c.id} className="p-4 space-y-3">
                      <div className="flex flex-wrap items-start justify-between gap-2">
                        <div className="space-y-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <StarRow rating={c.rating} />
                            <Badge className={CASE_STATUS_COLOR[c.status]}>{CASE_STATUS_LABEL[c.status]}</Badge>
                            <span className="font-mono text-xs font-semibold text-roast">{c.orderCode}</span>
                          </div>
                          <div className="text-sm font-semibold text-espresso">
                            {c.customerName}
                            <span className="font-normal text-xs text-roast ml-2">{formatDateTime(c.createdAt)}</span>
                          </div>
                        </div>
                        {c.assigneeName && (
                          <Badge className="bg-caramel/15 text-roast">Phụ trách: {c.assigneeName}</Badge>
                        )}
                      </div>

                      <p className="text-sm text-espresso">{c.comment}</p>

                      {fullReview && fullReview.photoUrls.length > 0 && (
                        <div className="flex flex-wrap gap-2">
                          {fullReview.photoUrls.map((url, idx) => (
                            <img
                              key={idx}
                              src={url}
                              alt={`Ảnh đánh giá ${idx + 1}`}
                              className="w-20 h-20 rounded-xl object-cover border border-roast/10"
                            />
                          ))}
                        </div>
                      )}

                      {fullReview?.ownerReply && (
                        <div className="rounded-xl bg-roast/5 p-2.5 text-xs text-roast">
                          <b className="text-espresso">Phản hồi quán:</b> {fullReview.ownerReply}
                        </div>
                      )}

                      <div className="flex flex-wrap gap-2 pt-1">
                        {c.status === 'OPEN' && (
                          <Button
                            size="sm"
                            variant="secondary"
                            loading={updateCaseMut.isPending}
                            onClick={() => updateCaseMut.mutate({ id: c.id, status: 'IN_PROGRESS' })}
                          >
                            <UserCheck className="w-4 h-4" />
                            Nhận xử lý
                          </Button>
                        )}
                        <Button
                          size="sm"
                          variant="secondary"
                          onClick={() => {
                            setReplyTarget({
                              reviewId: c.reviewId,
                              title: `Trả lời ${c.customerName} (${c.orderCode})`,
                              existing: fullReview?.ownerReply,
                            });
                            setReplyText(fullReview?.ownerReply ?? '');
                          }}
                        >
                          <MessageSquareReply className="w-4 h-4" />
                          Trả lời
                        </Button>
                        <Button
                          size="sm"
                          onClick={() => {
                            setResolveTarget(c);
                            setResolutionNote('');
                          }}
                        >
                          <CheckCircle2 className="w-4 h-4" />
                          Đã xử lý
                        </Button>
                        <Button
                          size="sm"
                          variant="danger"
                          onClick={() =>
                            setHideTarget({
                              reviewId: c.reviewId,
                              hidden: true,
                              label: `đánh giá của ${c.customerName} (${c.orderCode})`,
                            })
                          }
                        >
                          <EyeOff className="w-4 h-4" />
                          Ẩn đánh giá
                        </Button>
                      </div>
                    </Card>
                  );
                })}
              </div>
            );
          }}
        </QueryBoundary>
      ) : (
        <div className="space-y-4">
          <Card className="p-3 grid sm:grid-cols-2 gap-3">
            <Field label="Số sao tối đa">
              <Select
                value={maxRating}
                onChange={(e) => {
                  setMaxRating(e.target.value);
                  setPage(0);
                }}
              >
                <option value="">Tất cả mức sao</option>
                <option value="1">1 sao</option>
                <option value="2">Từ 2 sao trở xuống</option>
                <option value="3">Từ 3 sao trở xuống</option>
                <option value="4">Từ 4 sao trở xuống</option>
                <option value="5">Tất cả (≤ 5 sao)</option>
              </Select>
            </Field>
            <Field label="Hiển thị">
              <Select
                value={hiddenFilter}
                onChange={(e) => {
                  setHiddenFilter(e.target.value);
                  setPage(0);
                }}
              >
                <option value="">Tất cả</option>
                <option value="false">Đang hiển thị</option>
                <option value="true">Đã ẩn</option>
              </Select>
            </Field>
          </Card>

          <QueryBoundary q={allReviewsQ}>
            {(data) =>
              data.content.length === 0 ? (
                <Empty title="Không có đánh giá nào khớp bộ lọc" />
              ) : (
                <>
                  <div className="space-y-3">
                    {data.content.map((r) => (
                      <Card key={r.id} className="p-4 space-y-2.5">
                        <div className="flex flex-wrap items-center justify-between gap-2">
                          <div className="flex items-center gap-2 flex-wrap">
                            <StarRow rating={r.rating} />
                            <span className="font-semibold text-sm text-espresso">{r.userName}</span>
                            <span className="text-xs text-roast">Đơn #{r.orderId} · {formatDateTime(r.createdAt)}</span>
                            {r.hidden && <Badge className="bg-brick/15 text-brick">Đã ẩn</Badge>}
                          </div>
                          <div className="flex gap-2">
                            <Button
                              size="sm"
                              variant="secondary"
                              onClick={() => {
                                setReplyTarget({
                                  reviewId: r.id,
                                  title: `Trả lời ${r.userName}`,
                                  existing: r.ownerReply,
                                });
                                setReplyText(r.ownerReply ?? '');
                              }}
                            >
                              <MessageSquareReply className="w-4 h-4" />
                              Trả lời
                            </Button>
                            <Button
                              size="sm"
                              variant={r.hidden ? 'secondary' : 'danger'}
                              onClick={() =>
                                setHideTarget({
                                  reviewId: r.id,
                                  hidden: !r.hidden,
                                  label: `đánh giá của ${r.userName}`,
                                })
                              }
                            >
                              {r.hidden ? <Eye className="w-4 h-4" /> : <EyeOff className="w-4 h-4" />}
                              {r.hidden ? 'Hiện lại' : 'Ẩn đánh giá'}
                            </Button>
                          </div>
                        </div>

                        <p className="text-sm text-espresso">{r.comment}</p>

                        {r.photoUrls.length > 0 && (
                          <div className="flex flex-wrap gap-2">
                            {r.photoUrls.map((url, idx) => (
                              <img
                                key={idx}
                                src={url}
                                alt={`Ảnh đánh giá ${idx + 1}`}
                                className="w-20 h-20 rounded-xl object-cover border border-roast/10"
                              />
                            ))}
                          </div>
                        )}

                        {r.ownerReply && (
                          <div className="rounded-xl bg-roast/5 p-2.5 text-xs text-roast">
                            <b className="text-espresso">Phản hồi quán:</b> {r.ownerReply}
                          </div>
                        )}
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
              )
            }
          </QueryBoundary>
        </div>
      )}

      {/* Reply modal */}
      <Modal
        open={replyTarget !== null}
        onClose={() => setReplyTarget(null)}
        title={replyTarget?.title ?? 'Trả lời đánh giá'}
      >
        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (!replyTarget || !replyText.trim()) return;
            replyMut.mutate({ reviewId: replyTarget.reviewId, reply: replyText.trim() });
          }}
          className="space-y-4"
        >
          <Field label="Nội dung phản hồi">
            <Textarea
              rows={4}
              value={replyText}
              onChange={(e) => setReplyText(e.target.value)}
              placeholder="Cảm ơn quý khách đã góp ý…"
              required
            />
          </Field>
          <div className="flex justify-end gap-2">
            <Button type="button" variant="secondary" onClick={() => setReplyTarget(null)}>
              Huỷ
            </Button>
            <Button type="submit" disabled={!replyText.trim()} loading={replyMut.isPending}>
              Gửi phản hồi
            </Button>
          </div>
        </form>
      </Modal>

      {/* Resolve case modal */}
      <Modal
        open={resolveTarget !== null}
        onClose={() => setResolveTarget(null)}
        title={`Đánh dấu đã xử lý — ${resolveTarget?.orderCode ?? ''}`}
      >
        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (!resolveTarget) return;
            updateCaseMut.mutate({
              id: resolveTarget.id,
              status: 'RESOLVED',
              note: resolutionNote.trim() || null,
            });
          }}
          className="space-y-4"
        >
          <Field label="Ghi chú kết quả xử lý">
            <Textarea
              rows={3}
              value={resolutionNote}
              onChange={(e) => setResolutionNote(e.target.value)}
              placeholder="vd: Đã gọi xin lỗi khách và gửi voucher giảm giá"
            />
          </Field>
          <div className="flex justify-end gap-2">
            <Button type="button" variant="secondary" onClick={() => setResolveTarget(null)}>
              Huỷ
            </Button>
            <Button type="submit" loading={updateCaseMut.isPending}>
              Xác nhận đã xử lý
            </Button>
          </div>
        </form>
      </Modal>

      {/* Hide/unhide confirmation modal */}
      <Modal
        open={hideTarget !== null}
        onClose={() => setHideTarget(null)}
        title={hideTarget?.hidden ? 'Xác nhận ẩn đánh giá' : 'Xác nhận hiện lại đánh giá'}
      >
        <div className="space-y-4">
          <p className="text-sm text-roast">
            Bạn có chắc muốn {hideTarget?.hidden ? 'ẩn' : 'hiện lại'} {hideTarget?.label}?
          </p>
          <div className="flex justify-end gap-2">
            <Button type="button" variant="secondary" onClick={() => setHideTarget(null)}>
              Huỷ
            </Button>
            <Button
              type="button"
              variant={hideTarget?.hidden ? 'danger' : 'primary'}
              loading={hideMut.isPending}
              onClick={() => hideTarget && hideMut.mutate({ reviewId: hideTarget.reviewId, hidden: hideTarget.hidden })}
            >
              Xác nhận
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  );
}

function StarRow({ rating }: { rating: number }) {
  return (
    <span className="inline-flex items-center gap-0.5 text-amber-500" aria-label={`${rating} sao`}>
      {Array.from({ length: 5 }, (_, i) => (
        <Star
          key={i}
          className={`w-4 h-4 ${i < rating ? 'fill-amber-400 text-amber-500' : 'text-roast/20'}`}
        />
      ))}
    </span>
  );
}
