import { useEffect, useState, createContext, useContext, type ReactNode } from 'react';
import { useQueryClient, type QueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { useAuthStore } from '@/store/authStore';
import { startRealtime } from './sse';
import { showNotification, requestNotifyPermission } from './notify';
import type { RealtimeEvent } from '@/types/api';

export type RtState = 'idle' | 'connecting' | 'open' | 'polling' | 'closed';
const Ctx = createContext<RtState>('idle');
export const useRealtimeState = () => useContext(Ctx);

/** Map event → query key prefix cần invalidate. */
export function keysForEvent(e: RealtimeEvent): string[][] {
  switch (e.type) {
    case 'order.new': return [['inbox'], ['staff-orders'], ['pending-count']];
    case 'order.status': return [['order', String(e.data.orderId)], ['my-orders'], ['staff-orders'], ['inbox'], ['payable']];
    case 'kds.ticket': return [['kds']];
    case 'table.status': return [['tables'], ['my-table']];
    case 'notification': return [['notifications']];
    case 'menu.availability': return [['products'], ['product'], ['popular']];
    case 'inventory.alert': return [['inventory-alerts']];
    default: return [];
  }
}

export function handleEvent(qc: QueryClient, e: RealtimeEvent) {
  keysForEvent(e).forEach((k) => qc.invalidateQueries({ queryKey: k }));
  if (e.type === 'order.new') {
    showNotification('Đơn mới', `${e.data.code} · ${e.data.customerName}`);
    toast.info(`Đơn mới ${e.data.code}`);
  } else if (e.type === 'notification') {
    showNotification(e.data.title, e.data.body);
    toast(e.data.title, { description: e.data.body });
  }
}

export function RealtimeProvider({ children }: { children: ReactNode }) {
  const qc = useQueryClient();
  const hasToken = useAuthStore((s) => !!s.accessToken);
  const role = useAuthStore((s) => s.user?.role);
  const [state, setState] = useState<RtState>('idle');

  useEffect(() => {
    if (!hasToken) { setState('idle'); return; }
    if (role && role !== 'GUEST' && role !== 'CUSTOMER') requestNotifyPermission();
    return startRealtime({
      onEvent: (e) => handleEvent(qc, e),
      onConnected: () => qc.invalidateQueries(), // refetch dữ liệu màn hình sau (nối lại)
      onPoll: () => qc.invalidateQueries(),
      onState: setState,
    });
  }, [hasToken, role, qc]);

  return <Ctx.Provider value={state}>{children}</Ctx.Provider>;
}
