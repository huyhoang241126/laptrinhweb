// Nguồn: HỢP ĐỒNG API H3 (nguồn sự thật duy nhất). Không đổi nghĩa/xoá trường; chỉ được thêm.
export type Money = number;
export type ISODateTime = string;
export type ISODate = string;
export type HHmm = string;

export interface Page<T> { content: T[]; page: number; size: number; totalElements: number; totalPages: number }

export type ErrorCode =
  | 'VALIDATION_FAILED' | 'UNAUTHORIZED' | 'TOKEN_EXPIRED' | 'TOKEN_INVALID' | 'BAD_CREDENTIALS'
  | 'PERMISSION_DENIED' | 'ACCOUNT_DISABLED' | 'APPROVAL_REQUIRED' | 'APPROVAL_INVALID' | 'NOT_FOUND'
  | 'TABLE_TOKEN_INVALID' | 'EMAIL_TAKEN' | 'PHONE_TAKEN' | 'CONFLICT' | 'IDEMPOTENCY_KEY_REUSED'
  | 'RATE_LIMITED' | 'INTERNAL_ERROR' | 'SERVICE_UNAVAILABLE' | 'FEATURE_UNAVAILABLE'
  | 'PRODUCT_UNAVAILABLE' | 'OPTION_UNAVAILABLE' | 'OPTION_INVALID' | 'CART_EMPTY' | 'STORE_CLOSED'
  | 'SLOT_INVALID' | 'SLOT_FULL' | 'DELIVERY_DISABLED' | 'OUT_OF_DELIVERY_RANGE' | 'VOUCHER_INVALID'
  | 'POINTS_INSUFFICIENT' | 'INVALID_STATUS_TRANSITION' | 'ORDER_CLOSED' | 'ORDER_ALREADY_PAID'
  | 'ORDER_NOT_PAID' | 'ITEM_NOT_VOIDABLE' | 'TABLE_BUSY' | 'TABLE_HAS_OPEN_ORDERS'
  | 'PAYMENT_AMOUNT_MISMATCH' | 'TENDERED_TOO_LOW' | 'SHIFT_NOT_OPEN' | 'SHIFT_ALREADY_OPEN'
  | 'REFUND_EXCEEDS_PAID' | 'INSUFFICIENT_STOCK' | 'GROUP_ORDER_LOCKED' | 'GROUP_ORDER_EXPIRED'
  | 'RESERVATION_UNAVAILABLE' | 'REVIEW_NOT_ALLOWED' | 'REVIEW_ALREADY_EXISTS' | 'ALREADY_CHECKED_IN'
  | 'NOT_CHECKED_IN' | 'FILE_TOO_LARGE' | 'UNSUPPORTED_MEDIA_TYPE';

export interface ErrorResponse {
  timestamp: ISODateTime; status: number; code: ErrorCode; message: string; path: string; traceId: string;
  fieldErrors: { field: string; message: string }[];
  details: Record<string, unknown> | null;
}

export type Role = 'GUEST' | 'CUSTOMER' | 'WAITER' | 'BARISTA' | 'CASHIER' | 'SHIFT_MANAGER' | 'OWNER';
export type Permission =
  | 'MENU_TOGGLE' | 'MENU_MANAGE' | 'ORDER_VIEW_ALL' | 'ORDER_POS_CREATE' | 'ORDER_CONFIRM' | 'ORDER_KDS'
  | 'ORDER_HANDOVER' | 'TABLE_VIEW' | 'TABLE_MANAGE' | 'PAYMENT_TAKE' | 'REFUND_EXECUTE' | 'APPROVAL_ISSUE'
  | 'SHIFT_OPERATE' | 'SHIFT_VIEW_ALL' | 'CASH_DRAWER_OPEN' | 'INVENTORY_MANAGE' | 'REPORT_VIEW'
  | 'REPORT_FINANCE' | 'HR_MANAGE' | 'HR_SELF' | 'SCHEDULE_MANAGE' | 'STAFF_MANAGE' | 'AUDIT_VIEW'
  | 'CRM_MANAGE' | 'VOUCHER_MANAGE' | 'REVIEW_MODERATE' | 'CONFIG_MANAGE' | 'RESERVATION_MANAGE';
