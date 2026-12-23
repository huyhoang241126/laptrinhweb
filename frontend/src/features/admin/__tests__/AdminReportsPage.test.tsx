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

import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { AdminReportsPage, todayVn } from '@/features/admin/AdminReportsPage';
import { AdminLayout } from '@/components/layout/AdminLayout';
import { RouteGuard } from '@/auth/guards';
import { reportsApi, systemApi } from '@/api/endpoints';
import { ApiError } from '@/api/errors';
import { useAuthStore } from '@/store/authStore';
import type {
  AuthUser, DailyPoint, HourlyPoint, ProductStat, ReportOverview, SystemFeatures,
} from '@/types/api';

const sampleFeatures: SystemFeatures = {
  services: { gateway: 'UP', report: 'UP' },
  features: {
    kds: true, payments: true, refunds: false, shifts: false, delivery: false,
    inventory: false, loyalty: false, vouchers: false, reviews: false, crm: false,
    reports: true, finance: false, audit: false, hr: false, groupOrder: false,
    quiz: false, reservations: false, multiBranch: false,
  },
  time: '2026-12-21T10:00:00+07:00',
};

const sampleOverview: ReportOverview = {
  from: '2026-12-15',
  to: '2026-12-21',
  revenue: 1234000,
  orderCount: 24,
  avgOrderValue: 51417,
  discountTotal: 45000,
  refundTotal: 29000,
  byChannel: { POS: 700000, QR_TABLE: 534000 },
  byPaymentMethod: { CASH: 800000, VIETQR: 434000 },
  cogs: null,
  grossProfit: null,
  grossMarginPct: null,
};

const sampleDaily: DailyPoint[] = [
  { date: '2026-12-19', revenue: 350000, orderCount: 7 },
  { date: '2026-12-20', revenue: 420000, orderCount: 8 },
  { date: '2026-12-21', revenue: 464000, orderCount: 9 },
];

const sampleHourly: HourlyPoint[] = Array.from({ length: 24 }, (_, hour) => ({
  hour,
  revenue: hour === 9 ? 320000 : hour === 14 ? 180000 : 0,
  orderCount: hour === 9 ? 6 : hour === 14 ? 4 : 0,
}));

const sampleProducts: ProductStat[] = [
  { productId: 1, productName: 'Cà phê sữa đá', quantity: 18, revenue: 522000 },
  { productId: 2, productName: 'Bạc xỉu kem muối', quantity: 12, revenue: 456000 },
];

function createWrapper() {
  const qc = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  });
  return ({ children }: { children: React.ReactNode }) => (
    <QueryClientProvider client={qc}>{children}</QueryClientProvider>
  );
}

