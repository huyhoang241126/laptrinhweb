import type { OrderStatus, PaymentStatus, TableStatus, Role, OrderChannel, PrepStatus, FlavorTag, DietaryTag, PaymentMethod } from '@/types/api';
export const ORDER_STATUS_LABEL: Record<OrderStatus, string> = {
  PENDING: 'Chờ xác nhận', CONFIRMED: 'Đã xác nhận', PREPARING: 'Đang pha chế', READY: 'Sẵn sàng',
  DELIVERING: 'Đang giao', COMPLETED: 'Hoàn tất', CANCELLED: 'Đã huỷ', REJECTED: 'Bị từ chối',
};
export const ORDER_STATUS_COLOR: Record<OrderStatus, string> = {
  PENDING: 'bg-amber-100 text-amber-800', CONFIRMED: 'bg-sky-100 text-sky-800', PREPARING: 'bg-orange-100 text-orange-800',
  READY: 'bg-sage/20 text-sage', DELIVERING: 'bg-indigo-100 text-indigo-800', COMPLETED: 'bg-sage/30 text-espresso',
  CANCELLED: 'bg-brick/15 text-brick', REJECTED: 'bg-brick/15 text-brick',
};
export const PAYMENT_STATUS_LABEL: Record<PaymentStatus, string> = {
  UNPAID: 'Chưa thanh toán', PAID: 'Đã thanh toán', PARTIALLY_REFUNDED: 'Hoàn một phần', REFUNDED: 'Đã hoàn tiền',
};
export const TABLE_STATUS_LABEL: Record<TableStatus, string> = {
  EMPTY: 'Trống', OCCUPIED: 'Có khách', AWAITING_PAYMENT: 'Chờ thanh toán', RESERVED: 'Đã đặt',
};
export const TABLE_STATUS_COLOR: Record<TableStatus, string> = {
  EMPTY: 'bg-sage/15 border-sage text-sage', OCCUPIED: 'bg-caramel/15 border-caramel text-roast',
  AWAITING_PAYMENT: 'bg-brick/15 border-brick text-brick', RESERVED: 'bg-sky-100 border-sky-500 text-sky-800',
};
export const ROLE_LABEL: Record<Role, string> = {
  GUEST: 'Khách tại bàn', CUSTOMER: 'Khách hàng', WAITER: 'Phục vụ', BARISTA: 'Pha chế', CASHIER: 'Thu ngân', SHIFT_MANAGER: 'Quản lý ca', OWNER: 'Chủ quán',
};
export const CHANNEL_LABEL: Record<OrderChannel, string> = { QR_TABLE: 'QR tại bàn', PICKUP: 'Mang đi (hẹn giờ)', DELIVERY: 'Giao hàng', POS: 'Tại quầy' };
export const PREP_LABEL: Record<PrepStatus, string> = { QUEUED: 'Chờ', MAKING: 'Đang pha', DONE: 'Xong' };
export const METHOD_LABEL: Record<PaymentMethod, string> = { CASH: 'Tiền mặt', VIETQR: 'VietQR', E_WALLET: 'Ví điện tử' };
export const FLAVOR_LABEL: Record<FlavorTag, string> = { STRONG: 'Đậm', SWEET: 'Ngọt', MILKY: 'Béo sữa', FRUITY: 'Trái cây', REFRESHING: 'Thanh mát', CREAMY: 'Béo ngậy' };
export const DIETARY_LABEL: Record<DietaryTag, string> = { LOW_SUGAR: 'Ít đường', CAFFEINE_FREE: 'Không caffeine', VEGAN: 'Thuần chay', DAIRY_FREE: 'Không sữa' };
export const FLAVORS = Object.keys(FLAVOR_LABEL) as FlavorTag[];
export const DIETARY = Object.keys(DIETARY_LABEL) as DietaryTag[];