export type MemberTier = 'MEMBER' | 'SILVER' | 'GOLD' | 'DIAMOND';

export interface AuthTokens { accessToken: string; refreshToken: string | null; expiresIn: number }
export interface AuthUser {
  id: number; fullName: string; email: string | null; phone: string | null;
  role: Role; perms: Permission[]; branchId: number;
  tableId: number | null; sessionId: string | null;
}
export interface AuthResponse { tokens: AuthTokens; user: AuthUser }
export interface UserProfile {
  id: number; fullName: string; email: string | null; phone: string | null; birthday: ISODate | null;
  dietaryPrefs: DietaryTag[]; tier: MemberTier | null; points: number | null;
}
export interface Address {
  id: number; label: string; recipient: string; phone: string; line1: string; ward: string; district: string;
  city: string; lat: number; lng: number; isDefault: boolean;
}
export interface StaffAccount { id: number; fullName: string; email: string; phone: string | null; role: Role; active: boolean; hourlyRate: Money | null; createdAt: ISODateTime }
export interface RolePermissions { role: Role; permissions: Permission[] }
export interface PermissionInfo { code: Permission; description: string }
export type ApprovalPurpose = 'CANCEL_PAID_ORDER' | 'REFUND';
export interface ApprovalCode { code: string; purpose: ApprovalPurpose; orderId: number; expiresAt: ISODateTime }
export interface CustomerLookup { id: number; fullName: string; phone: string; tier: MemberTier | null; points: number | null }

export type DietaryTag = 'LOW_SUGAR' | 'CAFFEINE_FREE' | 'VEGAN' | 'DAIRY_FREE';
export type FlavorTag = 'STRONG' | 'SWEET' | 'MILKY' | 'FRUITY' | 'REFRESHING' | 'CREAMY';
export type UnavailableReason = 'MANUAL' | 'OUT_OF_STOCK';

export interface Category { id: number; name: string; slug: string; sortOrder: number; active: boolean }
export interface Option { id: number; name: string; extraPrice: Money; available: boolean; isDefault: boolean }
export interface OptionGroup {
  id: number; code: string; name: string; selectionType: 'SINGLE' | 'MULTI';
  required: boolean; minSelect: number; maxSelect: number; options: Option[];
}
export interface ProductSummary {
  id: number; name: string; slug: string; shortDescription: string; imageUrl: string | null;
  categoryId: number; basePrice: Money; dietaryTags: DietaryTag[]; flavorTags: FlavorTag[]; caffeineMg: number | null;
  available: boolean; unavailableReason: UnavailableReason | null;
  ratingAvg: number; ratingCount: number;
}
export interface Product extends ProductSummary { description: string; prepSeconds: number; optionGroups: OptionGroup[]; active: boolean }
export interface ProductInput {
  name: string; slug: string | null; shortDescription: string; description: string; imageUrl: string | null;
  categoryId: number; basePrice: Money; dietaryTags: DietaryTag[]; flavorTags: FlavorTag[]; caffeineMg: number | null;
  prepSeconds: number; optionGroupIds: number[]; active: boolean;
}
export interface OptionGroupInput {
  code: string; name: string; selectionType: 'SINGLE' | 'MULTI'; required: boolean; minSelect: number; maxSelect: number;
  options: { id: number | null; name: string; extraPrice: Money; isDefault: boolean; available: boolean }[];
}

export interface OptionSelection { groupId: number; optionIds: number[] }
export interface CartLineInput { productId: number; quantity: number; selections: OptionSelection[]; note: string | null }
export interface ChosenOption { groupId: number; groupName: string; optionId: number; optionName: string; extraPrice: Money }
export interface CartLine {
  itemKey: string; productId: number; productName: string; imageUrl: string | null; chosen: ChosenOption[];
  quantity: number; unitPrice: Money; lineTotal: Money; note: string | null;
  available: boolean; issue: 'PRODUCT_UNAVAILABLE' | 'OPTION_UNAVAILABLE' | null;
}
export interface Cart { items: CartLine[]; itemCount: number; subtotal: Money }

