import { useQuery } from '@tanstack/react-query';
import { Construction } from 'lucide-react';
import { systemApi } from '@/api/endpoints';
import type { SystemFeatures } from '@/types/api';
import { Badge, Card, Spinner } from '@/components/ui/kit';
import { isApiError } from '@/api/errors';

type FeatureKey = keyof SystemFeatures['features'];

export function ExtensionFeaturePage({ title, featureKey }: { title: string; featureKey: FeatureKey }) {
  const q = useQuery({
    queryKey: ['system-features'],
    queryFn: systemApi.features,
  });

  if (q.isLoading) {
    return (
      <div className="flex justify-center py-16">
        <Spinner />
      </div>
    );
  }

  const unavailable =
    q.isError
      ? isApiError(q.error) && q.error.isFeatureUnavailable
      : q.data?.features[featureKey] === false;

  return (
    <div className="max-w-xl mx-auto py-10">
      <Card className="p-8 text-center space-y-3">
        <Construction className="w-12 h-12 text-caramel mx-auto" />
        <h1 className="text-2xl font-heading font-bold">{title}</h1>
        <Badge className="bg-amber-100 text-amber-800">
          {unavailable ? 'Tính năng thuộc tầng mở rộng — chưa khả dụng' : 'Đang phát triển'}
        </Badge>
        <p className="text-sm text-roast">
          Tính năng thuộc tầng mở rộng — chưa khả dụng trong đợt triển khai Tầng 1. Khi module tương ứng được bật trên hệ thống, màn hình này sẽ tự động kích hoạt.
        </p>
      </Card>
    </div>
  );
}

