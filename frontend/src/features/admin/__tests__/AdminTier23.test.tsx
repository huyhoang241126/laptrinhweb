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
import { MemoryRouter } from 'react-router-dom';
import { AdminReportsPage } from '@/features/admin/AdminReportsPage';
import { AdminInventoryPage } from '@/features/admin/AdminInventoryPage';
import { AdminAuditPage } from '@/features/admin/AdminAuditPage';
import { AdminHrPage } from '@/features/admin/AdminHrPage';
import { AdminCrmPage } from '@/features/admin/AdminCrmPage';
import {
  auditApi, catalogApi, crmApi, hrApi, inventoryApi, reportsApi, systemApi, vouchersApi,
} from '@/api/endpoints';
import { request } from '@/api/http';
import { useBranchStore } from '@/store/branchStore';
import { useAuthStore } from '@/store/authStore';
import type {
  AuditEntry, Campaign, Ingredient, PayrollLine, Product, ProductSummary,
  Recipe, ReportOverview, Supplier, SystemFeatures,
} from '@/types/api';

const allFeaturesOn: SystemFeatures = {
  services: { gateway: 'UP' },
  features: {
    kds: true, payments: true, refunds: true, shifts: true, delivery: true,
    inventory: true, loyalty: true, vouchers: true, reviews: true, crm: true,
    reports: true, finance: true, audit: true, hr: true, groupOrder: true,
    quiz: true, reservations: true, multiBranch: true,
  },
  time: '2026-12-21T10:00:00+07:00',
};

