import { useEffect, useState, createContext, useContext, useCallback, type ReactNode } from 'react';
import { useQueryClient, type QueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { useAuthStore, hasPerm } from '@/store/authStore';
import { startRealtime } from './sse';
import { showNotification, requestNotifyPermission } from './notify';
import type { RealtimeEvent } from '@/types/api';

export type RtState = 'idle' | 'connecting' | 'open' | 'polling' | 'closed';

interface RealtimeContextValue {
  state: RtState;
  inventoryAlertCount: number;
  resetInventoryAlertCount: () => void;
}

const Ctx = createContext<RealtimeContextValue>({
  state: 'idle',
  inventoryAlertCount: 0,
  resetInventoryAlertCount: () => {},
});

export const useRealtimeState = () => useContext(Ctx).state;
export const useInventoryAlertCount = () => useContext(Ctx).inventoryAlertCount;
export const useResetInventoryAlertCount = () => useContext(Ctx).resetInventoryAlertCount;

/** Map event → query key prefix cần invalidate. */
export function keysForEvent(e: RealtimeEvent): (string | number)[][] {
  switch (e.type) {
    case 'order.new':
      return [['inbox'], ['staff-orders'], ['orders'], ['pending-count']];
    case 'order.status':
      return [
        ['orders'],
        ['order', String(e.data.orderId)],
        ['order', e.data.orderId],
        ['refunds'],
        ['my-orders'],
        ['staff-orders'],
        ['inbox'],
        ['payable'],
      ];
    case 'kds.ticket':
      return [['kds']];
    case 'table.status':
      return [['tables'], ['my-table']];
    case 'notification':
      return [['notifications']];
    case 'menu.availability':
      return [['products'], ['product'], ['option-groups'], ['popular'], ['pos-products']];
    case 'inventory.alert':
      return [['inventory', 'alerts'], ['inventory-alerts']];
    default:
      return [];
  }
}

export interface HandleEventOptions {
  onInventoryAlert?: () => void;
}

export function handleEvent(qc: QueryClient, e: RealtimeEvent, opts?: HandleEventOptions) {
  keysForEvent(e).forEach((k) => qc.invalidateQueries({ queryKey: k }));
  if (e.type === 'order.new') {
    showNotification('Đơn mới', `${e.data.code} · ${e.data.customerName}`);
    toast.info(`Đơn mới ${e.data.code}`);
  } else if (e.type === 'notification') {
    showNotification(e.data.title, e.data.body);
    toast(e.data.title, { description: e.data.body });
  } else if (e.type === 'inventory.alert') {
    opts?.onInventoryAlert?.();
    const user = useAuthStore.getState().user;
    if (hasPerm(user, 'INVENTORY_MANAGE')) {
      const msg = e.data.message || `Cảnh báo nguyên liệu: ${e.data.ingredientName}`;
      showNotification('Cảnh báo kho', msg);
      toast.warning(`Cảnh báo kho: ${e.data.ingredientName}`, { description: e.data.message });
    }
  }
}

export function RealtimeProvider({ children }: { children: ReactNode }) {
  const qc = useQueryClient();
  const hasToken = useAuthStore((s) => !!s.accessToken);
  const role = useAuthStore((s) => s.user?.role);
  const [state, setState] = useState<RtState>('idle');
  const [inventoryAlertCount, setInventoryAlertCount] = useState(0);

  const resetInventoryAlertCount = useCallback(() => setInventoryAlertCount(0), []);

  useEffect(() => {
    if (!hasToken) {
      setState('idle');
      return;
    }
    if (role && role !== 'GUEST' && role !== 'CUSTOMER') requestNotifyPermission();
    return startRealtime({
      onEvent: (e) =>
        handleEvent(qc, e, {
          onInventoryAlert: () => setInventoryAlertCount((c) => c + 1),
        }),
      onConnected: () => qc.invalidateQueries(),
      onPoll: () => qc.invalidateQueries(),
      onState: setState,
    });
  }, [hasToken, role, qc]);

  return (
    <Ctx.Provider value={{ state, inventoryAlertCount, resetInventoryAlertCount }}>
      {children}
    </Ctx.Provider>
  );
}