export interface GroupParticipant { id: string; displayName: string; isHost: boolean }
export interface GroupLine extends CartLine { addedBy: string }
export interface GroupOrder {
  code: string; status: 'OPEN' | 'LOCKED' | 'CHECKED_OUT' | 'EXPIRED'; channel: OrderChannel; tableToken: string | null;
  participants: GroupParticipant[]; items: GroupLine[]; subtotal: Money; expiresAt: ISODateTime;
  orderId: number | null; shareUrl: string;
}
export interface QuizQuestion { id: number; text: string; options: { id: number; label: string }[] }
export interface TasteProfile { flavors: FlavorTag[]; caffeine: 'NONE' | 'LOW' | 'HIGH'; sweetness: 'LOW' | 'MEDIUM' | 'HIGH'; milk: boolean }
export interface QuizResult { profile: TasteProfile; products: ProductSummary[] }

export type OrderChannel = 'QR_TABLE' | 'PICKUP' | 'DELIVERY' | 'POS';
export type ServiceType = 'DINE_IN' | 'TAKE_AWAY' | 'DELIVERY';
export type OrderStatus = 'PENDING' | 'CONFIRMED' | 'PREPARING' | 'READY' | 'DELIVERING' | 'COMPLETED' | 'CANCELLED' | 'REJECTED';
export type PrepStatus = 'QUEUED' | 'MAKING' | 'DONE';
export type PaymentStatus = 'UNPAID' | 'PAID' | 'PARTIALLY_REFUNDED' | 'REFUNDED';
export type PaymentMethod = 'CASH' | 'VIETQR' | 'E_WALLET';

export interface OrderItem {
  id: number; productId: number; productName: string; quantity: number; unitPrice: Money; lineTotal: Money;
  chosen: ChosenOption[]; note: string | null; prepStatus: PrepStatus;
}
export interface DeliveryInfo { recipient: string; phone: string; address: string; lat: number; lng: number; distanceKm: number; fee: Money }
export interface Order {
  id: number; code: string; branchId: number; channel: OrderChannel; serviceType: ServiceType;
  status: OrderStatus; paymentStatus: PaymentStatus; paymentMethod: PaymentMethod | null;
  customerId: number | null; customerName: string; customerPhone: string | null;
  tableId: number | null; tableName: string | null;
  pickupAt: ISODateTime | null; delivery: DeliveryInfo | null;
  items: OrderItem[]; subtotal: Money; voucherCode: string | null; voucherDiscount: Money;
  pointsUsed: number; pointsDiscount: Money; deliveryFee: Money; total: Money; refundedTotal: Money;
  note: string | null; etaMinutes: number | null;
  reason: string | null;
  createdBy: { id: number; name: string } | null;
  createdAt: ISODateTime; confirmedAt: ISODateTime | null; readyAt: ISODateTime | null;
  completedAt: ISODateTime | null; updatedAt: ISODateTime;
}
export interface OrderSummary {
  id: number; code: string; channel: OrderChannel; serviceType: ServiceType; status: OrderStatus; paymentStatus: PaymentStatus;
  tableName: string | null; customerName: string; total: Money; itemCount: number; firstItemName: string;
  createdAt: ISODateTime; pickupAt: ISODateTime | null;
}
export interface CreateOrderRequest {
  channel: OrderChannel;
  serviceType: ServiceType | null;
  tableToken: string | null;
  tableId: number | null;
  pickupSlotStart: ISODateTime | null;
  delivery: { addressId: number | null; recipient: string | null; phone: string | null; address: string | null; lat: number | null; lng: number | null } | null;
  items: CartLineInput[] | null;
  voucherCode: string | null;
  usePoints: number;
  paymentMethod: PaymentMethod | null;
  customerPhone: string | null;
  customerName: string | null;
  note: string | null;
}
export interface PriceQuote {
  subtotal: Money; voucherDiscount: Money; pointsDiscount: Money; deliveryFee: Money; total: Money; pointsToEarn: number;
  voucher: VoucherValidation | null;
  problems: { code: ErrorCode; message: string }[];
}
export interface KdsItem { orderItemId: number; productName: string; quantity: number; options: string[]; note: string | null; prepStatus: PrepStatus }
export interface KdsTicket {
  orderId: number; orderCode: string; channel: OrderChannel; serviceType: ServiceType;
  label: string; createdAt: ISODateTime; dueAt: ISODateTime; priority: 'NORMAL' | 'RUSH';
  orderNote: string | null; items: KdsItem[];
}
export interface CupLabel { orderCode: string; sequence: string; productName: string; options: string[]; note: string | null; label: string; printedAt: ISODateTime }
export interface ReorderResult { cart: Cart; skipped: { productId: number; productName: string; reason: 'PRODUCT_UNAVAILABLE' | 'PRODUCT_REMOVED' | 'OPTION_UNAVAILABLE' }[] }

