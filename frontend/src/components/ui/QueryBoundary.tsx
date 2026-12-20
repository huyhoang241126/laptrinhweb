import type { UseQueryResult } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { ApiError } from '@/api/errors';
import { Button, Spinner } from './kit';
import { Construction } from 'lucide-react';

export function FeatureUnavailable() {
  return (
    <div className="text-center py-12 text-roast">
      <Construction className="w-10 h-10 mx-auto mb-2 text-caramel" />
      <p className="font-heading text-lg text-espresso">Tính năng chưa khả dụng</p>
      <p className="text-sm">Module này chưa chạy. Vui lòng quay lại sau.</p>
    </div>
  );
}

export function ErrorBox({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  if (error instanceof ApiError && error.isFeatureUnavailable) return <FeatureUnavailable />;
  const msg = error instanceof Error ? error.message : 'Đã có lỗi xảy ra.';
  return (
    <div className="text-center py-10 text-brick" role="alert">
      <p>{msg}</p>
      {onRetry && <Button variant="secondary" size="sm" className="mt-3" onClick={onRetry}>Thử lại</Button>}
    </div>
  );
}

export function QueryBoundary<T>({ q, children }: { q: UseQueryResult<T>; children: (data: T) => ReactNode }) {
  if (q.isLoading) return <div className="flex justify-center py-12"><Spinner /></div>;
  if (q.isError) return <ErrorBox error={q.error} onRetry={() => q.refetch()} />;
  if (q.data === undefined) return null;
  return <>{children(q.data)}</>;
}
