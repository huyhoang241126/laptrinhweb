import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, Layers } from 'lucide-react';
import type { ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { systemApi } from '@/api/endpoints';
import type { SystemFeatures } from '@/types/api';
import { Button, Card, Spinner } from './kit';

export type FeatureKey = keyof SystemFeatures['features'];

export function useFeatures() {
  return useQuery({
    queryKey: ['system', 'features'],
    queryFn: systemApi.features,
    staleTime: 60_000,
    retry: 1,
  });
}

export function FeatureGate({
  feature,
  tier,
  title,
  children,
}: {
  feature: FeatureKey;
  tier: 2 | 3;
  title?: string;
  children: ReactNode;
}) {
  const navigate = useNavigate();
  const q = useFeatures();

  if (q.isLoading && !q.data) {
    return (
      <div className="flex justify-center py-12">
        <Spinner />
      </div>
    );
  }

  if (q.data && q.data.features[feature] === false) {
    return (
      <div className="max-w-lg mx-auto py-12 px-4">
        <Card className="p-6 text-center space-y-3">
          <div className="w-12 h-12 rounded-2xl bg-caramel/15 text-caramel flex items-center justify-center mx-auto">
            <Layers className="w-6 h-6" />
          </div>
          {title && <h2 className="font-heading text-xl font-semibold text-espresso">{title}</h2>}
          <p className="font-medium text-espresso">Cần bật tầng {tier}</p>
          <p className="text-sm text-roast">
            Tính năng này hiện chưa được kích hoạt trên hệ thống. Vui lòng bật cấu hình tầng {tier} để sử dụng.
          </p>
          <div className="pt-2">
            <Button variant="secondary" onClick={() => navigate(-1)}>
              <ArrowLeft className="w-4 h-4" />
              Quay lại
            </Button>
          </div>
        </Card>
      </div>
    );
  }

  return <>{children}</>;
}