export interface OpeningHours { weekday: number; open: HHmm; close: HHmm; closed: boolean }
export interface DeliveryTier { uptoKm: number; fee: Money }
export interface ShippingPolicy { enabled: boolean; maxRadiusKm: number; tiers: DeliveryTier[]; freeShipThreshold: Money | null; etaBaseMinutes: number; etaPerKmMinutes: number }
export interface VietQrInfo { bankBin: string; bankName: string; accountNo: string; accountName: string }
export interface PickupConfig { slotMinutes: number; maxOrdersPerSlot: number; leadMinutes: number }
export interface Branch {
  id: number; name: string; address: string; phone: string; lat: number; lng: number;
  openingHours: OpeningHours[]; isOpenNow: boolean; vietQr: VietQrInfo | null;
  shipping: ShippingPolicy; pickup: PickupConfig; acceptTimeoutMinutes: number;
}
export type BranchInput = Omit<Branch, 'id' | 'isOpenNow'>;

export type TableStatus = 'EMPTY' | 'OCCUPIED' | 'AWAITING_PAYMENT' | 'RESERVED';
export interface DiningTable {
  id: number; name: string; zone: string; seats: number; status: TableStatus; x: number; y: number;
  mergedIntoId: number | null; mergedWithIds: number[];
  sessionId: string | null; openOrderIds: number[]; amountDue: Money; openedAt: ISODateTime | null;
}
export interface TableQr { tableId: number; qrToken: string; url: string }
export interface TableLanding { table: { id: number; name: string; zone: string }; branch: { id: number; name: string; isOpenNow: boolean } }
export interface PickupSlot { start: ISODateTime; end: ISODateTime; remaining: number; available: boolean }
export interface DeliveryQuote { deliverable: boolean; distanceKm: number; fee: Money; etaMinutes: number; reason: 'OUT_OF_RANGE' | 'CLOSED' | null }

export type PaymentState = 'PENDING' | 'SUCCEEDED' | 'FAILED' | 'CANCELLED';
export interface Payment {
  id: number; orderId: number; billId: number | null; method: PaymentMethod; amount: Money;
  tendered: Money | null; change: Money | null; status: PaymentState; reference: string | null;
  paidAt: ISODateTime | null; cashierId: number | null; shiftId: number | null; invoiceNumber: string | null;
}
export interface PayRequest { method: PaymentMethod; billId: number | null; tendered: Money | null; reference: string | null }
export interface VietQrPayload { orderId: number; amount: Money; transferContent: string; bank: VietQrInfo; qrString: string }
export interface EwalletSession { paymentId: number; provider: 'MOMO_MOCK' | 'ZALOPAY_MOCK'; checkoutPath: string; expiresAt: ISODateTime }
export interface InvoiceLine { name: string; options: string[]; quantity: number; unitPrice: Money; lineTotal: Money }
export interface Invoice {
  number: string; orderId: number; orderCode: string; issuedAt: ISODateTime; cashierName: string | null;
  branchName: string; branchAddress: string; branchPhone: string; lines: InvoiceLine[];
  subtotal: Money; voucherDiscount: Money; pointsDiscount: Money; deliveryFee: Money; total: Money;
  paymentMethod: PaymentMethod; tendered: Money | null; change: Money | null; footer: string;
}
export type RefundStatus = 'REQUESTED' | 'APPROVED' | 'REJECTED' | 'PROCESSED';
export interface Refund {
  id: number; orderId: number; orderCode: string; amount: Money; reason: string; status: RefundStatus; method: PaymentMethod;
  requestedBy: { id: number; name: string }; decidedBy: { id: number; name: string } | null;
  decisionNote: string | null; createdAt: ISODateTime; decidedAt: ISODateTime | null;
}
export interface CashShift {
  id: number; cashierId: number; cashierName: string; status: 'OPEN' | 'CLOSED';
  openedAt: ISODateTime; closedAt: ISODateTime | null; openingFloat: Money;
  cashIn: Money; cashRefunded: Money; expectedCash: Money;
  countedCash: Money | null; variance: Money | null;
  totalsByMethod: Record<PaymentMethod, Money>; orderCount: number; note: string | null;
}
export interface Bill { id: number; orderId: number; label: string; orderItemIds: number[]; amount: Money; paid: boolean }

