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
import { ShiftPage } from '@/features/staff/ShiftPage';
import { RefundsPage } from '@/features/staff/RefundsPage';
import { StaffSchedulePage } from '@/features/staff/StaffSchedulePage';
import { StaffOrdersPage } from '@/features/staff/StaffOrdersPage';
import { SplitBillModal } from '@/components/ui/SplitBillModal';
import { hrApi, orderApi, paymentApi, refundsApi, shiftsApi, staffApi, systemApi } from '@/api/endpoints';
import { ApiError } from '@/api/errors';
import { useAuthStore } from '@/store/authStore';
import type { AuthUser, Bill, CashShift, Order, Refund, SystemFeatures } from '@/types/api';

const allFeaturesEnabled: SystemFeatures = {
  services: { gateway: 'UP' },
  features: {
    kds: true, payments: true, refunds: true, shifts: true, delivery: true,
    inventory: true, loyalty: true, vouchers: true, reviews: true, crm: true,
    reports: true, finance: true, audit: true, hr: true, groupOrder: true,
    quiz: true, reservations: true, multiBranch: true,
  },
  time: '2026-12-21T10:00:00+07:00',
};

function setStaffUser(perms: AuthUser['perms']) {
  useAuthStore.getState().setSession({
    tokens: { accessToken: 'tok', refreshToken: 'ref', expiresIn: 3600 },
    user: {
      id: 10,
      fullName: 'Nguyễn Thu Ngân',
      email: 'cashier@moc.vn',
      phone: '0900000010',
      role: 'SHIFT_MANAGER',
      perms,
      branchId: 1,
      tableId: null,
      sessionId: null,
    },
  });
}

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

const sampleOpenShift: CashShift = {
  id: 5,
  cashierId: 10,
  cashierName: 'Nguyễn Thu Ngân',
  status: 'OPEN',
  openedAt: '2026-12-21T07:00:00+07:00',
  closedAt: null,
  openingFloat: 1_000_000,
  cashIn: 500_000,
  cashRefunded: 0,
  expectedCash: 1_500_000,
  countedCash: null,
  variance: null,
  totalsByMethod: { CASH: 500_000, VIETQR: 200_000, E_WALLET: 0 },
  orderCount: 12,
  note: null,
};