describe('AdminReportsPage', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    useAuthStore.getState().logout();
  });

  afterEach(() => {
    cleanup();
  });

  it('hiển thị đúng số liệu định dạng VND, chú thích cần bật tầng 2 cho lợi nhuận & retention, và đủ 24 cột giờ', async () => {
    vi.spyOn(systemApi, 'features').mockResolvedValue(sampleFeatures);
    vi.spyOn(reportsApi, 'overview').mockResolvedValue(sampleOverview);
    vi.spyOn(reportsApi, 'dailyRevenue').mockResolvedValue(sampleDaily);
    vi.spyOn(reportsApi, 'hourlyRevenue').mockResolvedValue(sampleHourly);
    vi.spyOn(reportsApi, 'products').mockResolvedValue(sampleProducts);
    vi.spyOn(reportsApi, 'retention').mockRejectedValue(
      new ApiError(503, 'FEATURE_UNAVAILABLE', 'Báo cáo giữ chân khách hàng yêu cầu tầng 2 trở lên'),
    );

    const Wrapper = createWrapper();
    const { container } = render(
      <Wrapper>
        <AdminReportsPage />
      </Wrapper>,
    );

    await waitFor(() => {
      expect(screen.getByTestId('kpi-revenue').textContent).toBe('1.234.000 ₫');
    });

    expect(screen.getByTestId('kpi-orders').textContent).toBe('24');
    expect(screen.getByTestId('kpi-aov').textContent).toBe('51.417 ₫');
    expect(screen.getByTestId('kpi-discount-refund').textContent).toBe('74.000 ₫');

    // Chú thích cần bật tầng 2 cho lợi nhuận
    expect(screen.getByTestId('finance-tier2-note').textContent).toContain(
      'Cần bật tầng 2 (inventory-service & REPORT_FINANCE)',
    );

    // Retention trả 503 FEATURE_UNAVAILABLE -> hiện chú thích cần bật tầng 2
    await waitFor(() => {
      expect(screen.getByTestId('retention-tier2-note').textContent).toContain('Cần bật tầng 2');
    });

    // Đủ 24 cột biểu đồ theo giờ và giờ cao điểm (9h) được đánh dấu
    const hourBars = container.querySelectorAll('rect[data-hour]');
    expect(hourBars.length).toBe(24);
    expect(container.querySelector('rect[data-hour="9"]')?.getAttribute('data-peak')).toBe('true');

    // Bảng top món hiển thị
    expect(await screen.findByText('Cà phê sữa đá')).toBeTruthy();
    expect(screen.getByText('522.000 ₫')).toBeTruthy();
  });

  it('đổi khoảng ngày gọi lại API với from/to mới', async () => {
    vi.spyOn(systemApi, 'features').mockResolvedValue(sampleFeatures);
    const overviewSpy = vi.spyOn(reportsApi, 'overview').mockResolvedValue(sampleOverview);
    const dailySpy = vi.spyOn(reportsApi, 'dailyRevenue').mockResolvedValue(sampleDaily);
    vi.spyOn(reportsApi, 'hourlyRevenue').mockResolvedValue(sampleHourly);
    vi.spyOn(reportsApi, 'products').mockResolvedValue(sampleProducts);
    vi.spyOn(reportsApi, 'retention').mockRejectedValue(
      new ApiError(503, 'FEATURE_UNAVAILABLE', 'Tier 2 only'),
    );

    const Wrapper = createWrapper();
    render(
      <Wrapper>
        <AdminReportsPage />
      </Wrapper>,
    );

    await waitFor(() => {
      expect(overviewSpy).toHaveBeenCalledTimes(1);
    });

    // Bấm nút nhanh "Hôm nay"
    const today = todayVn();
    fireEvent.click(screen.getByRole('button', { name: 'Hôm nay' }));

    await waitFor(() => {
      expect(overviewSpy).toHaveBeenCalledWith(today, today);
      expect(dailySpy).toHaveBeenCalledWith(today, today);
    });

    // Đổi input "Từ ngày" thủ công
    const fromInput = screen.getByLabelText('Từ ngày');
    fireEvent.change(fromInput, { target: { value: '2026-12-01' } });

    await waitFor(() => {
      expect(overviewSpy).toHaveBeenCalledWith('2026-12-01', today);
    });
  });

  it('xử lý lỗi 503 hiển thị thông báo tiếng Việt', async () => {
    vi.spyOn(systemApi, 'features').mockResolvedValue(sampleFeatures);
    vi.spyOn(reportsApi, 'overview').mockRejectedValue(
      new ApiError(503, 'SERVICE_UNAVAILABLE', undefined),
    );
    vi.spyOn(reportsApi, 'dailyRevenue').mockRejectedValue(
      new ApiError(503, 'SERVICE_UNAVAILABLE', undefined),
    );
    vi.spyOn(reportsApi, 'hourlyRevenue').mockResolvedValue([]);
    vi.spyOn(reportsApi, 'products').mockResolvedValue([]);
    vi.spyOn(reportsApi, 'retention').mockRejectedValue(
      new ApiError(503, 'FEATURE_UNAVAILABLE', undefined),
    );

    const Wrapper = createWrapper();
    render(
      <Wrapper>
        <AdminReportsPage />
      </Wrapper>,
    );

    const alerts = await screen.findAllByRole('alert');
    expect(alerts.some((el) => el.textContent?.includes('Dịch vụ tạm thời không phản hồi'))).toBe(true);
  });

  it('vai trò WAITER không có REPORT_VIEW bị RouteGuard chặn và không thấy mục Báo cáo doanh thu', async () => {
    const waiter: AuthUser = {
      id: 2,
      fullName: 'Trần Phục Vụ',
      email: 'waiter@moc.vn',
      phone: '0900000002',
      role: 'WAITER',
      perms: ['ORDER_VIEW_ALL', 'TABLE_VIEW', 'ORDER_HANDOVER'],
      branchId: 1,
      tableId: null,
      sessionId: null,
    };
    useAuthStore.getState().setSession({
      tokens: { accessToken: 'mock-token-2', refreshToken: 'mock-refresh-2', expiresIn: 3600 },
      user: waiter,
    });

    const Wrapper = createWrapper();
    render(
      <Wrapper>
        <MemoryRouter initialEntries={['/admin/reports']}>
          <Routes>
            <Route path="/admin" element={<AdminLayout />}>
              <Route
                path="reports"
                element={
                  <RouteGuard perm="REPORT_VIEW">
                    <AdminReportsPage />
                  </RouteGuard>
                }
              />
            </Route>
          </Routes>
        </MemoryRouter>
      </Wrapper>,
    );

    expect(screen.getByText('Không có quyền truy cập')).toBeTruthy();
    expect(screen.queryByText('Báo cáo doanh thu')).toBeNull();
  });
});
