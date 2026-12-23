import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { MessageSquare, Star, X } from 'lucide-react';
import { reviewsApi } from '@/api/endpoints';
import { formatDateTime } from '@/lib/format';
import { Button, Spinner } from '@/components/ui/kit';
import { useFeatures } from '@/components/ui/FeatureGate';

export function ProductReviewsSection({ productId }: { productId: number }) {
  const [page, setPage] = useState(0);
  const [lightboxUrl, setLightboxUrl] = useState<string | null>(null);

  const featuresQ = useFeatures();
  const reviewsEnabled = featuresQ.data?.features.reviews !== false;

  const reviewsQ = useQuery({
    queryKey: ['product-reviews', productId, page],
    queryFn: () => reviewsApi.list(productId, page, 5),
    enabled: reviewsEnabled,
  });

  if (!reviewsEnabled) {
    return null;
  }

  return (
    <div className="space-y-3 pt-4 border-t border-roast/10">
      <div className="flex items-center justify-between">
        <h3 className="font-heading font-semibold text-base flex items-center gap-1.5">
          <MessageSquare className="w-4 h-4 text-caramel" />
          Đánh giá từ khách hàng
          {reviewsQ.data && (
            <span className="text-xs font-normal text-roast/70">({reviewsQ.data.totalElements})</span>
          )}
        </h3>
      </div>

      {reviewsQ.isLoading ? (
        <div className="flex justify-center py-4">
          <Spinner className="w-5 h-5" />
        </div>
      ) : !reviewsQ.data || reviewsQ.data.content.length === 0 ? (
        <p className="text-xs text-roast/70 py-2">Chưa có đánh giá nào cho món này.</p>
      ) : (
        <div className="space-y-3">
          {reviewsQ.data.content.map((r) => (
            <div key={r.id} className="rounded-xl border border-roast/10 bg-white p-3 space-y-2">
              <div className="flex items-center justify-between gap-2">
                <span className="font-medium text-sm text-espresso">{r.userName}</span>
                <span className="text-[11px] text-roast/70">{formatDateTime(r.createdAt)}</span>
              </div>
              <div className="flex items-center gap-0.5" aria-label={`${r.rating} sao`}>
                {[1, 2, 3, 4, 5].map((s) => (
                  <Star
                    key={s}
                    className={`w-3.5 h-3.5 ${s <= r.rating ? 'fill-caramel text-caramel' : 'text-roast/20'}`}
                  />
                ))}
              </div>
              {r.comment && <p className="text-sm text-roast">{r.comment}</p>}
              {r.photoUrls.length > 0 && (
                <div className="flex flex-wrap gap-2 pt-1">
                  {r.photoUrls.map((url, idx) => (
                    <button
                      key={idx}
                      type="button"
                      onClick={() => setLightboxUrl(url)}
                      className="w-16 h-16 rounded-lg overflow-hidden border border-roast/15 hover:opacity-90"
                    >
                      <img src={url} alt={`Ảnh đánh giá ${idx + 1}`} className="w-full h-full object-cover" />
                    </button>
                  ))}
                </div>
              )}
              {r.ownerReply && (
                <div className="rounded-lg bg-caramel/10 p-2.5 text-xs space-y-0.5">
                  <div className="font-semibold text-espresso">
                    Phản hồi của quán
                    {r.repliedAt && (
                      <span className="font-normal text-roast/70 ml-1.5">· {formatDateTime(r.repliedAt)}</span>
                    )}
                  </div>
                  <p className="text-roast">{r.ownerReply}</p>
                </div>
              )}
            </div>
          ))}

          {reviewsQ.data.totalPages > 1 && (
            <div className="flex items-center justify-center gap-2 pt-1">
              <Button
                variant="secondary"
                size="sm"
                disabled={page <= 0}
                onClick={() => setPage((p) => Math.max(0, p - 1))}
              >
                Trước
              </Button>
              <span className="text-xs text-roast tabular-nums">
                {reviewsQ.data.page + 1} / {reviewsQ.data.totalPages}
              </span>
              <Button
                variant="secondary"
                size="sm"
                disabled={page + 1 >= reviewsQ.data.totalPages}
                onClick={() => setPage((p) => p + 1)}
              >
                Sau
              </Button>
            </div>
          )}
        </div>
      )}

      {lightboxUrl && (
        <div
          role="dialog"
          aria-label="Phóng to ảnh đánh giá"
          className="fixed inset-0 z-[90] bg-espresso/85 flex items-center justify-center p-4"
          onClick={() => setLightboxUrl(null)}
        >
          <button
            type="button"
            aria-label="Đóng ảnh"
            onClick={() => setLightboxUrl(null)}
            className="absolute top-4 right-4 p-2 rounded-full bg-white/15 text-white hover:bg-white/25"
          >
            <X className="w-5 h-5" />
          </button>
          <img
            src={lightboxUrl}
            alt="Ảnh đánh giá phóng to"
            className="max-w-full max-h-[85vh] rounded-xl object-contain"
            onClick={(e) => e.stopPropagation()}
          />
        </div>
      )}
    </div>
  );
}