describe('Staff Tier 2 & Tier 3 flows', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    useAuthStore.getState().logout();
    vi.spyOn(systemApi, 'features').mockResolvedValue(allFeaturesEnabled);
  });

  afterEach(() => {
    cleanup();
  });

  it('ShiftPage: mở ca và đóng ca với chênh lệch < 50.000 không cần ghi chú', async () => {
    setStaffUser(['SHIFT_OPERATE', 'CASH_DRAWER_OPEN']);
    vi.spyOn(shiftsApi, 'current')
      .mockResolvedValueOnce(null)
      .mockResolvedValue(sampleOpenShift);
    const openSpy = vi.spyOn(shiftsApi, 'open').mockResolvedValue(sampleOpenShift);
    const closeSpy = vi.spyOn(shiftsApi, 'close').mockResolvedValue({
      ...sampleOpenShift,
      status: 'CLOSED',
      closedAt: '2026-12-21T15:00:00+07:00',
      countedCash: 1_480_000,
      variance: -20_000,
      note: null,
    });

    renderWithProviders(<ShiftPage />);

    const openingInput = await screen.findByLabelText('Tiền đầu ca');
    fireEvent.change(openingInput, { target: { value: '1000000' } });
    fireEvent.click(screen.getByRole('button', { name: /Mở ca/i }));

    await waitFor(() => {
      expect(openSpy).toHaveBeenCalledWith(1_000_000);
    });

    expect(await screen.findByText('Ca #5')).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: /Đóng ca/i }));
    const countedInput = await screen.findByLabelText('Tiền mặt thực kiểm');
    fireEvent.change(countedInput, { target: { value: '1480000' } });

    expect(screen.getByTestId('shift-variance').className).toContain('text-brick');

    fireEvent.click(screen.getByRole('button', { name: /Xác nhận đóng ca/i }));

    await waitFor(() => {
      expect(closeSpy).toHaveBeenCalledWith(1_480_000, null);
    });

    expect(await screen.findByText('BÁO CÁO KẾT CA THU NGÂN')).toBeTruthy();
    expect(screen.getByText('In báo cáo ca')).toBeTruthy();
  });

  it('ShiftPage: đóng ca với chênh lệch > 50.000 bắt buộc nhập ghi chú', async () => {
    setStaffUser(['SHIFT_OPERATE']);
    vi.spyOn(shiftsApi, 'current').mockResolvedValue(sampleOpenShift);
    const closeSpy = vi.spyOn(shiftsApi, 'close').mockResolvedValue({
      ...sampleOpenShift,
      status: 'CLOSED',
      closedAt: '2026-12-21T15:00:00+07:00',
      countedCash: 1_400_000,
      variance: -100_000,
      note: 'Thối nhầm cho khách bàn 3',
    });

    renderWithProviders(<ShiftPage />);

    expect(await screen.findByText('Ca #5')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: /Đóng ca/i }));

    const countedInput = await screen.findByLabelText('Tiền mặt thực kiểm');
    fireEvent.change(countedInput, { target: { value: '1400000' } });

    // Không nhập ghi chú -> bị chặn
    fireEvent.click(screen.getByRole('button', { name: /Xác nhận đóng ca/i }));
    expect(closeSpy).not.toHaveBeenCalled();
    expect(await screen.findByText('Chênh lệch vượt quá 50.000 ₫, bắt buộc nhập ghi chú giải trình.')).toBeTruthy();

    // Nhập ghi chú -> gửi thành công
    const noteInput = screen.getByLabelText('Ghi chú đóng ca');
    fireEvent.change(noteInput, { target: { value: 'Thối nhầm cho khách bàn 3' } });
    fireEvent.click(screen.getByRole('button', { name: /Xác nhận đóng ca/i }));

    await waitFor(() => {
      expect(closeSpy).toHaveBeenCalledWith(1_400_000, 'Thối nhầm cho khách bàn 3');
    });
  });

  it('StaffOrdersPage + ApprovalCodeModal: gặp APPROVAL_REQUIRED mở hộp thoại, báo lỗi khi APPROVAL_INVALID và cho nhập lại', async () => {
    setStaffUser(['ORDER_VIEW_ALL', 'ORDER_CONFIRM']);

    const paidOrder: Order = {
      id: 77,
      code: 'ORD-0077',
      branchId: 1,
      channel: 'POS',
      serviceType: 'TAKE_AWAY',
      status: 'CONFIRMED',
      paymentStatus: 'PAID',
      paymentMethod: 'CASH',
      customerId: null,
      customerName: 'Khách lẻ',
      customerPhone: null,
      tableId: null,
      tableName: null,
      pickupAt: null,
      delivery: null,
      items: [
        {
          id: 1,
          productId: 1,
          productName: 'Latte nóng',
          quantity: 1,
          unitPrice: 45_000,
          lineTotal: 45_000,
          chosen: [],
          note: null,
          prepStatus: 'QUEUED',
        },
      ],
      subtotal: 45_000,
      voucherCode: null,
      voucherDiscount: 0,
      pointsUsed: 0,
      pointsDiscount: 0,
      deliveryFee: 0,
      total: 45_000,
      refundedTotal: 0,
      note: null,
      etaMinutes: null,
      reason: null,
      createdBy: null,
      createdAt: '2026-12-21T09:00:00+07:00',
      confirmedAt: '2026-12-21T09:01:00+07:00',
      readyAt: null,
      completedAt: null,
      updatedAt: '2026-12-21T09:01:00+07:00',
    };

    vi.spyOn(staffApi, 'orders').mockResolvedValue({
      content: [
        {
          id: 77,
          code: 'ORD-0077',
          channel: 'POS',
          serviceType: 'TAKE_AWAY',
          status: 'CONFIRMED',
          paymentStatus: 'PAID',
          tableName: null,
          customerName: 'Khách lẻ',
          total: 45_000,
          itemCount: 1,
          firstItemName: 'Latte nóng',
          createdAt: '2026-12-21T09:00:00+07:00',
          pickupAt: null,
        },
      ],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
    });
    vi.spyOn(orderApi, 'get').mockResolvedValue(paidOrder);

    const cancelSpy = vi
      .spyOn(staffApi, 'cancel')
      .mockRejectedValueOnce(new ApiError(403, 'APPROVAL_REQUIRED', 'Cần mã xác nhận'))
      .mockRejectedValueOnce(new ApiError(400, 'APPROVAL_INVALID', 'Mã không hợp lệ'))
      .mockResolvedValueOnce({ ...paidOrder, status: 'CANCELLED' });

    renderWithProviders(<StaffOrdersPage />);

    // Mở chi tiết đơn
    fireEvent.click(await screen.findByText('ORD-0077'));
    fireEvent.click(await screen.findByRole('button', { name: /Huỷ đơn/i }));

    // Nhập lý do huỷ
    const reasonInput = await screen.findByLabelText('Lý do huỷ');
    fireEvent.change(reasonInput, { target: { value: 'Khách đổi ý' } });
    fireEvent.click(screen.getByRole('button', { name: /Xác nhận huỷ/i }));

    // ApprovalCodeModal mở ra khi gặp APPROVAL_REQUIRED
    const codeInput = await screen.findByLabelText('Mã xác nhận 6 số');
    fireEvent.change(codeInput, { target: { value: '111111' } });
    fireEvent.click(screen.getByRole('button', { name: /Xác nhận mã/i }));

    // Gặp APPROVAL_INVALID -> hiện alert lỗi rõ
    const alert = await screen.findByRole('alert');
    expect(alert.textContent).toContain('Mã xác nhận sai');

    // Nhập lại mã đúng
    fireEvent.change(codeInput, { target: { value: '654321' } });
    fireEvent.click(screen.getByRole('button', { name: /Xác nhận mã/i }));

    await waitFor(() => {
      expect(cancelSpy).toHaveBeenLastCalledWith(77, 'Khách đổi ý', '654321');
    });
  });

  it('RefundsPage: từ chối hoàn tiền thiếu ghi chú bị chặn không gọi API', async () => {
    setStaffUser(['REFUND_EXECUTE']);
    const pendingRefund: Refund = {
      id: 3,
      orderId: 50,
      orderCode: 'ORD-0050',
      amount: 45_000,
      reason: 'Pha nhầm món',
      status: 'REQUESTED',
      method: 'CASH',
      requestedBy: { id: 2, name: 'Trần Phục Vụ' },
      decidedBy: null,
      decisionNote: null,
      createdAt: '2026-12-21T08:30:00+07:00',
      decidedAt: null,
    };

    vi.spyOn(refundsApi, 'list').mockResolvedValue({
      content: [pendingRefund],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
    });
    const rejectSpy = vi.spyOn(refundsApi, 'reject').mockResolvedValue({
      ...pendingRefund,
      status: 'REJECTED',
      decisionNote: 'Không đủ căn cứ',
    });

    renderWithProviders(<RefundsPage />);

    expect(await screen.findByText('ORD-0050')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: /Từ chối/i }));

    // Gửi khi trống ghi chú -> bị chặn
    fireEvent.click(await screen.findByRole('button', { name: /Xác nhận từ chối/i }));
    expect(rejectSpy).not.toHaveBeenCalled();
    expect(await screen.findByText('Vui lòng nhập lý do từ chối hoàn tiền.')).toBeTruthy();

    // Nhập ghi chú -> gửi thành công
    fireEvent.change(screen.getByLabelText('Lý do từ chối'), {
      target: { value: 'Không đủ căn cứ' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Xác nhận từ chối/i }));

    await waitFor(() => {
      expect(rejectSpy).toHaveBeenCalledWith(3, 'Không đủ căn cứ');
    });
  });

  it('StaffSchedulePage: chấm công vào 2 lần hiện ALREADY_CHECKED_IN và ca trùng giờ hiện lỗi server', async () => {
    setStaffUser(['HR_SELF', 'SCHEDULE_MANAGE']);
    vi.spyOn(hrApi, 'schedule').mockResolvedValue([]);
    vi.spyOn(hrApi, 'staff').mockResolvedValue([
      { userId: 10, fullName: 'Nguyễn Thu Ngân', role: 'CASHIER', phone: null, hourlyRate: 30_000, active: true },
    ]);
    vi.spyOn(hrApi, 'attendance').mockResolvedValue([]);
    vi.spyOn(hrApi, 'swapRequests').mockResolvedValue([]);
    vi.spyOn(hrApi, 'myPayroll').mockResolvedValue({
      userId: 10,
      name: 'Nguyễn Thu Ngân',
      month: '2026-12',
      regularMinutes: 480,
      overtimeMinutes: 60,
      hourlyRate: 30_000,
      gross: 270_000,
      net: 270_000,
      finalized: false,
    });

    vi.spyOn(hrApi, 'checkIn').mockRejectedValue(
      new ApiError(409, 'ALREADY_CHECKED_IN', 'Đã điểm danh.'),
    );
    vi.spyOn(hrApi, 'createSchedule').mockRejectedValue(
      new ApiError(409, 'CONFLICT', 'Ca làm bị trùng giờ'),
    );

    renderWithProviders(<StaffSchedulePage />);

    // Chấm công vào lần 2 -> ALREADY_CHECKED_IN
    const checkInBtn = await screen.findByRole('button', { name: /Chấm công vào/i });
    fireEvent.click(checkInBtn);

    const alerts = await screen.findAllByRole('alert');
    expect(alerts.some((a) => a.textContent?.includes('Đã điểm danh'))).toBe(true);

    // Mở modal thêm ca trùng giờ -> hiện thông báo lỗi server trong modal
    fireEvent.click(screen.getByRole('button', { name: /Thêm ca làm/i }));
    const staffSelect = await screen.findByLabelText('Chọn nhân viên');
    fireEvent.change(staffSelect, { target: { value: '10' } });
    fireEvent.click(screen.getByRole('button', { name: 'Thêm ca' }));

    await waitFor(() => {
      const modalAlerts = screen.getAllByRole('alert');
      expect(modalAlerts.some((a) => a.textContent?.includes('xung đột'))).toBe(true);
    });
  });

  it('SplitBillModal: hiển thị chính xác số tiền từng bill do server trả về', async () => {
    const order: Order = {
      id: 88,
      code: 'ORD-0088',
      branchId: 1,
      channel: 'QR_TABLE',
      serviceType: 'DINE_IN',
      status: 'CONFIRMED',
      paymentStatus: 'UNPAID',
      paymentMethod: null,
      customerId: null,
      customerName: 'Bàn 4',
      customerPhone: null,
      tableId: 4,
      tableName: 'Bàn 4',
      pickupAt: null,
      delivery: null,
      items: [
        {
          id: 101,
          productId: 1,
          productName: 'Cà phê sữa đá',
          quantity: 1,
          unitPrice: 35_000,
          lineTotal: 35_000,
          chosen: [],
          note: null,
          prepStatus: 'DONE',
        },
        {
          id: 102,
          productId: 2,
          productName: 'Trà đào cam sả',
          quantity: 1,
          unitPrice: 45_000,
          lineTotal: 45_000,
          chosen: [],
          note: null,
          prepStatus: 'DONE',
        },
      ],
      subtotal: 80_000,
      voucherCode: 'GIAM10K',
      voucherDiscount: 10_000,
      pointsUsed: 0,
      pointsDiscount: 0,
      deliveryFee: 0,
      total: 70_000,
      refundedTotal: 0,
      note: null,
      etaMinutes: null,
      reason: null,
      createdBy: null,
      createdAt: '2026-12-21T10:00:00+07:00',
      confirmedAt: '2026-12-21T10:01:00+07:00',
      readyAt: null,
      completedAt: null,
      updatedAt: '2026-12-21T10:01:00+07:00',
    };

    // Server tính tỷ lệ giảm giá khác với lineTotal thuần túy: 30.625 và 39.375
    const serverBills: Bill[] = [
      { id: 1, orderId: 88, label: 'Bill 1', orderItemIds: [101], amount: 30_625, paid: false },
      { id: 2, orderId: 88, label: 'Bill 2', orderItemIds: [102], amount: 39_375, paid: false },
    ];

    vi.spyOn(paymentApi, 'bills').mockResolvedValue([]);
    const splitSpy = vi.spyOn(paymentApi, 'splitBills').mockResolvedValue(serverBills);

    renderWithProviders(<SplitBillModal order={order} open onClose={vi.fn()} />);

    fireEvent.click(await screen.findByRole('button', { name: /Xác nhận tách bill/i }));

    await waitFor(() => {
      expect(splitSpy).toHaveBeenCalledWith(88, [
        { label: 'Bill 1', orderItemIds: [101] },
        { label: 'Bill 2', orderItemIds: [102] },
      ]);
    });

    expect((await screen.findByTestId('split-bill-amount-1')).textContent).toBe('30.625 ₫');
    expect(screen.getByTestId('split-bill-amount-2').textContent).toBe('39.375 ₫');
  });
});
