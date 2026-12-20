import type { ErrorCode } from '@/types/api';

export const ERROR_MESSAGES: Record<ErrorCode, string> = {
  VALIDATION_FAILED: 'Dữ liệu chưa hợp lệ, vui lòng kiểm tra lại.',
  UNAUTHORIZED: 'Bạn cần đăng nhập để tiếp tục.',
  TOKEN_EXPIRED: 'Phiên đăng nhập đã hết hạn.',
  TOKEN_INVALID: 'Phiên làm việc không còn hiệu lực. Vui lòng đăng nhập lại hoặc quét lại mã QR.',
  BAD_CREDENTIALS: 'Sai tài khoản hoặc mật khẩu.',
  PERMISSION_DENIED: 'Bạn không có quyền thực hiện thao tác này.',
  ACCOUNT_DISABLED: 'Tài khoản đã bị khoá.',
  APPROVAL_REQUIRED: 'Cần mã xác nhận của quản lý để thực hiện thao tác này.',
  APPROVAL_INVALID: 'Mã xác nhận sai, đã hết hạn hoặc đã được dùng.',
  NOT_FOUND: 'Không tìm thấy dữ liệu yêu cầu.',
  TABLE_TOKEN_INVALID: 'Mã QR bàn không hợp lệ hoặc đã được đổi. Vui lòng hỏi nhân viên.',
  EMAIL_TAKEN: 'Email này đã được đăng ký.',
  PHONE_TAKEN: 'Số điện thoại này đã được đăng ký.',
  CONFLICT: 'Thao tác xung đột với dữ liệu hiện có (ví dụ danh mục còn món).',
  IDEMPOTENCY_KEY_REUSED: 'Yêu cầu trùng khoá nhưng khác nội dung. Vui lòng thử lại.',
  RATE_LIMITED: 'Bạn thao tác quá nhanh, vui lòng thử lại sau giây lát.',
  INTERNAL_ERROR: 'Hệ thống gặp lỗi, vui lòng thử lại sau.',
  SERVICE_UNAVAILABLE: 'Dịch vụ tạm thời không phản hồi, vui lòng thử lại sau.',
  FEATURE_UNAVAILABLE: 'Tính năng này chưa khả dụng.',
  PRODUCT_UNAVAILABLE: 'Có món đã hết hoặc tạm ngưng phục vụ.',
  OPTION_UNAVAILABLE: 'Có lựa chọn (topping/size…) đã hết.',
  OPTION_INVALID: 'Lựa chọn tuỳ chỉnh chưa hợp lệ (thiếu nhóm bắt buộc hoặc vượt giới hạn).',
  CART_EMPTY: 'Giỏ hàng đang trống.',
  STORE_CLOSED: 'Quán đang đóng cửa, chưa nhận đơn lúc này.',
  SLOT_INVALID: 'Khung giờ nhận hàng không hợp lệ.',
  SLOT_FULL: 'Khung giờ này đã đầy, vui lòng chọn khung khác.',
  DELIVERY_DISABLED: 'Quán chưa nhận giao hàng.',
  OUT_OF_DELIVERY_RANGE: 'Địa chỉ nằm ngoài phạm vi giao hàng.',
  VOUCHER_INVALID: 'Mã giảm giá không hợp lệ.',
  POINTS_INSUFFICIENT: 'Điểm tích luỹ không đủ hoặc vượt mức được dùng.',
  INVALID_STATUS_TRANSITION: 'Đơn vừa được cập nhật bởi người khác, không thể chuyển trạng thái này.',
  ORDER_CLOSED: 'Đơn hàng đã đóng.',
  ORDER_ALREADY_PAID: 'Đơn hàng đã được thanh toán.',
  ORDER_NOT_PAID: 'Đơn hàng chưa thanh toán.',
  ITEM_NOT_VOIDABLE: 'Món đã bắt đầu pha chế, không thể xoá.',
  TABLE_BUSY: 'Bàn đích đang có khách.',
  TABLE_HAS_OPEN_ORDERS: 'Bàn còn đơn chưa thanh toán hoặc chưa hoàn tất.',
  PAYMENT_AMOUNT_MISMATCH: 'Số tiền không khớp số cần thu.',
  TENDERED_TOO_LOW: 'Tiền khách đưa chưa đủ.',
  SHIFT_NOT_OPEN: 'Chưa mở ca thu ngân.',
  SHIFT_ALREADY_OPEN: 'Ca thu ngân đã được mở.',
  REFUND_EXCEEDS_PAID: 'Số tiền hoàn vượt số đã thanh toán.',
  INSUFFICIENT_STOCK: 'Nguyên liệu không đủ.',
  GROUP_ORDER_LOCKED: 'Đơn nhóm đã khoá.',
  GROUP_ORDER_EXPIRED: 'Đơn nhóm đã hết hạn.',
  RESERVATION_UNAVAILABLE: 'Không thể đặt bàn vào lúc này.',
  REVIEW_NOT_ALLOWED: 'Chưa thể đánh giá.',
  REVIEW_ALREADY_EXISTS: 'Bạn đã đánh giá rồi.',
  ALREADY_CHECKED_IN: 'Đã điểm danh.',
  NOT_CHECKED_IN: 'Chưa điểm danh.',
  FILE_TOO_LARGE: 'Tệp quá lớn (tối đa 2 MB).',
  UNSUPPORTED_MEDIA_TYPE: 'Chỉ hỗ trợ ảnh jpeg, png hoặc webp.',
};

export const NETWORK_MESSAGE = 'Không thể kết nối máy chủ. Vui lòng kiểm tra đường truyền.';

export function messageForCode(code: string | undefined, fallback?: string): string {
  if (code === 'NETWORK_ERROR') return NETWORK_MESSAGE;
  if (code && code in ERROR_MESSAGES) return ERROR_MESSAGES[code as ErrorCode];
  return fallback || 'Đã có lỗi xảy ra.';
}