function renderWithProviders(ui: React.ReactElement) {
  const qc = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  });
  return render(
    <QueryClientProvider client={qc}>
      <MemoryRouter>{ui}</MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('Admin Tier 2 & 3 Pages', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    useAuthStore.getState().logout();
    useBranchStore.getState().setBranchId(1);
  });

  afterEach(() => {
    cleanup();
  });

  it('1. AdminReportsPage ẩn thẻ lợi nhuận khi grossProfit === null và không báo lỗi', async () => {
    const overviewNoFinance: ReportOverview = {
      from: '2026-12-15',
      to: '2026-12-21',
      revenue: 2500000,
      orderCount: 50,
      avgOrderValue: 50000,
      discountTotal: 100000,
      refundTotal: 0,
      byChannel: { POS: 2500000 },
      byPaymentMethod: { CASH: 2500000 },
      cogs: null,
      grossProfit: null,
      grossMarginPct: null,
    };

    vi.spyOn(systemApi, 'features').mockResolvedValue(allFeaturesOn);
    vi.spyOn(reportsApi, 'overview').mockResolvedValue(overviewNoFinance);
    vi.spyOn(reportsApi, 'dailyRevenue').mockResolvedValue([]);
    vi.spyOn(reportsApi, 'hourlyRevenue').mockResolvedValue([]);
    vi.spyOn(reportsApi, 'products').mockResolvedValue([]);
    vi.spyOn(reportsApi, 'retention').mockResolvedValue({
      from: '2026-12-15',
      to: '2026-12-21',
      newCustomers: 10,
      returningCustomers: 15,
      returningRate: 60,
    });

    renderWithProviders(<AdminReportsPage />);

    await waitFor(() => {
      expect(screen.getByTestId('kpi-revenue').textContent).toBe('2.500.000 ₫');
    });

    expect(screen.queryByTestId('finance-profit-cards')).toBeNull();
    expect(screen.queryByTestId('kpi-gross-profit')).toBeNull();
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('2. Biểu mẫu nhập kho tự tính đúng tổng tiền nhiều dòng', async () => {
    const sampleIngredients: Ingredient[] = [
      { id: 1, name: 'Cà phê hạt', unit: 'g', onHand: 1000, minLevel: 200, avgCost: 300, status: 'OK', nearestExpiry: null },
      { id: 2, name: 'Sữa tươi', unit: 'ml', onHand: 5000, minLevel: 1000, avgCost: 40, status: 'OK', nearestExpiry: null },
    ];
    const sampleSuppliers: Supplier[] = [
      { id: 1, name: 'NCC Rang Xay', phone: '0901234567', email: null, note: null },
    ];

    vi.spyOn(systemApi, 'features').mockResolvedValue(allFeaturesOn);
    vi.spyOn(inventoryApi, 'ingredients').mockResolvedValue(sampleIngredients);
    vi.spyOn(inventoryApi, 'suppliers').mockResolvedValue(sampleSuppliers);
    vi.spyOn(inventoryApi, 'receipts').mockResolvedValue([]);

    renderWithProviders(<AdminInventoryPage />);

    const receiptsTab = await screen.findByRole('button', { name: 'Nhập kho' });
    fireEvent.click(receiptsTab);

    await waitFor(() => {
      expect(screen.getByLabelText('Số lượng dòng 1')).toBeTruthy();
    });

    // Dòng 1: 10 * 50000 = 500.000
    fireEvent.change(screen.getByLabelText('Số lượng dòng 1'), { target: { value: '10' } });
    fireEvent.change(screen.getByLabelText('Đơn giá dòng 1'), { target: { value: '50000' } });

    // Thêm dòng 2: 5 * 25000 = 125.000 => tổng = 625.000 ₫
    fireEvent.click(screen.getByRole('button', { name: /Thêm dòng/i }));
    fireEvent.change(screen.getByLabelText('Số lượng dòng 2'), { target: { value: '5' } });
    fireEvent.change(screen.getByLabelText('Đơn giá dòng 2'), { target: { value: '25000' } });

    expect(screen.getByTestId('receipt-total').textContent).toBe('625.000 ₫');
  });

  it('3. BOM cho phép nhập deltaQuantity âm và lưu đúng payload', async () => {
    const sampleIngredients: Ingredient[] = [
      { id: 1, name: 'Đường cát', unit: 'g', onHand: 2000, minLevel: 500, avgCost: 25, status: 'OK', nearestExpiry: null },
    ];
    const sampleProdSummary: ProductSummary = {
      id: 10,
      name: 'Trà đào cam sả',
      slug: 'tra-dao',
      shortDescription: 'Thanh mát',
      imageUrl: null,
      categoryId: 1,
      basePrice: 45000,
      dietaryTags: [],
      flavorTags: [],
      caffeineMg: null,
      available: true,
      unavailableReason: null,
      ratingAvg: 4.8,
      ratingCount: 10,
    };
    const sampleProduct: Product = {
      ...sampleProdSummary,
      description: 'Trà đào',
      prepSeconds: 90,
      active: true,
      optionGroups: [
        {
          id: 1,
          code: 'SUGAR',
          name: 'Độ ngọt',
          selectionType: 'SINGLE',
          required: false,
          minSelect: 0,
          maxSelect: 1,
          options: [{ id: 101, name: 'Ít đường', extraPrice: 0, available: true, isDefault: false }],
        },
      ],
    };
    const sampleRecipe: Recipe = {
      productId: 10,
      lines: [{ ingredientId: 1, quantity: 30 }],
      optionAdjustments: [],
      costPerUnit: 750,
    };

    vi.spyOn(systemApi, 'features').mockResolvedValue(allFeaturesOn);
    vi.spyOn(inventoryApi, 'ingredients').mockResolvedValue(sampleIngredients);
    vi.spyOn(catalogApi, 'products').mockResolvedValue({
      content: [sampleProdSummary], page: 0, size: 100, totalElements: 1, totalPages: 1,
    });
    vi.spyOn(catalogApi, 'product').mockResolvedValue(sampleProduct);
    vi.spyOn(inventoryApi, 'getRecipe').mockResolvedValue(sampleRecipe);
    const saveSpy = vi.spyOn(inventoryApi, 'saveRecipe').mockResolvedValue({
      ...sampleRecipe,
      optionAdjustments: [{ optionId: 101, ingredientId: 1, deltaQuantity: -15 }],
    });

    renderWithProviders(<AdminInventoryPage />);

    const bomTab = await screen.findByRole('button', { name: 'Công thức (BOM)' });
    fireEvent.click(bomTab);

    // Chờ tải xong công thức và chi tiết sản phẩm (có options)
    await screen.findByLabelText('Định lượng BOM 1');
    await waitFor(() => {
      expect(catalogApi.product).toHaveBeenCalledWith(10);
    });

    fireEvent.click(screen.getByRole('button', { name: /Thêm điều chỉnh/i }));
    await screen.findByText('Độ ngọt: Ít đường');
    const deltaInput = screen.getByLabelText('Chênh lệch định lượng 1') as HTMLInputElement;
    fireEvent.change(deltaInput, { target: { value: '-15' } });
    expect(deltaInput.value).toBe('-15');

    fireEvent.click(screen.getByRole('button', { name: 'Lưu công thức' }));

    await waitFor(() => {
      expect(saveSpy).toHaveBeenCalledWith(10, {
        lines: [{ ingredientId: 1, quantity: 30 }],
        optionAdjustments: [{ optionId: 101, ingredientId: 1, deltaQuantity: -15 }],
      });
    });
  });

  it('4. Lọc audit + hiển thị diff chỉ trường khác nhau, không có nút sửa/xoá', async () => {
    const entries: AuditEntry[] = [
      {
        id: 1,
        at: '2026-12-21T03:00:00Z',
        actorId: 1,
        actorName: 'Nguyễn Chủ Quán',
        actorRole: 'OWNER',
        action: 'PRICE_CHANGE',
        entityType: 'Product',
        entityId: '10',
        before: { name: 'Cà phê sữa', basePrice: 29000 },
        after: { name: 'Cà phê sữa', basePrice: 32000 },
        reason: 'Điều chỉnh giá mùa mới',
        traceId: 'trace-abc-123',
      },
    ];

    vi.spyOn(systemApi, 'features').mockResolvedValue(allFeaturesOn);
    const listSpy = vi.spyOn(auditApi, 'list').mockResolvedValue({
      content: entries, page: 0, size: 50, totalElements: 1, totalPages: 1,
    });

    renderWithProviders(<AdminAuditPage />);

    await waitFor(() => {
      expect(screen.getByText('Nguyễn Chủ Quán')).toBeTruthy();
    });

    // Lọc theo hành động
    fireEvent.change(screen.getByLabelText('Lọc hành động'), { target: { value: 'PRICE_CHANGE' } });
    await waitFor(() => {
      expect(listSpy).toHaveBeenCalledWith(expect.objectContaining({ action: 'PRICE_CHANGE' }));
    });

    // Mở dòng xem diff: chỉ hiện basePrice, KHÔNG hiện name (giống nhau)
    fireEvent.click(await screen.findByText('Nguyễn Chủ Quán'));
    expect(await screen.findByTestId('diff-field-basePrice')).toBeTruthy();
    expect(screen.queryByTestId('diff-field-name')).toBeNull();
    expect(screen.getByText('29000').className).toContain('text-brick');
    expect(screen.getByText('32000').className).toContain('text-sage');

    // Không có nút sửa hay xoá
    expect(screen.queryByRole('button', { name: /Sửa/i })).toBeNull();
    expect(screen.queryByRole('button', { name: /Xoá/i })).toBeNull();
  });

  it('5. Chốt lương khoá nút sau khi finalized=true', async () => {
    const draftPayroll: PayrollLine[] = [
      {
        userId: 3,
        name: 'Lê Pha Chế',
        month: '2026-12',
        regularMinutes: 9600,
        overtimeMinutes: 120,
        hourlyRate: 35000,
        gross: 5670000,
        net: 5670000,
        finalized: false,
      },
    ];
    const finalizedPayroll: PayrollLine[] = draftPayroll.map((l) => ({ ...l, finalized: true }));

    vi.spyOn(systemApi, 'features').mockResolvedValue(allFeaturesOn);
    vi.spyOn(hrApi, 'staff').mockResolvedValue([]);
    vi.spyOn(hrApi, 'payroll').mockResolvedValueOnce(draftPayroll).mockResolvedValue(finalizedPayroll);
    const finSpy = vi.spyOn(hrApi, 'finalizePayroll').mockResolvedValue(finalizedPayroll);

    renderWithProviders(<AdminHrPage />);

    const payrollTab = await screen.findByRole('button', { name: 'Bảng lương' });
    fireEvent.click(payrollTab);

    await screen.findByText('Lê Pha Chế');
    const finBtn = screen.getByTestId('finalize-payroll-btn') as HTMLButtonElement;
    expect(finBtn.disabled).toBe(false);

    fireEvent.click(finBtn);
    const confirmBtn = await screen.findByRole('button', { name: 'Xác nhận chốt lương' });
    fireEvent.click(confirmBtn);

    await waitFor(() => {
      expect(finSpy).toHaveBeenCalledTimes(1);
    });

    await waitFor(() => {
      const btnAfter = screen.getByTestId('finalize-payroll-btn') as HTMLButtonElement;
      expect(btnAfter.disabled).toBe(true);
      expect(btnAfter.textContent).toContain('Đã chốt lương');
    });
  });

  it('6. Chiến dịch chỉ gửi được 1 lần (vô hiệu khi SENT)', async () => {
    const draftCampaign: Campaign = {
      id: 7,
      name: 'Ưu đãi cuối tuần',
      segment: 'RETURNING',
      voucherId: null,
      message: 'Giảm 20% cho đơn cuối tuần!',
      status: 'DRAFT',
      sentCount: 0,
      sentAt: null,
    };
    const sentCampaign: Campaign = {
      ...draftCampaign,
      status: 'SENT',
      sentCount: 42,
      sentAt: '2026-12-21T10:05:00+07:00',
    };

    vi.spyOn(systemApi, 'features').mockResolvedValue(allFeaturesOn);
    vi.spyOn(crmApi, 'segments').mockResolvedValue({ NEW: 12, RETURNING: 42, INACTIVE: 8 });
    vi.spyOn(crmApi, 'customers').mockResolvedValue({
      content: [], page: 0, size: 50, totalElements: 0, totalPages: 0,
    });
    vi.spyOn(crmApi, 'campaigns').mockResolvedValueOnce([draftCampaign]).mockResolvedValue([sentCampaign]);
    vi.spyOn(vouchersApi, 'list').mockResolvedValue([]);
    const sendSpy = vi.spyOn(crmApi, 'sendCampaign').mockResolvedValue(sentCampaign);

    renderWithProviders(<AdminCrmPage />);

    const campTab = await screen.findByRole('button', { name: 'Chiến dịch' });
    fireEvent.click(campTab);

    const sendBtn = (await screen.findByTestId('send-campaign-7')) as HTMLButtonElement;
    expect(sendBtn.disabled).toBe(false);
    expect(sendBtn.textContent).toContain('42');

    fireEvent.click(sendBtn);

    await waitFor(() => {
      expect(sendSpy).toHaveBeenCalledWith(7);
    });

    await waitFor(() => {
      const btnAfter = screen.getByTestId('send-campaign-7') as HTMLButtonElement;
      expect(btnAfter.disabled).toBe(true);
      expect(btnAfter.textContent).toContain('Đã gửi');
    });
  });

  it('7. Đổi useBranchStore.getState().setBranchId(2) khiến request() gửi header X-Branch-Id: 2', async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ ok: true }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    );
    vi.stubGlobal('fetch', fetchMock);

    useBranchStore.getState().setBranchId(2);
    await request<{ ok: boolean }>('GET', '/store/branches');

    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    const headers = init.headers as Record<string, string>;
    expect(headers['X-Branch-Id']).toBe('2');

    vi.unstubAllGlobals();
  });
});
