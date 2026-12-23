import type { MemberTier, OrderChannel, Voucher, VoucherRejectReason } from '@/types/api';

const vndFormatter = new Intl.NumberFormat('vi-VN');

function formatDong(amount: number): string {
  return `${vndFormatter.format(Math.round(amount))}đ`;
}

const WEEKDAY_NAME: Record<number, string> = {
  1: 'thứ Hai',
  2: 'thứ Ba',
  3: 'thứ Tư',
  4: 'thứ Năm',
  5: 'thứ Sáu',
  6: 'thứ Bảy',
  7: 'Chủ Nhật',
};

const CHANNEL_TEXT: Record<OrderChannel, string> = {
  QR_TABLE: 'tại bàn',
  PICKUP: 'hẹn lấy',
  DELIVERY: 'giao hàng',
  POS: 'tại quầy',
};

const TIER_TEXT: Record<MemberTier, string> = {
  MEMBER: 'Thành viên',
  SILVER: 'Bạc',
  GOLD: 'Vàng',
  DIAMOND: 'Kim Cương',
};

function formatWeekdays(days: number[]): string {
  const unique = Array.from(new Set(days.filter((d) => d >= 1 && d <= 7))).sort((a, b) => a - b);
  if (unique.length === 0) return '';

  const runs: [number, number][] = [];
  let start = unique[0];
  let end = unique[0];
  for (let i = 1; i < unique.length; i++) {
    if (unique[i] === end + 1) {
      end = unique[i];
    } else {
      runs.push([start, end]);
      start = unique[i];
      end = unique[i];
    }
  }
  runs.push([start, end]);

  return runs
    .map(([s, e]) => {
      if (e - s >= 2) return `${WEEKDAY_NAME[s]} đến ${WEEKDAY_NAME[e]}`;
      if (e - s === 1) return `${WEEKDAY_NAME[s]}, ${WEEKDAY_NAME[e]}`;
      return WEEKDAY_NAME[s];
    })
    .join(', ');
}

function formatChannels(channels: OrderChannel[]): string {
  const names = Array.from(new Set(channels)).map((ch) => CHANNEL_TEXT[ch]);
  if (names.length === 0) return '';
  if (names.length === 1) return names[0];
  if (names.length === 2) return `${names[0]} và ${names[1]}`;
  return `${names.slice(0, -1).join(', ')} và ${names[names.length - 1]}`;
}

export type VoucherDescribable = Pick<Voucher, 'type' | 'value'> &
  Partial<Pick<Voucher, 'maxDiscount' | 'minOrder' | 'timeWindow' | 'weekdays' | 'channels' | 'minTier'>>;

export function describeVoucher(v: VoucherDescribable): string {
  const parts: string[] = [];

  if (v.type === 'PERCENT') {
    parts.push(`Giảm ${v.value}%`);
    if (v.maxDiscount !== null && v.maxDiscount !== undefined && v.maxDiscount > 0) {
      parts.push(`tối đa ${formatDong(v.maxDiscount)}`);
    }
  } else {
    parts.push(`Giảm ${formatDong(v.value)}`);
  }

  if (v.minOrder !== null && v.minOrder !== undefined && v.minOrder > 0) {
    parts.push(`đơn từ ${formatDong(v.minOrder)}`);
  }

  const timeStr = v.timeWindow ? `${v.timeWindow.from}–${v.timeWindow.to}` : '';
  const weekdayStr = v.weekdays && v.weekdays.length > 0 ? formatWeekdays(v.weekdays) : '';
  if (timeStr && weekdayStr) {
    parts.push(`${timeStr} ${weekdayStr}`);
  } else if (timeStr) {
    parts.push(timeStr);
  } else if (weekdayStr) {
    parts.push(weekdayStr);
  }

  if (v.channels && v.channels.length > 0) {
    const chStr = formatChannels(v.channels);
    if (chStr) parts.push(chStr);
  }

  if (v.minTier) {
    parts.push(v.minTier === 'DIAMOND' ? `hạng ${TIER_TEXT[v.minTier]}` : `từ hạng ${TIER_TEXT[v.minTier]}`);
  }

  return parts.join(', ');
}

export const VOUCHER_REJECT_MESSAGE: Record<VoucherRejectReason, string> = {
  NOT_FOUND: 'Không tìm thấy mã giảm giá này.',
  INACTIVE: 'Mã giảm giá hiện đang tạm ngưng.',
  NOT_STARTED: 'Mã giảm giá chưa đến thời gian áp dụng.',
  EXPIRED: 'Mã giảm giá đã hết hạn sử dụng.',
  MIN_ORDER: 'Đơn hàng chưa đạt giá trị tối thiểu để áp dụng mã.',
  TIME_WINDOW: 'Mã chỉ áp dụng trong khung giờ quy định.',
  WEEKDAY: 'Mã không áp dụng vào ngày hôm nay.',
  CHANNEL: 'Mã không áp dụng cho kênh đặt hàng này.',
  TIER: 'Hạng thành viên của bạn chưa đủ để dùng mã này.',
  USED_UP: 'Mã giảm giá đã hết lượt sử dụng.',
  USER_LIMIT: 'Bạn đã sử dụng hết số lần cho phép của mã này.',
};
