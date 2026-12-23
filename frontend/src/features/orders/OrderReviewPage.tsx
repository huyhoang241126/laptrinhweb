import { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertTriangle, Camera, CheckCircle2, Star, Trash2 } from 'lucide-react';
import { toast } from 'sonner';
import { orderApi, reviewsApi } from '@/api/endpoints';
import { ApiError, errMsg, isApiError } from '@/api/errors';
import { ERROR_MESSAGES } from '@/lib/errorMessages';
import { Button, Card, Field, Select, Textarea } from '@/components/ui/kit';
import { FeatureGate } from '@/components/ui/FeatureGate';

const ALLOWED_TYPES = new Set(['image/jpeg', 'image/png', 'image/webp']);
const MAX_FILE_BYTES = 2 * 1024 * 1024;
const MAX_DIMENSION = 1600;
const MAX_PHOTOS = 3;
const MAX_COMMENT = 500;

export async function validateAndResizeImage(file: File): Promise<File> {
  if (!ALLOWED_TYPES.has(file.type)) {
    throw new ApiError(415, 'UNSUPPORTED_MEDIA_TYPE', ERROR_MESSAGES.UNSUPPORTED_MEDIA_TYPE);
  }

  if (file.size <= MAX_FILE_BYTES) {
    return file;
  }

  if (typeof document === 'undefined' || typeof Image === 'undefined' || typeof URL.createObjectURL !== 'function') {
    throw new ApiError(413, 'FILE_TOO_LARGE', ERROR_MESSAGES.FILE_TOO_LARGE);
  }

  const objectUrl = URL.createObjectURL(file);
  try {
    const img = await new Promise<HTMLImageElement>((resolve, reject) => {
      const el = new Image();
      el.onload = () => resolve(el);
      el.onerror = () => reject(new ApiError(415, 'UNSUPPORTED_MEDIA_TYPE', ERROR_MESSAGES.UNSUPPORTED_MEDIA_TYPE));
      el.src = objectUrl;
    });

    const maxSide = Math.max(img.width, img.height);
    const scale = maxSide > MAX_DIMENSION ? MAX_DIMENSION / maxSide : 1;
    const width = Math.max(1, Math.round(img.width * scale));
    const height = Math.max(1, Math.round(img.height * scale));

    const canvas = document.createElement('canvas');
    canvas.width = width;
    canvas.height = height;
    const ctx = canvas.getContext('2d');
    if (!ctx) {
      throw new ApiError(413, 'FILE_TOO_LARGE', ERROR_MESSAGES.FILE_TOO_LARGE);
    }
    ctx.drawImage(img, 0, 0, width, height);

    const outType = file.type === 'image/webp' ? 'image/webp' : 'image/jpeg';
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, outType, 0.85));
    if (!blob) {
      throw new ApiError(413, 'FILE_TOO_LARGE', ERROR_MESSAGES.FILE_TOO_LARGE);
    }
    if (blob.size > MAX_FILE_BYTES) {
      throw new ApiError(413, 'FILE_TOO_LARGE', ERROR_MESSAGES.FILE_TOO_LARGE);
    }

    const ext = outType === 'image/webp' ? 'webp' : 'jpg';
    const baseName = file.name.replace(/\.[^.]+$/, '');
    return new File([blob], `${baseName}.${ext}`, { type: outType });
  } finally {
    URL.revokeObjectURL(objectUrl);
  }
}

interface PhotoPreview {
  file: File;
  url: string;
}

export function OrderReviewPage() {
  return (
    <FeatureGate feature="reviews" tier={2} title="Đánh giá đơn hàng">
      <OrderReviewContent />
    </FeatureGate>
  );
}