export interface LoyaltyAccount { points: number; tier: MemberTier; spend12m: Money; nextTier: MemberTier | null; amountToNextTier: Money | null; multiplier: number }
export interface Voucher {
  id: number; code: string; name: string; type: 'PERCENT' | 'FIXED'; value: number; maxDiscount: Money | null; minOrder: Money;
  startAt: ISODateTime; endAt: ISODateTime; timeWindow: { from: HHmm; to: HHmm } | null; weekdays: number[] | null;
  channels: OrderChannel[] | null; minTier: MemberTier | null; usageLimit: number | null; perUserLimit: number | null;
  usedCount: number; ownerUserId: number | null; active: boolean;
}
export type VoucherRejectReason = 'NOT_FOUND' | 'INACTIVE' | 'NOT_STARTED' | 'EXPIRED' | 'MIN_ORDER' | 'TIME_WINDOW' | 'WEEKDAY' | 'CHANNEL' | 'TIER' | 'USED_UP' | 'USER_LIMIT';
export interface VoucherValidation { valid: boolean; discount: Money; reason: VoucherRejectReason | null; voucher: Pick<Voucher, 'code' | 'name' | 'type' | 'value'> | null }

export type NotificationType = 'ORDER_STATUS' | 'ORDER_NEW' | 'CANCEL_REQUEST' | 'REFUND' | 'LOW_STOCK' | 'PROMO' | 'SHIFT' | 'SWAP' | 'SYSTEM';
export interface AppNotification { id: number; type: NotificationType; title: string; body: string; link: string | null; read: boolean; createdAt: ISODateTime }
export interface InventoryAlert { id: number; type: 'LOW_STOCK' | 'EXPIRING' | 'OUT_OF_STOCK'; ingredientId: number; ingredientName: string; message: string; acknowledged: boolean; createdAt: ISODateTime }
export interface SystemFeatures {
  services: Record<string, 'UP' | 'DOWN'>;
  features: Record<'kds' | 'payments' | 'refunds' | 'shifts' | 'delivery' | 'inventory' | 'loyalty' | 'vouchers' | 'reviews' | 'crm' | 'reports' | 'finance' | 'audit' | 'hr' | 'groupOrder' | 'quiz' | 'reservations' | 'multiBranch', boolean>;
  time: ISODateTime;
}

export type RealtimeEvent =
  | { type: 'order.new'; data: Order }
  | { type: 'order.status'; data: { orderId: number; code: string; status: OrderStatus; paymentStatus: PaymentStatus; etaMinutes: number | null; reason: string | null; updatedAt: ISODateTime } }
  | { type: 'kds.ticket'; data: { action: 'ADD' | 'UPDATE' | 'REMOVE'; ticket: KdsTicket } }
  | { type: 'table.status'; data: DiningTable }
  | { type: 'notification'; data: AppNotification }
  | { type: 'inventory.alert'; data: InventoryAlert }
  | { type: 'menu.availability'; data: { productId: number; available: boolean; unavailableReason: UnavailableReason | null } }
  | { type: 'group-order.updated'; data: GroupOrder };

