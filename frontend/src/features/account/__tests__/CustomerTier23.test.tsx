// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

vi.hoisted(() => {
  const store = new Map<string, string>();
  const memoryStorage: Storage = {
    get length() {
      return store.size;
    },
    clear: () => store.clear(),
    getItem: (k: string) => store.get(k) ?? null,
    key: (i: number) => Array.from(store.keys())[i] ?? null,
    removeItem: (k: string) => {
      store.delete(k);
    },
    setItem: (k: string, v: string) => {
      store.set(k, String(v));
    },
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
import { CartPage } from '@/features/cart/CartPage';
import { validateAndResizeImage } from '@/features/orders/OrderReviewPage';
import { GroupOrderPage, groupTokenKey } from '@/features/group/GroupOrderPage';
import { QuizPage } from '@/features/quiz/QuizPage';
import { ReservationNewPage } from '@/features/reservations/ReservationNewPage';
import {
  cartApi,
  catalogApi,
  groupOrdersApi,
  loyaltyApi,
  orderApi,
  quizApi,
  storeApi,
  systemApi,
} from '@/api/endpoints';
import { ApiError } from '@/api/errors';
import { VOUCHER_REJECT_MESSAGE } from '@/lib/voucher';
import { useAuthStore } from '@/store/authStore';
import type {
  Cart,
  GroupOrder,
  PriceQuote,
  QuizQuestion,
  ReservationSlot,
  SystemFeatures,
  VoucherRejectReason,
} from '@/types/api';

const allFeaturesOn: SystemFeatures = {
  services: { gateway: 'UP', marketing: 'UP', store: 'UP', order: 'UP' },
  features: {
    kds: true,
    payments: true,
    refunds: true,
    shifts: true,
    delivery: true,
    inventory: true,
    loyalty: true,
    vouchers: true,
    reviews: true,
    crm: true,
    reports: true,
    finance: true,
    audit: true,
    hr: true,
    groupOrder: true,
    quiz: true,
    reservations: true,
    multiBranch: true,
  },
  time: '2026-12-21T10:00:00+07:00',
};

const sampleCart: Cart = {
  items: [
    {
      itemKey: 'p1',
      productId: 1,
      productName: 'Cà phê sữa đá',
      imageUrl: null,
      chosen: [],
      quantity: 2,
      unitPrice: 29000,
      lineTotal: 58000,
      note: null,
      available: true,
      issue: null,
    },
  ],
  itemCount: 2,
  subtotal: 58000,
};

const ALL_11_REASONS: VoucherRejectReason[] = [
  'NOT_FOUND',
  'INACTIVE',
  'NOT_STARTED',
  'EXPIRED',
  'MIN_ORDER',
  'TIME_WINDOW',
  'WEEKDAY',
  'CHANNEL',
  'TIER',
  'USED_UP',
  'USER_LIMIT',
];

function renderWithProviders(ui: React.ReactNode, initialEntries: string[] = ['/']) {
  const qc = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  });
  return render(
    <QueryClientProvider client={qc}>
      <MemoryRouter initialEntries={initialEntries}>{ui}</MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('Customer Tier 2 & 3 UI', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
    useAuthStore.getState().logout();
    vi.spyOn(systemApi, 'features').mockResolvedValue(allFeaturesOn);
  });

  afterEach(() => {
    cleanup();
  });

  describe('CartPage — đủ 11 lý do VoucherRejectReason bằng tiếng Việt', () => {
    it.each(ALL_11_REASONS)('hiển thị đúng thông báo tiếng Việt cho lý do %s', async (reason) => {
      vi.spyOn(cartApi, 'get').mockResolvedValue(sampleCart);
      vi.spyOn(storeApi, 'pickupSlots').mockResolvedValue([
        {
          start: '2026-12-21T10:30:00+07:00',
          end: '2026-12-21T10:45:00+07:00',
          remaining: 5,
          available: true,
        },
      ]);
      vi.spyOn(loyaltyApi, 'me').mockResolvedValue({
        points: 100,
        tier: 'SILVER',
        spend12m: 1500000,
        nextTier: 'GOLD',
        amountToNextTier: 1500000,
        multiplier: 1.2,
      });

      const quote: PriceQuote = {
        subtotal: 58000,
        voucherDiscount: 0,
        pointsDiscount: 0,
        deliveryFee: 0,
        total: 58000,
        pointsToEarn: 5,
        voucher: { valid: false, discount: 0, reason, voucher: null },
        problems: [{ code: 'VOUCHER_INVALID', message: 'Mã giảm giá không hợp lệ.' }],
      };
      vi.spyOn(orderApi, 'quote').mockResolvedValue(quote);

      renderWithProviders(<CartPage />, ['/cart']);

      const expectedText = VOUCHER_REJECT_MESSAGE[reason];
      await waitFor(() => {
        expect(screen.getByText(expectedText)).toBeTruthy();
      });
    });
  });

  describe('validateAndResizeImage', () => {
    it('chặn file sai định dạng (application/pdf) với mã UNSUPPORTED_MEDIA_TYPE', async () => {
      const pdfFile = new File(['%PDF-1.4'], 'receipt.pdf', { type: 'application/pdf' });
      await expect(validateAndResizeImage(pdfFile)).rejects.toMatchObject({
        code: 'UNSUPPORTED_MEDIA_TYPE',
      });
    });

    it('chấp nhận ảnh hợp lệ (jpeg/png/webp <= 2MB)', async () => {
      const jpg = new File([new Uint8Array(1024)], 'coffee.jpg', { type: 'image/jpeg' });
      const png = new File([new Uint8Array(1024)], 'latte.png', { type: 'image/png' });
      const webp = new File([new Uint8Array(1024)], 'matcha.webp', { type: 'image/webp' });

      expect(await validateAndResizeImage(jpg)).toBe(jpg);
      expect(await validateAndResizeImage(png)).toBe(png);
      expect(await validateAndResizeImage(webp)).toBe(webp);
    });
  });

  describe('GroupOrderPage', () => {
    const baseOpenGroup: GroupOrder = {
      code: 'GRP99',
      status: 'OPEN',
      channel: 'PICKUP',
      tableToken: null,
      participants: [{ id: 'p-host', displayName: 'Chủ quán', isHost: true }],
      items: [
        {
          itemKey: 'k1',
          productId: 1,
          productName: 'Bạc xỉu',
          imageUrl: null,
          chosen: [],
          quantity: 2,
          unitPrice: 49000,
          lineTotal: 98000,
          note: null,
          available: true,
          issue: null,
          addedBy: 'Lan',
        },
      ],
      subtotal: 98000,
      expiresAt: '2026-12-21T12:00:00+07:00',
      orderId: null,
      shareUrl: '/g/GRP99',
    };

    it('lưu participantToken vào localStorage khi tham gia và đọc lại khi mở lại trang', async () => {
      vi.spyOn(groupOrdersApi, 'get').mockResolvedValue(baseOpenGroup);
      vi.spyOn(catalogApi, 'products').mockResolvedValue({
        content: [],
        page: 0,
        size: 12,
        totalElements: 0,
        totalPages: 0,
      });
      const joinSpy = vi.spyOn(groupOrdersApi, 'join').mockResolvedValue({
        participantToken: 'tok-lan-123',
        group: {
          ...baseOpenGroup,
          participants: [
            ...baseOpenGroup.participants,
            { id: 'p-2', displayName: 'Lan', isHost: false },
          ],
        },
      });

      const { unmount } = renderWithProviders(
        <Routes>
          <Route path="/g/:code" element={<GroupOrderPage />} />
        </Routes>,
        ['/g/GRP99'],
      );

      // Chưa có token -> hiện form nhập tên
      const nameInput = await screen.findByPlaceholderText('vd: Lan, Minh…');
      fireEvent.change(nameInput, { target: { value: 'Lan' } });
      fireEvent.click(screen.getByRole('button', { name: 'Tham gia nhóm' }));

      await waitFor(() => {
        expect(joinSpy).toHaveBeenCalledWith('GRP99', 'Lan');
        expect(localStorage.getItem(groupTokenKey('GRP99'))).toBe('tok-lan-123');
      });

      // Hiển thị định dạng "Lan · 2 món · 98.000đ"
      expect(await screen.findByText('Lan · 2 món · 98.000đ')).toBeTruthy();

      // Mở lại trang -> đọc lại token từ localStorage, không hiện form join nữa
      unmount();
      renderWithProviders(
        <Routes>
          <Route path="/g/:code" element={<GroupOrderPage />} />
        </Routes>,
        ['/g/GRP99'],
      );

      await waitFor(() => {
        expect(screen.getByText('Chọn nhanh món vào nhóm')).toBeTruthy();
      });
      expect(screen.queryByRole('button', { name: 'Tham gia nhóm' })).toBeNull();
    });

    it('hiển thị màn hình LOCKED khi đơn nhóm đã khoá', async () => {
      vi.spyOn(groupOrdersApi, 'get').mockResolvedValue({
        ...baseOpenGroup,
        status: 'LOCKED',
      });

      renderWithProviders(
        <Routes>
          <Route path="/g/:code" element={<GroupOrderPage />} />
        </Routes>,
        ['/g/GRP99'],
      );

      expect(await screen.findByText('Đơn nhóm đã khoá')).toBeTruthy();
      expect(screen.getByText('Chờ chủ nhóm đặt')).toBeTruthy();
    });

    it('hiển thị màn hình EXPIRED khi đơn nhóm đã hết hạn', async () => {
      vi.spyOn(groupOrdersApi, 'get').mockRejectedValue(
        new ApiError(410, 'GROUP_ORDER_EXPIRED', 'Đơn nhóm đã hết hạn.'),
      );

      renderWithProviders(
        <Routes>
          <Route path="/g/:code" element={<GroupOrderPage />} />
        </Routes>,
        ['/g/GRP99'],
      );

      expect(await screen.findByText('Đơn nhóm đã hết hạn')).toBeTruthy();
    });
  });

  describe('QuizPage', () => {
    it('đi tới câu tiếp theo và quay lại câu trước được', async () => {
      const questions: QuizQuestion[] = [
        {
          id: 1,
          text: 'Bạn thích độ đậm cà phê nào?',
          options: [
            { id: 101, label: 'Đậm mạnh tỉnh táo' },
            { id: 102, label: 'Nhẹ nhàng thanh tao' },
          ],
        },
        {
          id: 2,
          text: 'Bạn có thích sữa không?',
          options: [
            { id: 201, label: 'Có, béo ngậy' },
            { id: 202, label: 'Không, uống đen' },
          ],
        },
      ];
      vi.spyOn(quizApi, 'questions').mockResolvedValue({ questions });

      renderWithProviders(<QuizPage />, ['/quiz']);

      // Câu 1
      expect(await screen.findByText('Bạn thích độ đậm cà phê nào?')).toBeTruthy();
      const nextBtn = screen.getByRole('button', { name: /Tiếp theo/i });
      expect((nextBtn as HTMLButtonElement).disabled).toBe(true);

      // Chọn đáp án câu 1 rồi đi tiếp
      fireEvent.click(screen.getByRole('button', { name: 'Đậm mạnh tỉnh táo' }));
      expect((nextBtn as HTMLButtonElement).disabled).toBe(false);
      fireEvent.click(nextBtn);

      // Câu 2
      expect(await screen.findByText('Bạn có thích sữa không?')).toBeTruthy();
      expect(screen.getByText('Câu 2 / 2')).toBeTruthy();

      // Quay lại câu 1
      fireEvent.click(screen.getByRole('button', { name: /Quay lại/i }));
      expect(await screen.findByText('Bạn thích độ đậm cà phê nào?')).toBeTruthy();
      expect(screen.getByText('Câu 1 / 2')).toBeTruthy();
    });
  });

  describe('ReservationNewPage', () => {
    it('khoá (disable) khung giờ hết chỗ và cho chọn khung giờ còn bàn', async () => {
      const slots: ReservationSlot[] = [
        { start: '2026-12-21T09:00:00+07:00', available: true, tablesLeft: 3 },
        { start: '2026-12-21T10:30:00+07:00', available: false, tablesLeft: 0 },
      ];
      vi.spyOn(storeApi, 'reservationsAvailability').mockResolvedValue(slots);

      renderWithProviders(<ReservationNewPage />, ['/reservations/new']);

      const fullSlotBtn = (await screen.findByText('Hết chỗ')).closest('button')!;
      const availSlotBtn = screen.getByText('Còn 3 bàn').closest('button')!;

      expect(fullSlotBtn.disabled).toBe(true);
      expect(availSlotBtn.disabled).toBe(false);
    });
  });
});
