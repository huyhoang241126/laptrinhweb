import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { Toaster } from 'sonner';
import type { ReactNode } from 'react';
import { RealtimeProvider } from '@/realtime/RealtimeProvider';
import { isApiError } from '@/api/errors';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: (failureCount, error: unknown) => {
        if (isApiError(error)) {
          if (error.code === 'NETWORK_ERROR' || (error.status >= 500 && error.status < 600 && !error.isFeatureUnavailable)) {
            return failureCount < 2;
          }
        }
        return false;
      },
      refetchOnWindowFocus: false,
    },
  },
});

export const Providers = ({ children }: { children: ReactNode }) => {
  return (
    <QueryClientProvider client={queryClient}>
      <RealtimeProvider>
        {children}
        <Toaster richColors position="top-center" />
      </RealtimeProvider>
    </QueryClientProvider>
  );
};