export interface ReportOverview {
  from: ISODate;
  to: ISODate;
  revenue: Money;
  orderCount: number;
  avgOrderValue: Money;
  discountTotal: Money;
  refundTotal: Money;
  byChannel: Record<string, Money>;
  byPaymentMethod: Record<string, Money>;
  cogs: Money | null;
  grossProfit: Money | null;
  grossMarginPct: number | null;
}

export interface DailyPoint {
  date: ISODate;
  revenue: Money;
  orderCount: number;
}

export interface HourlyPoint {
  hour: number;
  revenue: Money;
  orderCount: number;
}

export interface ProductStat {
  productId: number;
  productName: string;
  quantity: number;
  revenue: Money;
  cogs?: Money | null;
  grossProfit?: Money | null;
  grossMarginPct?: number | null;
}

export interface Retention {
  from: ISODate;
  to: ISODate;
  newCustomers: number;
  returningCustomers: number;
  returningRate: number;
}

export type ReportProductSort = 'top' | 'slow';
export type ReportExportType = 'daily' | 'hourly' | 'products';

// ==================== Tầng 2 & Tầng 3 (H3) ====================

// Kho (Inventory — Tầng 2)
export interface Ingredient {
  id: number;
  name: string;
  unit: 'g' | 'ml' | 'piece';
  onHand: number;
  minLevel: number;
  avgCost: Money;
  status: 'OK' | 'LOW' | 'OUT';
  nearestExpiry: ISODate | null;
}

export interface StockBatch {
  id: number;
  ingredientId: number;
  receiptId: number | null;
  quantityRemaining: number;
  unitCost: Money;
  expiryDate: ISODate | null;
}

export interface Supplier {
  id: number;
  name: string;
  phone: string | null;
  email: string | null;
  note: string | null;
}

export interface ReceiptLine {
  ingredientId: number;
  quantity: number;
  unitCost: Money;
  expiryDate: ISODate | null;
}

export interface StockReceipt {
  id: number;
  code: string;
  supplierId: number;
  supplierName: string;
  receivedAt: ISODateTime;
  lines: ReceiptLine[];
  total: Money;
  note: string | null;
}

export interface StocktakeLine {
  ingredientId: number;
  ingredientName: string;
  systemQty: number;
  countedQty: number;
  variance: number;
  varianceValue: Money;
}

export interface Stocktake {
  id: number;
  code: string;
  countedAt: ISODateTime;
  status: 'DRAFT' | 'CONFIRMED';
  lines: StocktakeLine[];
  note: string | null;
}

export interface RecipeLine {
  ingredientId: number;
  quantity: number;
}

export interface RecipeAdjustment {
  optionId: number;
  ingredientId: number;
  deltaQuantity: number;
}

export interface Recipe {
  productId: number;
  lines: RecipeLine[];
  optionAdjustments: RecipeAdjustment[];
  costPerUnit: Money;
}

export interface StockMovement {
  id: number;
  ingredientId: number;
  type: 'RECEIPT' | 'CONSUME' | 'WASTE' | 'ADJUST' | 'RETURN';
  quantity: number;
  cost: Money;
  orderId: number | null;
  createdAt: ISODateTime;
  note: string | null;
}

export interface VarianceRow {
  ingredientId: number;
  name: string;
  theoretical: number;
  actual: number;
  variance: number;
  varianceValue: Money;
}

// Marketing, Điểm, Voucher, Đánh giá, CRM
export interface PointsEntry {
  id: number;
  delta: number;
  reason: 'EARN' | 'REDEEM' | 'REFUND' | 'ADJUST' | 'RELEASE';
  orderId: number | null;
  balanceAfter: number;
  createdAt: ISODateTime;
}

export interface Reward {
  id: number;
  name: string;
  pointsCost: number;
  voucherType: 'PERCENT' | 'FIXED';
  voucherValue: number;
  maxDiscount: Money | null;
  minOrder: Money;
  validDays: number;
  active: boolean;
}

export type VoucherInput = Omit<Voucher, 'id' | 'usedCount' | 'ownerUserId'>;

