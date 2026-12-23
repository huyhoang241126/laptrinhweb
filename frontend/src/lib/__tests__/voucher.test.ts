import { describe, expect, it } from 'vitest';
import { describeVoucher, VOUCHER_REJECT_MESSAGE } from '@/lib/voucher';
import type { VoucherRejectReason } from '@/types/api';

describe('describeVoucher', () => {
  it('describes full PERCENT voucher with maxDiscount, minOrder, timeWindow, weekday range and channels', () => {
    const desc = describeVoucher({
      type: 'PERCENT',
      value: 10,
      maxDiscount: 20000,
      minOrder: 80000,
      timeWindow: { from: '14:00', to: '17:00' },
      weekdays: [1, 2, 3, 4, 5],
      channels: ['QR_TABLE', 'PICKUP'],
      minTier: null,
    });
    expect(desc).toBe('Giảm 10%, tối đa 20.000đ, đơn từ 80.000đ, 14:00–17:00 thứ Hai đến thứ Sáu, tại bàn và hẹn lấy');
  });

  it('describes FIXED voucher without optional constraints', () => {
    expect(describeVoucher({ type: 'FIXED', value: 15000, maxDiscount: null, minOrder: 0 })).toBe('Giảm 15.000đ');
  });

  it('describes PERCENT voucher without maxDiscount and with minTier', () => {
    expect(
      describeVoucher({
        type: 'PERCENT',
        value: 20,
        maxDiscount: null,
        minOrder: 100000,
        minTier: 'GOLD',
      }),
    ).toBe('Giảm 20%, đơn từ 100.000đ, từ hạng Vàng');

    expect(
      describeVoucher({
        type: 'FIXED',
        value: 50000,
        minTier: 'DIAMOND',
      }),
    ).toBe('Giảm 50.000đ, hạng Kim Cương');
  });

  it('groups consecutive weekdays and handles non-consecutive days', () => {
    expect(describeVoucher({ type: 'FIXED', value: 10000, weekdays: [6, 7] })).toBe('Giảm 10.000đ, thứ Bảy, Chủ Nhật');
    expect(describeVoucher({ type: 'FIXED', value: 10000, weekdays: [1, 3, 5] })).toBe('Giảm 10.000đ, thứ Hai, thứ Tư, thứ Sáu');
    expect(describeVoucher({ type: 'FIXED', value: 10000, weekdays: [5, 1, 2, 3, 7] })).toBe('Giảm 10.000đ, thứ Hai đến thứ Tư, thứ Sáu, Chủ Nhật');
    expect(describeVoucher({ type: 'FIXED', value: 10000, weekdays: [1, 2, 3, 4, 5, 6, 7] })).toBe('Giảm 10.000đ, thứ Hai đến Chủ Nhật');
  });

  it('formats timeWindow alone and various channel counts', () => {
    expect(
      describeVoucher({
        type: 'PERCENT',
        value: 15,
        timeWindow: { from: '07:00', to: '10:00' },
        channels: ['DELIVERY'],
      }),
    ).toBe('Giảm 15%, 07:00–10:00, giao hàng');

    expect(
      describeVoucher({
        type: 'FIXED',
        value: 20000,
        channels: ['QR_TABLE', 'PICKUP', 'DELIVERY', 'POS'],
      }),
    ).toBe('Giảm 20.000đ, tại bàn, hẹn lấy, giao hàng và tại quầy');
  });
});

describe('VOUCHER_REJECT_MESSAGE', () => {
  const allReasons: VoucherRejectReason[] = [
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

  it('contains a clear Vietnamese message for all 11 VoucherRejectReason values', () => {
    expect(Object.keys(VOUCHER_REJECT_MESSAGE)).toHaveLength(11);
    for (const reason of allReasons) {
      expect(typeof VOUCHER_REJECT_MESSAGE[reason]).toBe('string');
      expect(VOUCHER_REJECT_MESSAGE[reason].trim().length).toBeGreaterThan(5);
    }
  });
});