function OrderReviewContent() {
  const { id } = useParams();
  const orderId = Number(id);
  const nav = useNavigate();
  const qc = useQueryClient();

  const [rating, setRating] = useState(5);
  const [productId, setProductId] = useState<string>('');
  const [comment, setComment] = useState('');
  const [photos, setPhotos] = useState<PhotoPreview[]>([]);
  const [errorText, setErrorText] = useState<string | null>(null);
  const [submitted, setSubmitted] = useState(false);

  const orderQ = useQuery({
    queryKey: ['order', orderId],
    queryFn: () => orderApi.get(orderId),
    enabled: Number.isFinite(orderId) && orderId > 0,
  });

  useEffect(() => {
    return () => {
      for (const p of photos) {
        if (typeof URL.revokeObjectURL === 'function') URL.revokeObjectURL(p.url);
      }
    };
  }, [photos]);

  const handleSelectFiles = async (fileList: FileList | null) => {
    if (!fileList || fileList.length === 0) return;
    setErrorText(null);
    const remaining = MAX_PHOTOS - photos.length;
    if (remaining <= 0) {
      setErrorText(`Chỉ được đính kèm tối đa ${MAX_PHOTOS} ảnh.`);
      return;
    }

    const picked = Array.from(fileList).slice(0, remaining);
    const next: PhotoPreview[] = [];
    for (const raw of picked) {
      try {
        const processed = await validateAndResizeImage(raw);
        const url = typeof URL.createObjectURL === 'function' ? URL.createObjectURL(processed) : '';
        next.push({ file: processed, url });
      } catch (e) {
        const msg = errMsg(e);
        setErrorText(msg);
        toast.error(msg);
      }
    }
    if (next.length > 0) {
      setPhotos((cur) => [...cur, ...next].slice(0, MAX_PHOTOS));
    }
  };

  const removePhoto = (idx: number) => {
    setPhotos((cur) => {
      const target = cur[idx];
      if (target && typeof URL.revokeObjectURL === 'function') URL.revokeObjectURL(target.url);
      return cur.filter((_, i) => i !== idx);
    });
  };

  const createMut = useMutation({
    mutationFn: async () => {
      const fd = new FormData();
      fd.append('orderId', String(orderId));
      if (productId) fd.append('productId', productId);
      fd.append('rating', String(rating));
      fd.append('comment', comment.trim());
      for (const p of photos) {
        fd.append('photos', p.file);
      }
      return reviewsApi.create(fd);
    },
    onSuccess: () => {
      setErrorText(null);
      setSubmitted(true);
      qc.invalidateQueries({ queryKey: ['reviews'] });
      toast.success('Cảm ơn bạn đã gửi đánh giá!');
    },
    onError: (e) => {
      let msg = errMsg(e);
      if (isApiError(e)) {
        if (e.code === 'REVIEW_NOT_ALLOWED') msg = ERROR_MESSAGES.REVIEW_NOT_ALLOWED;
        else if (e.code === 'REVIEW_ALREADY_EXISTS') msg = ERROR_MESSAGES.REVIEW_ALREADY_EXISTS;
        else if (e.code === 'FILE_TOO_LARGE') msg = ERROR_MESSAGES.FILE_TOO_LARGE;
        else if (e.code === 'UNSUPPORTED_MEDIA_TYPE') msg = ERROR_MESSAGES.UNSUPPORTED_MEDIA_TYPE;
      }
      setErrorText(msg);
      toast.error(msg);
    },
  });

  const handleStarKeyDown = (e: React.KeyboardEvent, starValue: number) => {
    if (e.key === 'ArrowRight' || e.key === 'ArrowUp') {
      e.preventDefault();
      setRating(Math.min(5, starValue + 1));
    } else if (e.key === 'ArrowLeft' || e.key === 'ArrowDown') {
      e.preventDefault();
      setRating(Math.max(1, starValue - 1));
    }
  };

  if (submitted) {
    return (
      <div className="max-w-lg mx-auto py-8">
        <Card className="p-6 text-center space-y-4">
          <CheckCircle2 className="w-12 h-12 text-sage mx-auto" />
          <h1 className="font-heading text-2xl font-bold">Đã gửi đánh giá</h1>
          <p className="text-sm text-roast">
            Cảm ơn bạn đã chia sẻ trải nghiệm tại Mộc Coffee. Ý kiến của bạn giúp quán phục vụ tốt hơn mỗi ngày.
          </p>
          <div className="flex justify-center gap-2 pt-2">
            <Link to={`/orders/${orderId}`}>
              <Button variant="secondary">Xem lại đơn hàng</Button>
            </Link>
            <Button onClick={() => nav('/menu')}>Về thực đơn</Button>
          </div>
        </Card>
      </div>
    );
  }

  return (
    <div className="max-w-2xl mx-auto space-y-5">
      <div>
        <h1 className="text-2xl font-heading font-bold">Đánh giá đơn hàng</h1>
        {orderQ.data && (
          <p className="text-sm text-roast mt-1">
            Đơn <strong className="font-mono">{orderQ.data.code}</strong> · {orderQ.data.items.length} món
          </p>
        )}
      </div>

      <Card className="p-6 space-y-5">
        {errorText && (
          <div role="alert" className="rounded-xl bg-brick/10 border border-brick/20 p-3 text-sm text-brick flex items-center gap-2">
            <AlertTriangle className="w-4 h-4 shrink-0" />
            <span>{errorText}</span>
          </div>
        )}

        {/* Star rating */}
        <div className="space-y-2">
          <span className="text-sm font-medium text-roast block">Mức độ hài lòng</span>
          <div
            role="radiogroup"
            aria-label="Chọn số sao đánh giá"
            className="flex items-center gap-2"
          >
            {[1, 2, 3, 4, 5].map((star) => {
              const active = star <= rating;
              const checked = star === rating;
              return (
                <button
                  key={star}
                  type="button"
                  role="radio"
                  aria-checked={checked}
                  aria-label={`${star} sao`}
                  tabIndex={checked ? 0 : -1}
                  onClick={() => setRating(star)}
                  onKeyDown={(e) => handleStarKeyDown(e, star)}
                  className="p-1.5 rounded-xl focus:outline-none focus:ring-2 focus:ring-caramel transition-transform hover:scale-110"
                >
                  <Star
                    className={`w-8 h-8 ${
                      active ? 'fill-caramel text-caramel' : 'text-roast/25'
                    }`}
                  />
                </button>
              );
            })}
            <span className="text-sm font-semibold text-espresso ml-2">{rating}/5 sao</span>
          </div>
        </div>

        {/* Optional product selector */}
        {orderQ.data && orderQ.data.items.length > 0 && (
          <Field label="Đánh giá cho món (tuỳ chọn)">
            <Select value={productId} onChange={(e) => setProductId(e.target.value)}>
              <option value="">Đánh giá chung cả đơn hàng</option>
              {orderQ.data.items.map((it) => (
                <option key={it.id} value={String(it.productId)}>
                  {it.productName}
                </option>
              ))}
            </Select>
          </Field>
        )}

        {/* Comment */}
        <Field label="Nhận xét của bạn" hint={`${comment.length}/${MAX_COMMENT} ký tự`}>
          <Textarea
            rows={4}
            maxLength={MAX_COMMENT}
            value={comment}
            onChange={(e) => setComment(e.target.value.slice(0, MAX_COMMENT))}
            placeholder="Hương vị đồ uống, thái độ phục vụ, không gian quán…"
          />
        </Field>

        {/* Photos */}
        <div className="space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-sm font-medium text-roast">
              Hình ảnh đính kèm ({photos.length}/{MAX_PHOTOS})
            </span>
            <span className="text-xs text-roast/70">JPG, PNG, WEBP · Tối đa 2MB/ảnh</span>
          </div>
          <div className="flex flex-wrap gap-3">
            {photos.map((p, idx) => (
              <div key={idx} className="relative w-24 h-24 rounded-xl overflow-hidden border border-roast/15 bg-roast/5">
                {p.url && <img src={p.url} alt={`Ảnh ${idx + 1}`} className="w-full h-full object-cover" />}
                <button
                  type="button"
                  onClick={() => removePhoto(idx)}
                  aria-label={`Xoá ảnh ${idx + 1}`}
                  className="absolute top-1 right-1 p-1 rounded-full bg-espresso/80 text-foam hover:bg-brick"
                >
                  <Trash2 className="w-3.5 h-3.5" />
                </button>
              </div>
            ))}
            {photos.length < MAX_PHOTOS && (
              <label className="w-24 h-24 rounded-xl border-2 border-dashed border-roast/20 flex flex-col items-center justify-center gap-1 text-xs text-roast hover:border-caramel cursor-pointer">
                <Camera className="w-5 h-5 text-caramel" />
                <span>Thêm ảnh</span>
                <input
                  type="file"
                  accept="image/jpeg,image/png,image/webp"
                  multiple
                  className="hidden"
                  onChange={(e) => {
                    void handleSelectFiles(e.target.files);
                    e.target.value = '';
                  }}
                />
              </label>
            )}
          </div>
        </div>

        <div className="flex justify-end gap-2 pt-2 border-t border-roast/10">
          <Button variant="secondary" type="button" onClick={() => nav(-1)}>
            Quay lại
          </Button>
          <Button
            type="button"
            loading={createMut.isPending}
            disabled={!Number.isFinite(orderId) || orderId <= 0}
            onClick={() => createMut.mutate()}
          >
            Gửi đánh giá
          </Button>
        </div>
      </Card>
    </div>
  );
}
