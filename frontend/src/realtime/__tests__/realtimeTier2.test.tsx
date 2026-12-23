// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

vi.hoisted(() => {
  const store = new Map<string, string>();
  const memoryStorage: Storage = {
    get length() { return store.size; },
    clear: () => store.clear(),
    getItem: (k: string) => store.get(k) ?? null,
    key: (i: number) => Array.from(store.keys())[i] ?? null,
    removeItem: (k: string) => { store.delete(k); },
    setItem: (k: string, v: string) => { store.set(k, String(v)); },
  };
  Object.defineProperty(globalThis, 'localStorage', {
    value: memoryStorage,
    configurable: true,
    writable: true,
  });
});

let capturedOnEvent: ((e: RealtimeEvent) => void) | null = null;

vi.mock('@/realtime/sse', () => ({
  startRealtime: vi.fn((handlers: { onEvent: (e: RealtimeEvent) => void; onState?: (s: string) => void }) => {
    capturedOnEvent = handlers.onEvent;
    handlers.onState?.('open');
    return () => {
      capturedOnEvent = null;
    };
  }),
}));

vi.mock('@/realtime/notify', () => ({
  showNotification: vi.fn(),
  requestNotifyPermission: vi.fn(),
}));

import { act, cleanup, render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { toast } from 'sonner';
import { RealtimeProvider, useInventoryAlertCount } from '@/realtime/RealtimeProvider';
import { useAuthStore } from '@/store/authStore';
import type { AuthUser, RealtimeEvent } from '@/types/api';

function AlertCounterView() {
  const count = useInventoryAlertCount();
  return <div data-testid="alert-count">{count}</div>;
}

function setUser(perms: AuthUser['perms']) {
  useAuthStore.getState().setSession({
    tokens: { accessToken: 'tok', refreshToken: 'ref', expiresIn: 3600 },
    user: {
      id: 1,
      fullName: 'Quản lý kho',
      email: 'mgr@moc.vn',
      phone: '0900000001',
      role: 'SHIFT_MANAGER',
      perms,
      branchId: 1,
      tableId: null,
      sessionId: null,
    },
  });
}

describe('RealtimeProvider Tier 2 SSE events', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    capturedOnEvent = null;
    useAuthStore.getState().logout();
  });

  afterEach(() => {
    cleanup();
  });

  it('xử lý inventory.alert: tăng bộ đếm, hiện toast cho INVENTORY_MANAGE và invalidate ["inventory", "alerts"]', () => {
    setUser(['INVENTORY_MANAGE']);
    const warnSpy = vi.spyOn(toast, 'warning').mockImplementation(() => '');
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const invSpy = vi.spyOn(qc, 'invalidateQueries');

    render(
      <QueryClientProvider client={qc}>
        <RealtimeProvider>
          <AlertCounterView />
        </RealtimeProvider>
      </QueryClientProvider>,
    );

    expect(screen.getByTestId('alert-count').textContent).toBe('0');
    expect(capturedOnEvent).not.toBeNull();

    act(() => {
      capturedOnEvent!({
        type: 'inventory.alert',
        data: {
          id: 11,
          type: 'LOW_STOCK',
          ingredientId: 5,
          ingredientName: 'Sữa tươi thanh trùng',
          message: 'Tồn kho dưới mức tối thiểu',
          acknowledged: false,
          createdAt: '2026-12-21T10:00:00Z',
        },
      });
    });

    expect(screen.getByTestId('alert-count').textContent).toBe('1');
    expect(warnSpy).toHaveBeenCalledWith(
      'Cảnh báo kho: Sữa tươi thanh trùng',
      expect.objectContaining({ description: 'Tồn kho dưới mức tối thiểu' }),
    );
    expect(invSpy).toHaveBeenCalledWith({ queryKey: ['inventory', 'alerts'] });
  });

  it('không hiện toast cảnh báo kho khi người dùng không có quyền INVENTORY_MANAGE', () => {
    setUser(['ORDER_VIEW_ALL']);
    const warnSpy = vi.spyOn(toast, 'warning').mockImplementation(() => '');
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });

    render(
      <QueryClientProvider client={qc}>
        <RealtimeProvider>
          <AlertCounterView />
        </RealtimeProvider>
      </QueryClientProvider>,
    );

    act(() => {
      capturedOnEvent!({
        type: 'inventory.alert',
        data: {
          id: 12,
          type: 'OUT_OF_STOCK',
          ingredientId: 6,
          ingredientName: 'Cà phê hạt Robusta',
          message: 'Đã hết hàng',
          acknowledged: false,
          createdAt: '2026-12-21T10:05:00Z',
        },
      });
    });

    expect(screen.getByTestId('alert-count').textContent).toBe('1');
    expect(warnSpy).not.toHaveBeenCalled();
  });

  it('xử lý menu.availability: invalidate products, product và option-groups', () => {
    setUser(['ORDER_VIEW_ALL']);
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const invSpy = vi.spyOn(qc, 'invalidateQueries');

    render(
      <QueryClientProvider client={qc}>
        <RealtimeProvider>
          <AlertCounterView />
        </RealtimeProvider>
      </QueryClientProvider>,
    );

    act(() => {
      capturedOnEvent!({
        type: 'menu.availability',
        data: {
          productId: 42,
          available: false,
          unavailableReason: 'OUT_OF_STOCK',
        },
      });
    });

    expect(invSpy).toHaveBeenCalledWith({ queryKey: ['products'] });
    expect(invSpy).toHaveBeenCalledWith({ queryKey: ['product'] });
    expect(invSpy).toHaveBeenCalledWith({ queryKey: ['option-groups'] });
  });

  it('xử lý order.status: invalidate orders, order theo id và refunds', () => {
    setUser(['ORDER_VIEW_ALL']);
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const invSpy = vi.spyOn(qc, 'invalidateQueries');

    render(
      <QueryClientProvider client={qc}>
        <RealtimeProvider>
          <AlertCounterView />
        </RealtimeProvider>
      </QueryClientProvider>,
    );

    act(() => {
      capturedOnEvent!({
        type: 'order.status',
        data: {
          orderId: 99,
          code: 'ORD-0099',
          status: 'COMPLETED',
          paymentStatus: 'REFUNDED',
          etaMinutes: null,
          reason: null,
          updatedAt: '2026-12-21T11:00:00Z',
        },
      });
    });

    expect(invSpy).toHaveBeenCalledWith({ queryKey: ['orders'] });
    expect(invSpy).toHaveBeenCalledWith({ queryKey: ['order', '99'] });
    expect(invSpy).toHaveBeenCalledWith({ queryKey: ['order', 99] });
    expect(invSpy).toHaveBeenCalledWith({ queryKey: ['refunds'] });
  });
});
