import { describe, expect, it } from 'vitest';
import { formatCountdown, formatVND, minutesUntil, parseVND } from '@/lib/format';
import { ERROR_MESSAGES, messageForCode, NETWORK_MESSAGE } from '@/lib/errorMessages';
import { createIdempotencyStore, uuid } from '@/lib/idempotency';
import { defaultSelections, toSelections, unitPriceOf, validateSelections } from '@/components/ui/OptionPicker';
import type { OptionGroup, Product } from '@/types/api';

describe('format utilities', () => {
  it('formats VND currency correctly', () => {
    expect(formatVND(29000)).toBe('29.000 ₫');
    expect(formatVND(0)).toBe('0 ₫');
    expect(formatVND(null)).toBe('—');
    expect(formatVND(undefined)).toBe('—');
    expect(formatVND(53400.6)).toBe('53.401 ₫');
  });

  it('parses VND strings to integer', () => {
    expect(parseVND('120.000 ₫')).toBe(120000);
    expect(parseVND('50000')).toBe(50000);
    expect(parseVND('')).toBe(0);
  });

  it('formats countdown and minutesUntil', () => {
    const now = Date.parse('2026-12-18T10:00:00Z');
    expect(formatCountdown('2026-12-18T10:05:00Z', now)).toBe('5:00');
    expect(formatCountdown('2026-12-18T09:58:30Z', now)).toBe('-1:30');
    expect(minutesUntil('2026-12-18T10:08:00Z', now)).toBe(8);
  });
});

describe('errorMessages', () => {
  it('maps known ErrorCode and NETWORK_ERROR to Vietnamese messages', () => {
    expect(messageForCode('NETWORK_ERROR')).toBe(NETWORK_MESSAGE);
    expect(messageForCode('APPROVAL_REQUIRED')).toBe(ERROR_MESSAGES.APPROVAL_REQUIRED);
    expect(messageForCode('TENDERED_TOO_LOW')).toBe(ERROR_MESSAGES.TENDERED_TOO_LOW);
    expect(messageForCode('FEATURE_UNAVAILABLE')).toBe(ERROR_MESSAGES.FEATURE_UNAVAILABLE);
    expect(messageForCode('UNKNOWN_CODE', 'Fallback msg')).toBe('Fallback msg');
    expect(messageForCode(undefined)).toBe('Đã có lỗi xảy ra.');
  });
});

describe('idempotency store', () => {
  it('generates valid uuid v4 format', () => {
    expect(uuid()).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i);
  });

  it('reuses key for identical body, rotates on changed body or reset', () => {
    const store = createIdempotencyStore();
    const k1 = store.keyFor({ channel: 'POS', total: 50000 });
    const k2 = store.keyFor({ channel: 'POS', total: 50000 });
    expect(k1).toBe(k2);

    const k3 = store.keyFor({ channel: 'POS', total: 60000 });
    expect(k3).not.toBe(k1);

    store.reset();
    const k4 = store.keyFor({ channel: 'POS', total: 60000 });
    expect(k4).not.toBe(k3);
  });
});

describe('OptionPicker pure helpers', () => {
  const groups: OptionGroup[] = [
    {
      id: 1, code: 'SIZE', name: 'Size', selectionType: 'SINGLE', required: true, minSelect: 1, maxSelect: 1,
      options: [
        { id: 10, name: 'M', extraPrice: 0, available: true, isDefault: true },
        { id: 11, name: 'L', extraPrice: 6000, available: true, isDefault: false },
      ],
    },
    {
      id: 2, code: 'TOPPING', name: 'Topping', selectionType: 'MULTI', required: false, minSelect: 0, maxSelect: 2,
      options: [
        { id: 20, name: 'Trân châu', extraPrice: 8000, available: true, isDefault: false },
        { id: 21, name: 'Yến mạch', extraPrice: 10000, available: true, isDefault: false },
        { id: 22, name: 'Kem', extraPrice: 10000, available: true, isDefault: false },
      ],
    },
  ];

  const product = { basePrice: 29000, optionGroups: groups } as Product;

  it('computes default selections, validates constraints, and calculates unit price', () => {
    const def = defaultSelections(groups);
    expect(def).toEqual({ 1: [10], 2: [] });
    expect(validateSelections(groups, def)).toEqual({});
    expect(unitPriceOf(product, { 1: [11], 2: [20, 21] })).toBe(53000);
    expect(toSelections({ 1: [11], 2: [] })).toEqual([{ groupId: 1, optionIds: [11] }]);

    // Missing required group
    expect(validateSelections(groups, { 1: [], 2: [] })[1]).toBeTruthy();
    // Exceeds maxSelect
    expect(validateSelections(groups, { 1: [10], 2: [20, 21, 22] })[2]).toBeTruthy();
  });
});