export interface Review {
  id: number;
  orderId: number;
  productId: number | null;
  userName: string;
  rating: number;
  comment: string;
  photoUrls: string[];
  ownerReply: string | null;
  repliedAt: ISODateTime | null;
  hidden: boolean;
  createdAt: ISODateTime;
}

export interface ReviewCase {
  id: number;
  reviewId: number;
  orderCode: string;
  customerName: string;
  rating: number;
  comment: string;
  status: 'OPEN' | 'IN_PROGRESS' | 'RESOLVED';
  assigneeName: string | null;
  resolutionNote: string | null;
  createdAt: ISODateTime;
}

export interface CustomerStat {
  userId: number;
  name: string;
  phone: string | null;
  tier: MemberTier;
  orderCount: number;
  totalSpend: Money;
  lastOrderAt: ISODateTime | null;
  segment: 'NEW' | 'RETURNING' | 'INACTIVE';
}

export interface Campaign {
  id: number;
  name: string;
  segment: 'NEW' | 'RETURNING' | 'INACTIVE' | 'ALL';
  voucherId: number | null;
  message: string;
  status: 'DRAFT' | 'SENT';
  sentCount: number;
  sentAt: ISODateTime | null;
}

export interface MarketingSettings {
  pointsPerAmount: number;
  pointValue: number;
  tierThresholds: { SILVER: Money; GOLD: Money; DIAMOND: Money };
  tierMultipliers: { MEMBER: number; SILVER: number; GOLD: number; DIAMOND: number };
  inactiveDays: number;
}

// Audit (Tầng 2)
export type AuditAction =
  | 'ORDER_CANCEL_PAID'
  | 'ORDER_CANCEL_AFTER_BILL'
  | 'ITEM_VOID'
  | 'REFUND'
  | 'SHIFT_VARIANCE'
  | 'CASH_DRAWER_OPEN'
  | 'PRICE_CHANGE'
  | 'STOCK_ADJUST'
  | 'STOCKTAKE_CONFIRM'
  | 'ROLE_CHANGE'
  | 'PERMISSION_CHANGE'
  | 'CONFIG_CHANGE'
  | 'PAYMENT_COMPLETED'
  | 'STAFF_CHANGED';

export interface AuditEntry {
  id: number;
  at: ISODateTime;
  actorId: number;
  actorName: string;
  actorRole: Role | string;
  action: AuditAction;
  entityType: string;
  entityId: string;
  before: Record<string, unknown> | null;
  after: Record<string, unknown> | null;
  reason: string | null;
  traceId: string;
}

// Đặt bàn (Tầng 3)
export interface Reservation {
  id: number;
  code: string;
  branchId: number;
  tableId: number | null;
  customerName: string;
  phone: string;
  partySize: number;
  startAt: ISODateTime;
  durationMinutes: number;
  status: 'PENDING' | 'CONFIRMED' | 'SEATED' | 'CANCELLED' | 'NO_SHOW';
  note: string | null;
  createdAt: ISODateTime;
}

export interface ReservationSlot {
  start: ISODateTime;
  available: boolean;
  tablesLeft: number;
}

// Nhân sự (Tầng 3)
export interface StaffProfile {
  userId: number;
  fullName: string;
  role: Role;
  phone: string | null;
  hourlyRate: Money;
  active: boolean;
}

export interface ScheduleSlot {
  id: number;
  userId: number;
  userName: string;
  date: ISODate;
  start: HHmm;
  end: HHmm;
  position: Role;
  status: 'SCHEDULED' | 'CANCELLED';
}

export interface SwapRequest {
  id: number;
  slot: ScheduleSlot;
  fromUserId: number;
  toUserId: number | null;
  reason: string;
  status: 'PENDING' | 'ACCEPTED' | 'APPROVED' | 'REJECTED' | 'CANCELLED';
}

export interface Attendance {
  id: number;
  userId: number;
  date: ISODate;
  checkIn: ISODateTime;
  checkOut: ISODateTime | null;
  workedMinutes: number;
  late: boolean;
}

export interface PayrollLine {
  userId: number;
  name: string;
  month: string;
  regularMinutes: number;
  overtimeMinutes: number;
  hourlyRate: Money;
  gross: Money;
  net: Money;
  finalized: boolean;
}
