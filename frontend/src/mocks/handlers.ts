import { http, HttpResponse } from 'msw';
import type * as T from '@/types/api';
import {
  ALL_PERMISSIONS,
  DEFAULT_ROLE_PERMS,
  mockAddresses,
  mockApprovals,
  mockBranch,
  mockCategories,
  mockOptionGroups,
  mockOrders,
  mockPayments,
  mockProducts,
  mockTables,
  mockTableTokens,
  mockUsers,
  type MockUser,
} from './data';

const API = '*/api';
const MOCK_USERS_STORAGE_KEY = 'moc:mockRegisteredUsers';

let nextId = 500;
const genId = () => ++nextId;

function loadPersistedMockUsers() {
  try {
    if (typeof localStorage === 'undefined') return;
    const raw = localStorage.getItem(MOCK_USERS_STORAGE_KEY);
    if (!raw) return;
    const saved = JSON.parse(raw) as MockUser[];
    if (!Array.isArray(saved)) return;
    for (const u of saved) {
      if (!mockUsers.some((x) => x.id === u.id || (u.email && x.email === u.email))) {
        mockUsers.push(u);
      }
      if (u.id >= nextId) nextId = u.id + 1;
    }
  } catch {
    // ignore storage errors in tests/private mode
  }
}

function savePersistedMockUsers() {
  try {
    if (typeof localStorage === 'undefined') return;
    const custom = mockUsers.filter((u) => u.id >= 500);
    localStorage.setItem(MOCK_USERS_STORAGE_KEY, JSON.stringify(custom));
  } catch {
    // ignore storage errors
  }
}

loadPersistedMockUsers();

// Simple in-memory session & cart state
const sessions = new Map<string, MockUser>();
const reservationOwners = new Map<number, number>([[1, 1], [2, 1]]);
const addressesByUser = new Map<number, T.Address[]>([[1, [...mockAddresses]]]);
function getUserAddresses(userId: number): T.Address[] {
  let list = addressesByUser.get(userId);
  if (!list) {
    list = [];
    addressesByUser.set(userId, list);
  }
  return list;
}
let cartLines: T.CartLine[] = [];
const idempotencyCache = new Map<string, { body: string; status: number; data: unknown }>();
const rolePermsState: Record<T.Role, T.Permission[]> = {
  GUEST: [...DEFAULT_ROLE_PERMS.GUEST],
  CUSTOMER: [...DEFAULT_ROLE_PERMS.CUSTOMER],
  WAITER: [...DEFAULT_ROLE_PERMS.WAITER],
  BARISTA: [...DEFAULT_ROLE_PERMS.BARISTA],
  CASHIER: [...DEFAULT_ROLE_PERMS.CASHIER],
  SHIFT_MANAGER: [...DEFAULT_ROLE_PERMS.SHIFT_MANAGER],
  OWNER: [...DEFAULT_ROLE_PERMS.OWNER],
};

function errRes(status: number, code: T.ErrorCode, message: string, path = '/api') {
  const body: T.ErrorResponse = {
    timestamp: new Date().toISOString(),
    status,
    code,
    message,
    path,
    traceId: `mock-${Date.now()}`,
    fieldErrors: [],
    details: null,
  };
  return HttpResponse.json(body, { status });
}

function getUser(req: Request): MockUser | null {
  const auth = req.headers.get('Authorization');
  if (!auth?.startsWith('Bearer ')) return null;
  const token = auth.slice(7);
  if (sessions.has(token)) return sessions.get(token)!;
  // Support persisted tokens formatted as mock-token-{id}
  const m = /^mock-token-(\d+)$/.exec(token);
  if (m) {
    const u = mockUsers.find((x) => x.id === Number(m[1]));
    if (u) return { ...u, perms: rolePermsState[u.role] };
  }
  return null;
}

function syncProductGroups() {
  for (const p of mockProducts) {
    p.optionGroups = mockOptionGroups.filter((g) => p.optionGroupIds.includes(g.id));
  }
}

function buildChosen(product: T.Product, selections: T.OptionSelection[]): T.ChosenOption[] {
  const chosen: T.ChosenOption[] = [];
  for (const s of selections) {
    const g = product.optionGroups.find((x) => x.id === s.groupId);
    if (!g) continue;
    for (const oid of s.optionIds) {
      const o = g.options.find((x) => x.id === oid);
      if (o) chosen.push({ groupId: g.id, groupName: g.name, optionId: o.id, optionName: o.name, extraPrice: o.extraPrice });
    }
  }
  return chosen;
}

function cartSummary(): T.Cart {
  let subtotal = 0;
  let itemCount = 0;
  for (const l of cartLines) {
    const p = mockProducts.find((x) => x.id === l.productId);
    l.available = !!p?.available;
    l.issue = !p?.available ? 'PRODUCT_UNAVAILABLE' : null;
    l.lineTotal = l.unitPrice * l.quantity;
    subtotal += l.lineTotal;
    itemCount += l.quantity;
  }
  return { items: [...cartLines], itemCount, subtotal };
}

function toOrderSummary(o: T.Order): T.OrderSummary {
  return {
    id: o.id,
    code: o.code,
    channel: o.channel,
    serviceType: o.serviceType,
    status: o.status,
    paymentStatus: o.paymentStatus,
    tableName: o.tableName,
    customerName: o.customerName,
    total: o.total,
    itemCount: o.items.reduce((s, i) => s + i.quantity, 0),
    firstItemName: o.items[0]?.productName ?? '',
    createdAt: o.createdAt,
    pickupAt: o.pickupAt,
  };
}

function toKdsTicket(o: T.Order): T.KdsTicket {
  const baseTime = o.pickupAt ? new Date(o.pickupAt).getTime() : new Date(o.confirmedAt ?? o.createdAt).getTime() + 8 * 60000;
  const dueAt = new Date(baseTime).toISOString();
  const priority: 'NORMAL' | 'RUSH' = baseTime - Date.now() <= 5 * 60000 ? 'RUSH' : 'NORMAL';
  return {
    orderId: o.id,
    orderCode: o.code,
    channel: o.channel,
    serviceType: o.serviceType,
    label: o.tableName ?? (o.channel === 'DELIVERY' ? `Giao · ${o.customerName}` : `Mang đi · ${o.customerName}`),
    createdAt: o.createdAt,
    dueAt,
    priority,
    orderNote: o.note,
    items: o.items.map((it) => ({
      orderItemId: it.id,
      productName: it.productName,
      quantity: it.quantity,
      options: it.chosen.map((c) => c.optionName),
      note: it.note,
      prepStatus: it.prepStatus,
    })),
  };
}

function recalcOrder(o: T.Order) {
  o.subtotal = o.items.reduce((s, i) => s + i.lineTotal, 0);
  o.total = Math.max(0, o.subtotal - o.voucherDiscount - o.pointsDiscount + o.deliveryFee);
  o.updatedAt = new Date().toISOString();
}

// ==================== Tầng 2 & Tầng 3 Mock State ====================
const mockBranches: T.Branch[] = [
  mockBranch,
  {
    ...mockBranch,
    id: 2,
    name: 'Mộc Coffee — Thảo Điền',
    address: '88 Xuân Thuỷ, TP. Thủ Đức, TP. Hồ Chí Minh',
    phone: '0908 765 432',
    lat: 10.8048,
    lng: 106.7351,
  },
];

const mockBillsByOrder = new Map<number, T.Bill[]>();

const mockShifts: T.CashShift[] = [
  {
    id: 1,
    cashierId: 4,
    cashierName: 'Phạm Thu Ngân',
    status: 'OPEN',
    openedAt: new Date(Date.now() - 3 * 3600_000).toISOString(),
    closedAt: null,
    openingFloat: 1000000,
    cashIn: 485000,
    cashRefunded: 29000,
    expectedCash: 1456000,
    countedCash: null,
    variance: null,
    totalsByMethod: { CASH: 485000, VIETQR: 320000, E_WALLET: 95000 },
    orderCount: 16,
    note: null,
  },
  {
    id: 2,
    cashierId: 4,
    cashierName: 'Phạm Thu Ngân',
    status: 'CLOSED',
    openedAt: new Date(Date.now() - 28 * 3600_000).toISOString(),
    closedAt: new Date(Date.now() - 20 * 3600_000).toISOString(),
    openingFloat: 1000000,
    cashIn: 920000,
    cashRefunded: 0,
    expectedCash: 1920000,
    countedCash: 1920000,
    variance: 0,
    totalsByMethod: { CASH: 920000, VIETQR: 640000, E_WALLET: 120000 },
    orderCount: 31,
    note: 'Khớp tiền mặt cuối ca',
  },
];

const mockRefunds: T.Refund[] = [
  {
    id: 1,
    orderId: mockOrders[0]?.id ?? 1,
    orderCode: mockOrders[0]?.code ?? 'MC-261218-0001',
    amount: 29000,
    reason: 'Khách đổi ý trước khi pha',
    status: 'REQUESTED',
    method: 'CASH',
    requestedBy: { id: 1, name: 'Nguyễn Minh Anh' },
    decidedBy: null,
    decisionNote: null,
    createdAt: new Date(Date.now() - 30 * 60000).toISOString(),
    decidedAt: null,
  },
];

const mockIngredients: T.Ingredient[] = [
  { id: 1, name: 'Hạt Robusta rang mộc', unit: 'g', onHand: 4500, minLevel: 1000, avgCost: 220, status: 'OK', nearestExpiry: '2027-06-30' },
  { id: 2, name: 'Sữa tươi thanh trùng', unit: 'ml', onHand: 1200, minLevel: 2000, avgCost: 35, status: 'LOW', nearestExpiry: '2026-12-23' },
  { id: 3, name: 'Sữa đặc có đường', unit: 'ml', onHand: 3400, minLevel: 1000, avgCost: 55, status: 'OK', nearestExpiry: '2027-03-15' },
  { id: 4, name: 'Bột Matcha Uji', unit: 'g', onHand: 0, minLevel: 200, avgCost: 1200, status: 'OUT', nearestExpiry: null },
  { id: 5, name: 'Đào ngâm đóng hộp', unit: 'piece', onHand: 36, minLevel: 15, avgCost: 4500, status: 'OK', nearestExpiry: '2027-02-01' },
];

const mockBatches: T.StockBatch[] = [
  { id: 1, ingredientId: 1, receiptId: 1, quantityRemaining: 4500, unitCost: 220, expiryDate: '2027-06-30' },
  { id: 2, ingredientId: 2, receiptId: 1, quantityRemaining: 1200, unitCost: 35, expiryDate: '2026-12-23' },
  { id: 3, ingredientId: 3, receiptId: 1, quantityRemaining: 3400, unitCost: 55, expiryDate: '2027-03-15' },
];

const mockSuppliers: T.Supplier[] = [
  { id: 1, name: 'Nông sản Cầu Đất', phone: '0263 3822 111', email: 'sales@caudat.vn', note: 'Giao sáng thứ 2 & thứ 5' },
  { id: 2, name: 'DalatMilk Phân phối', phone: '028 3899 4567', email: 'order@dalatmilk.vn', note: 'Hàng lạnh giao trước 7h' },
];

const mockReceipts: T.StockReceipt[] = [
  {
    id: 1,
    code: 'PN-261220-001',
    supplierId: 1,
    supplierName: 'Nông sản Cầu Đất',
    receivedAt: new Date(Date.now() - 24 * 3600_000).toISOString(),
    lines: [{ ingredientId: 1, quantity: 5000, unitCost: 220, expiryDate: '2027-06-30' }],
    total: 1100000,
    note: 'Nhập định kỳ tuần',
  },
];

const mockStocktakes: T.Stocktake[] = [
  {
    id: 1,
    code: 'KK-261220-001',
    countedAt: new Date(Date.now() - 12 * 3600_000).toISOString(),
    status: 'CONFIRMED',
    lines: [
      { ingredientId: 1, ingredientName: 'Hạt Robusta rang mộc', systemQty: 4550, countedQty: 4500, variance: -50, varianceValue: -11000 },
    ],
    note: 'Kiểm kho cuối ngày',
  },
];

const mockRecipes = new Map<number, T.Recipe>([
  [
    1,
    {
      productId: 1,
      lines: [
        { ingredientId: 1, quantity: 20 },
        { ingredientId: 3, quantity: 35 },
      ],
      optionAdjustments: [{ optionId: 102, ingredientId: 1, deltaQuantity: 8 }],
      costPerUnit: 6325,
    },
  ],
]);

const mockMovements: T.StockMovement[] = [
  { id: 1, ingredientId: 1, type: 'RECEIPT', quantity: 5000, cost: 1100000, orderId: null, createdAt: new Date(Date.now() - 24 * 3600_000).toISOString(), note: 'PN-261220-001' },
  { id: 2, ingredientId: 1, type: 'CONSUME', quantity: -200, cost: 44000, orderId: 1, createdAt: new Date(Date.now() - 4 * 3600_000).toISOString(), note: 'Đơn pha chế' },
  { id: 3, ingredientId: 2, type: 'WASTE', quantity: -150, cost: 5250, orderId: null, createdAt: new Date(Date.now() - 2 * 3600_000).toISOString(), note: 'Đổ tràn khi đánh sữa' },
];

const mockAlerts: T.InventoryAlert[] = [
  { id: 1, type: 'LOW_STOCK', ingredientId: 2, ingredientName: 'Sữa tươi thanh trùng', message: 'Tồn kho 1200 ml dưới mức tối thiểu 2000 ml', acknowledged: false, createdAt: new Date(Date.now() - 3600_000).toISOString() },
  { id: 2, type: 'OUT_OF_STOCK', ingredientId: 4, ingredientName: 'Bột Matcha Uji', message: 'Đã hết tồn kho', acknowledged: false, createdAt: new Date(Date.now() - 1800_000).toISOString() },
];

const TIER_RANK: Record<T.MemberTier, number> = { MEMBER: 0, SILVER: 1, GOLD: 2, DIAMOND: 3 };

const mockLoyaltyAccounts = new Map<number, T.LoyaltyAccount>([
  [
    1,
    {
      points: 320,
      tier: 'GOLD',
      spend12m: 6200000,
      nextTier: 'DIAMOND',
      amountToNextTier: 3800000,
      multiplier: 1.2,
    },
  ],
]);

const mockPointsHistoryByUser = new Map<number, T.PointsEntry[]>([
  [
    1,
    [
      { id: 1, delta: 45, reason: 'EARN', orderId: 1, balanceAfter: 320, createdAt: new Date(Date.now() - 86400_000).toISOString() },
      { id: 2, delta: -100, reason: 'REDEEM', orderId: null, balanceAfter: 275, createdAt: new Date(Date.now() - 3 * 86400_000).toISOString() },
    ],
  ],
]);

function getLoyaltyAccount(userId: number): T.LoyaltyAccount {
  let acc = mockLoyaltyAccounts.get(userId);
  if (!acc) {
    acc = {
      points: 0,
      tier: 'MEMBER',
      spend12m: 0,
      nextTier: 'SILVER',
      amountToNextTier: 1000000,
      multiplier: 1.0,
    };
    mockLoyaltyAccounts.set(userId, acc);
  }
  return acc;
}

function getPointsHistory(userId: number): T.PointsEntry[] {
  let list = mockPointsHistoryByUser.get(userId);
  if (!list) {
    list = [];
    mockPointsHistoryByUser.set(userId, list);
  }
  return list;
}

const mockRewards: T.Reward[] = [
  { id: 1, name: 'Giảm 20.000đ cho đơn từ 60.000đ', pointsCost: 150, voucherType: 'FIXED', voucherValue: 20000, maxDiscount: null, minOrder: 60000, validDays: 30, active: true },
  { id: 2, name: 'Giảm 15% tối đa 30.000đ', pointsCost: 200, voucherType: 'PERCENT', voucherValue: 15, maxDiscount: 30000, minOrder: 80000, validDays: 30, active: true },
];

const mockVouchers: T.Voucher[] = [
  {
    id: 1,
    code: 'CHIEU10',
    name: 'Ưu đãi buổi chiều',
    type: 'PERCENT',
    value: 10,
    maxDiscount: 20000,
    minOrder: 80000,
    startAt: '2026-01-01T00:00:00+07:00',
    endAt: '2027-12-31T23:59:59+07:00',
    timeWindow: { from: '14:00', to: '17:00' },
    weekdays: [1, 2, 3, 4, 5],
    channels: ['QR_TABLE', 'PICKUP'],
    minTier: null,
    usageLimit: 500,
    perUserLimit: 5,
    usedCount: 42,
    ownerUserId: null,
    active: true,
  },
  {
    id: 2,
    code: 'MOC20K',
    name: 'Giảm 20K thành viên Vàng',
    type: 'FIXED',
    value: 20000,
    maxDiscount: null,
    minOrder: 60000,
    startAt: '2026-01-01T00:00:00+07:00',
    endAt: '2027-12-31T23:59:59+07:00',
    timeWindow: null,
    weekdays: null,
    channels: null,
    minTier: 'GOLD',
    usageLimit: 100,
    perUserLimit: 2,
    usedCount: 12,
    ownerUserId: 1,
    active: true,
  },
];

const mockReviews: T.Review[] = [
  {
    id: 1,
    orderId: 1,
    productId: 1,
    userName: 'Nguyễn Minh Anh',
    rating: 5,
    comment: 'Cà phê thơm đậm, ít ngọt vừa miệng!',
    photoUrls: [],
    ownerReply: 'Cảm ơn Minh Anh đã ghé Mộc Coffee!',
    repliedAt: new Date(Date.now() - 43200_000).toISOString(),
    hidden: false,
    createdAt: new Date(Date.now() - 86400_000).toISOString(),
  },
  {
    id: 2,
    orderId: 2,
    productId: 2,
    userName: 'Trần Bảo Châu',
    rating: 2,
    comment: 'Đợi hơi lâu vào giờ cao điểm sáng.',
    photoUrls: [],
    ownerReply: null,
    repliedAt: null,
    hidden: false,
    createdAt: new Date(Date.now() - 3600_000).toISOString(),
  },
];

const mockReviewCases: T.ReviewCase[] = [
  {
    id: 1,
    reviewId: 2,
    orderCode: 'MC-261218-0002',
    customerName: 'Trần Bảo Châu',
    rating: 2,
    comment: 'Đợi hơi lâu vào giờ cao điểm sáng.',
    status: 'OPEN',
    assigneeName: null,
    resolutionNote: null,
    createdAt: new Date(Date.now() - 3600_000).toISOString(),
  },
];

const mockCustomerStats: T.CustomerStat[] = [
  { userId: 1, name: 'Nguyễn Minh Anh', phone: '0901234567', tier: 'GOLD', orderCount: 18, totalSpend: 6200000, lastOrderAt: new Date(Date.now() - 86400_000).toISOString(), segment: 'RETURNING' },
  { userId: 101, name: 'Trần Bảo Châu', phone: '0909888777', tier: 'SILVER', orderCount: 5, totalSpend: 2300000, lastOrderAt: new Date(Date.now() - 45 * 86400_000).toISOString(), segment: 'INACTIVE' },
  { userId: 102, name: 'Lê Hoàng Nam', phone: '0912345678', tier: 'MEMBER', orderCount: 1, totalSpend: 85000, lastOrderAt: new Date(Date.now() - 2 * 86400_000).toISOString(), segment: 'NEW' },
];

let mockMarketingSettings: T.MarketingSettings = {
  pointsPerAmount: 10000,
  pointValue: 100,
  tierThresholds: { SILVER: 2000000, GOLD: 5000000, DIAMOND: 10000000 },
  tierMultipliers: { MEMBER: 1.0, SILVER: 1.1, GOLD: 1.2, DIAMOND: 1.5 },
  inactiveDays: 30,
};

const mockCampaigns: T.Campaign[] = [
  {
    id: 1,
    name: 'Mời khách quay lại cuối tháng',
    segment: 'INACTIVE',
    voucherId: 2,
    message: 'Mộc Coffee nhớ bạn! Tặng mã giảm 20K cho đơn kế tiếp.',
    status: 'DRAFT',
    sentCount: 0,
    sentAt: null,
  },
];

const mockAuditLogs: T.AuditEntry[] = [
  {
    id: 1,
    at: new Date(Date.now() - 2 * 3600_000).toISOString(),
    actorId: 5,
    actorName: 'Hoàng Quản Ca',
    actorRole: 'SHIFT_MANAGER',
    action: 'REFUND',
    entityType: 'REFUND',
    entityId: '1',
    before: { refundedTotal: 0 },
    after: { refundedTotal: 29000 },
    reason: 'Khách đổi ý trước khi pha',
    traceId: 'trace-audit-001',
  },
  {
    id: 2,
    at: new Date(Date.now() - 5 * 3600_000).toISOString(),
    actorId: 6,
    actorName: 'Đặng Chủ Quán',
    actorRole: 'OWNER',
    action: 'STOCKTAKE_CONFIRM',
    entityType: 'STOCKTAKE',
    entityId: '1',
    before: { onHand: 4550 },
    after: { onHand: 4500 },
    reason: 'Kiểm kho cuối ngày',
    traceId: 'trace-audit-002',
  },
];

const mockReservations: T.Reservation[] = [
  {
    id: 1,
    code: 'RES-261221-01',
    branchId: 1,
    tableId: 2,
    customerName: 'Nguyễn Minh Anh',
    phone: '0901234567',
    partySize: 4,
    startAt: new Date(Date.now() + 2 * 3600_000).toISOString(),
    durationMinutes: 90,
    status: 'CONFIRMED',
    note: 'Ngồi gần cửa sổ',
    createdAt: new Date(Date.now() - 3600_000).toISOString(),
  },
];

const mockGroupOrders = new Map<string, T.GroupOrder>([
  [
    'GRP123',
    {
      code: 'GRP123',
      status: 'OPEN',
      channel: 'PICKUP',
      tableToken: null,
      participants: [{ id: 'p-host', displayName: 'Nguyễn Minh Anh', isHost: true }],
      items: [],
      subtotal: 0,
      expiresAt: new Date(Date.now() + 45 * 60000).toISOString(),
      orderId: null,
      shareUrl: '/group/GRP123',
    },
  ],
]);

const mockQuizQuestions: T.QuizQuestion[] = [
  {
    id: 1,
    text: 'Bạn muốn mức độ caffeine như thế nào?',
    options: [
      { id: 11, label: 'Đậm tỉnh táo (cà phê phin / espresso)' },
      { id: 12, label: 'Nhẹ nhàng vừa phải (trà / matcha / bạc xỉu)' },
      { id: 13, label: 'Không caffeine (trà thảo mộc / nước ép / sinh tố)' },
    ],
  },
  {
    id: 2,
    text: 'Hương vị chủ đạo bạn yêu thích nhất?',
    options: [
      { id: 21, label: 'Đậm vị cà phê rang mộc nguyên bản' },
      { id: 22, label: 'Béo sữa, kem mịn thơm ngậy' },
      { id: 23, label: 'Trái cây tươi chua ngọt thanh mát' },
      { id: 24, label: 'Trà thanh tao, hậu vị dịu nhẹ' },
    ],
  },
  {
    id: 3,
    text: 'Độ ngọt ưa thích của bạn?',
    options: [
      { id: 31, label: 'Ít ngọt / nguyên bản' },
      { id: 32, label: 'Ngọt vừa cân bằng' },
      { id: 33, label: 'Ngọt đậm, béo thơm' },
    ],
  },
  {
    id: 4,
    text: 'Bạn có muốn thức uống có sữa không?',
    options: [
      { id: 41, label: 'Có, thích vị sữa béo mịn' },
      { id: 42, label: 'Có, nhưng ưu tiên sữa thực vật (yến mạch / dừa)' },
      { id: 43, label: 'Không sữa, thích vị thanh nhẹ' },
    ],
  },
  {
    id: 5,
    text: 'Hôm nay bạn muốn thưởng thức kiểu đồ uống nào?',
    options: [
      { id: 51, label: 'Nóng ấm êm dịu' },
      { id: 52, label: 'Đá lạnh sảng khoái' },
      { id: 53, label: 'Đá xay / sinh tố sánh mịn' },
      { id: 54, label: 'Thức uống giải nhiệt nhẹ bụng' },
    ],
  },
];

const mockStaffProfiles: T.StaffProfile[] = mockUsers
  .filter((u) => u.role !== 'CUSTOMER' && u.role !== 'GUEST')
  .map((u, i) => ({
    userId: u.id,
    fullName: u.fullName,
    role: u.role,
    phone: u.phone,
    hourlyRate: 35000 + i * 5000,
    active: u.active,
  }));

const todayIso = new Date(Date.now() + 7 * 3600_000).toISOString().slice(0, 10);

const mockScheduleSlots: T.ScheduleSlot[] = [
  { id: 1, userId: 2, userName: 'Trần Văn Phục', date: todayIso, start: '07:00', end: '15:00', position: 'WAITER', status: 'SCHEDULED' },
  { id: 2, userId: 3, userName: 'Lê Thị Pha', date: todayIso, start: '07:00', end: '15:00', position: 'BARISTA', status: 'SCHEDULED' },
  { id: 3, userId: 4, userName: 'Phạm Thu Ngân', date: todayIso, start: '14:00', end: '22:00', position: 'CASHIER', status: 'SCHEDULED' },
];

const mockSwapRequests: T.SwapRequest[] = [
  {
    id: 1,
    slot: mockScheduleSlots[0],
    fromUserId: 2,
    toUserId: 3,
    reason: 'Có việc gia đình buổi sáng',
    status: 'PENDING',
  },
];

const mockAttendances: T.Attendance[] = [
  {
    id: 1,
    userId: 3,
    date: todayIso,
    checkIn: new Date(Date.now() - 4 * 3600_000).toISOString(),
    checkOut: null,
    workedMinutes: 240,
    late: false,
  },
];

const currentMonth = todayIso.slice(0, 7);
const mockPayrollLines: T.PayrollLine[] = mockStaffProfiles.map((sp) => {
  const regularMinutes = 9600;
  const overtimeMinutes = 240;
  const gross = Math.floor((sp.hourlyRate * (regularMinutes + 1.5 * overtimeMinutes)) / 60);
  return {
    userId: sp.userId,
    name: sp.fullName,
    month: currentMonth,
    regularMinutes,
    overtimeMinutes,
    hourlyRate: sp.hourlyRate,
    gross,
    net: gross,
    finalized: false,
  };
});

function recomputeIngredientStatus(ing: T.Ingredient) {
  ing.status = ing.onHand <= 0 ? 'OUT' : ing.onHand <= ing.minLevel ? 'LOW' : 'OK';
}

const tier23Handlers = [
  // ---- Store extended (Branches, Delivery Quote, Reservations) ----
  http.get(`${API}/store/branches`, () => HttpResponse.json(mockBranches)),
  http.post(`${API}/store/branches`, async ({ request }) => {
    const b = (await request.json()) as T.BranchInput;
    const created: T.Branch = { ...b, id: genId(), isOpenNow: true };
    mockBranches.push(created);
    return HttpResponse.json(created, { status: 201 });
  }),
  http.get(`${API}/store/delivery-quote`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    const lat = Number(sp.get('lat') ?? mockBranch.lat);
    const lng = Number(sp.get('lng') ?? mockBranch.lng);
    const subtotal = Number(sp.get('subtotal') ?? 0);
    const dLat = (lat - mockBranch.lat) * 111;
    const dLng = (lng - mockBranch.lng) * 109;
    const distanceKm = Math.round(Math.hypot(dLat, dLng) * 10) / 10;
    if (distanceKm > mockBranch.shipping.maxRadiusKm) {
      return HttpResponse.json<T.DeliveryQuote>({
        deliverable: false, distanceKm, fee: 0, etaMinutes: 0, reason: 'OUT_OF_RANGE',
      });
    }
    const tier = mockBranch.shipping.tiers.find((t) => distanceKm <= t.uptoKm) ?? mockBranch.shipping.tiers[mockBranch.shipping.tiers.length - 1];
    const freeThreshold = mockBranch.shipping.freeShipThreshold;
    const fee = freeThreshold !== null && subtotal >= freeThreshold ? 0 : (tier?.fee ?? 25000);
    const etaMinutes = Math.round(mockBranch.shipping.etaBaseMinutes + distanceKm * mockBranch.shipping.etaPerKmMinutes);
    return HttpResponse.json<T.DeliveryQuote>({ deliverable: true, distanceKm, fee, etaMinutes, reason: null });
  }),
  http.get(`${API}/store/reservations/availability`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    const date = sp.get('date') ?? todayIso;
    const partySize = Number(sp.get('partySize') ?? 2);
    const slots: T.ReservationSlot[] = ['09:00', '11:00', '14:00', '17:00', '19:00', '20:30'].map((t, i) => ({
      start: `${date}T${t}:00+07:00`,
      available: partySize <= 10 && i !== 4,
      tablesLeft: partySize > 10 ? 0 : i === 4 ? 0 : 4 - (i % 3),
    }));
    return HttpResponse.json(slots);
  }),
  http.post(`${API}/store/reservations`, async ({ request }) => {
    const b = (await request.json()) as { customerName: string; phone: string; partySize: number; startAt: string; durationMinutes?: number; note?: string | null };
    if (b.partySize > 12 || b.startAt.includes('19:00')) {
      return errRes(409, 'RESERVATION_UNAVAILABLE', 'Không còn bàn trống cho khung giờ hoặc số khách này.');
    }
    const id = genId();
    const res: T.Reservation = {
      id,
      code: `RES-${String(id).padStart(4, '0')}`,
      branchId: Number(request.headers.get('X-Branch-Id') ?? 1),
      tableId: null,
      customerName: b.customerName,
      phone: b.phone,
      partySize: b.partySize,
      startAt: b.startAt,
      durationMinutes: b.durationMinutes ?? 90,
      status: 'PENDING',
      note: b.note ?? null,
      createdAt: new Date().toISOString(),
    };
    const u = getUser(request);
    mockReservations.unshift(res);
    if (u) reservationOwners.set(id, u.id);
    return HttpResponse.json(res, { status: 201 });
  }),
  http.get(`${API}/store/reservations/mine`, ({ request }) => {
    const u = getUser(request);
    const uid = u?.id ?? 1;
    return HttpResponse.json(mockReservations.filter((r) => reservationOwners.get(r.id) === uid));
  }),
  http.delete(`${API}/store/reservations/:id`, ({ params }) => {
    const r = mockReservations.find((x) => x.id === Number(params.id));
    if (!r) return errRes(404, 'NOT_FOUND', 'Không tìm thấy lịch đặt bàn.');
    r.status = 'CANCELLED';
    return new HttpResponse(null, { status: 204 });
  }),
  http.get(`${API}/store/reservations`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    const status = sp.get('status');
    const date = sp.get('date');
    let list = [...mockReservations];
    if (status) list = list.filter((r) => r.status === status);
    if (date) list = list.filter((r) => r.startAt.startsWith(date));
    return HttpResponse.json(list);
  }),
  http.post(`${API}/store/reservations/:id/confirm`, async ({ params, request }) => {
    const r = mockReservations.find((x) => x.id === Number(params.id));
    if (!r) return errRes(404, 'NOT_FOUND', 'Không tìm thấy lịch đặt bàn.');
    const b = (await request.json().catch(() => ({}))) as { tableId?: number | null };
    r.status = 'CONFIRMED';
    if (b.tableId !== undefined) r.tableId = b.tableId;
    return HttpResponse.json(r);
  }),
  http.post(`${API}/store/reservations/:id/seat`, async ({ params, request }) => {
    const r = mockReservations.find((x) => x.id === Number(params.id));
    if (!r) return errRes(404, 'NOT_FOUND', 'Không tìm thấy lịch đặt bàn.');
    const b = (await request.json().catch(() => ({}))) as { tableId?: number | null };
    r.status = 'SEATED';
    if (b.tableId !== undefined) r.tableId = b.tableId;
    return HttpResponse.json(r);
  }),
  http.post(`${API}/store/reservations/:id/cancel`, ({ params }) => {
    const r = mockReservations.find((x) => x.id === Number(params.id));
    if (!r) return errRes(404, 'NOT_FOUND', 'Không tìm thấy lịch đặt bàn.');
    r.status = 'CANCELLED';
    return HttpResponse.json(r);
  }),
  http.post(`${API}/store/reservations/:id/no-show`, ({ params }) => {
    const r = mockReservations.find((x) => x.id === Number(params.id));
    if (!r) return errRes(404, 'NOT_FOUND', 'Không tìm thấy lịch đặt bàn.');
    r.status = 'NO_SHOW';
    return HttpResponse.json(r);
  }),

  // ---- Payments extended (Split bills) ----
  http.get(`${API}/payments/orders/:orderId/bills`, ({ params }) => {
    const orderId = Number(params.orderId);
    return HttpResponse.json(mockBillsByOrder.get(orderId) ?? []);
  }),
  http.post(`${API}/payments/orders/:orderId/split`, async ({ params, request }) => {
    const orderId = Number(params.orderId);
    const o = mockOrders.find((x) => x.id === orderId);
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    const { groups } = (await request.json()) as { groups: { label: string; orderItemIds: number[] }[] };
    const rawTotals = groups.map((g) =>
      g.orderItemIds.reduce((sum, itemId) => sum + (o.items.find((i) => i.id === itemId)?.lineTotal ?? 0), 0),
    );
    const rawSum = rawTotals.reduce((a, b) => a + b, 0) || 1;
    const shares = rawTotals.map((t) => (t * o.total) / rawSum);
    const floors = shares.map((s) => Math.floor(s));
    let rem = o.total - floors.reduce((a, b) => a + b, 0);
    const orderIdx = shares.map((s, idx) => ({ idx, frac: s - floors[idx] })).sort((a, b) => b.frac - a.frac);
    for (let i = 0; i < rem; i++) floors[orderIdx[i % orderIdx.length].idx] += 1;
    const bills: T.Bill[] = groups.map((g, idx) => ({
      id: genId(),
      orderId,
      label: g.label,
      orderItemIds: g.orderItemIds,
      amount: floors[idx],
      paid: false,
    }));
    mockBillsByOrder.set(orderId, bills);
    return HttpResponse.json(bills, { status: 201 });
  }),

  // ---- Cash Shifts ----
  http.get(`${API}/shifts/current`, () => {
    const open = mockShifts.find((s) => s.status === 'OPEN') ?? null;
    return HttpResponse.json(open);
  }),
  http.post(`${API}/shifts/open`, async ({ request }) => {
    if (mockShifts.some((s) => s.status === 'OPEN')) {
      return errRes(409, 'SHIFT_ALREADY_OPEN', 'Ca thu ngân đã được mở.');
    }
    const u = getUser(request);
    const { openingFloat } = (await request.json()) as { openingFloat: number };
    const shift: T.CashShift = {
      id: genId(),
      cashierId: u?.id ?? 4,
      cashierName: u?.fullName ?? 'Phạm Thu Ngân',
      status: 'OPEN',
      openedAt: new Date().toISOString(),
      closedAt: null,
      openingFloat,
      cashIn: 0,
      cashRefunded: 0,
      expectedCash: openingFloat,
      countedCash: null,
      variance: null,
      totalsByMethod: { CASH: 0, VIETQR: 0, E_WALLET: 0 },
      orderCount: 0,
      note: null,
    };
    mockShifts.unshift(shift);
    return HttpResponse.json(shift, { status: 201 });
  }),
  http.post(`${API}/shifts/current/close`, async ({ request }) => {
    const open = mockShifts.find((s) => s.status === 'OPEN');
    if (!open) return errRes(409, 'SHIFT_NOT_OPEN', 'Chưa mở ca thu ngân.');
    const { countedCash, note } = (await request.json()) as { countedCash: number; note?: string | null };
    const variance = countedCash - open.expectedCash;
    if (Math.abs(variance) > 50000 && (!note || !note.trim())) {
      return errRes(400, 'VALIDATION_FAILED', 'Chênh lệch trên 50.000đ bắt buộc nhập ghi chú.');
    }
    open.status = 'CLOSED';
    open.closedAt = new Date().toISOString();
    open.countedCash = countedCash;
    open.variance = variance;
    open.note = note ?? null;
    return HttpResponse.json(open);
  }),
  http.post(`${API}/shifts/current/drawer-open`, () => {
    if (!mockShifts.some((s) => s.status === 'OPEN')) {
      return errRes(409, 'SHIFT_NOT_OPEN', 'Chưa mở ca thu ngân.');
    }
    return new HttpResponse(null, { status: 204 });
  }),
  http.get(`${API}/shifts`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    const page = Number(sp.get('page') ?? 0);
    const size = Number(sp.get('size') ?? 20);
    return HttpResponse.json<T.Page<T.CashShift>>({
      content: mockShifts.slice(page * size, (page + 1) * size),
      page,
      size,
      totalElements: mockShifts.length,
      totalPages: Math.max(1, Math.ceil(mockShifts.length / size)),
    });
  }),
  http.get(`${API}/shifts/:id`, ({ params }) => {
    const s = mockShifts.find((x) => x.id === Number(params.id));
    return s ? HttpResponse.json(s) : errRes(404, 'NOT_FOUND', 'Không tìm thấy ca thu ngân.');
  }),

  // ---- Refunds ----
  http.post(`${API}/refunds/request`, async ({ request }) => {
    const b = (await request.json()) as { orderId: number; amount: number; reason: string };
    const o = mockOrders.find((x) => x.id === b.orderId);
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn hàng.');
    if (b.amount > o.total - o.refundedTotal) {
      return errRes(422, 'REFUND_EXCEEDS_PAID', 'Số tiền hoàn vượt số đã thanh toán.');
    }
    const u = getUser(request);
    const ref: T.Refund = {
      id: genId(),
      orderId: o.id,
      orderCode: o.code,
      amount: b.amount,
      reason: b.reason,
      status: 'REQUESTED',
      method: o.paymentMethod ?? 'CASH',
      requestedBy: { id: u?.id ?? 1, name: u?.fullName ?? 'Khách hàng' },
      decidedBy: null,
      decisionNote: null,
      createdAt: new Date().toISOString(),
      decidedAt: null,
    };
    mockRefunds.unshift(ref);
    return HttpResponse.json(ref, { status: 201 });
  }),
  http.get(`${API}/refunds/mine`, () => HttpResponse.json(mockRefunds)),
  http.get(`${API}/refunds`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    const status = sp.get('status');
    const list = status ? mockRefunds.filter((r) => r.status === status) : mockRefunds;
    return HttpResponse.json<T.Page<T.Refund>>({
      content: list, page: 0, size: 20, totalElements: list.length, totalPages: 1,
    });
  }),
  http.post(`${API}/refunds`, async ({ request }) => {
    const b = (await request.json()) as { orderId: number; amount: number; reason: string; method?: T.PaymentMethod; approvalCode?: string | null };
    const o = mockOrders.find((x) => x.id === b.orderId);
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn hàng.');
    if (b.amount > o.total - o.refundedTotal) {
      return errRes(422, 'REFUND_EXCEEDS_PAID', 'Số tiền hoàn vượt số đã thanh toán.');
    }
    const u = getUser(request);
    if (u && !u.perms.includes('REFUND_EXECUTE')) {
      if (!b.approvalCode) return errRes(403, 'APPROVAL_REQUIRED', 'Cần mã xác nhận của quản lý.');
      const valid = mockApprovals.some((a) => a.code === b.approvalCode && a.orderId === o.id);
      if (!valid) return errRes(403, 'APPROVAL_INVALID', 'Mã xác nhận không hợp lệ.');
    }
    o.refundedTotal += b.amount;
    o.paymentStatus = o.refundedTotal >= o.total ? 'REFUNDED' : 'PARTIALLY_REFUNDED';
    const ref: T.Refund = {
      id: genId(),
      orderId: o.id,
      orderCode: o.code,
      amount: b.amount,
      reason: b.reason,
      status: 'PROCESSED',
      method: b.method ?? o.paymentMethod ?? 'CASH',
      requestedBy: { id: u?.id ?? 4, name: u?.fullName ?? 'Phạm Thu Ngân' },
      decidedBy: { id: u?.id ?? 5, name: u?.fullName ?? 'Hoàng Quản Ca' },
      decisionNote: null,
      createdAt: new Date().toISOString(),
      decidedAt: new Date().toISOString(),
    };
    mockRefunds.unshift(ref);
    return HttpResponse.json(ref, { status: 201 });
  }),
  http.post(`${API}/refunds/:id/approve`, async ({ params, request }) => {
    const r = mockRefunds.find((x) => x.id === Number(params.id));
    if (!r) return errRes(404, 'NOT_FOUND', 'Không tìm thấy yêu cầu hoàn tiền.');
    const { decisionNote } = (await request.json().catch(() => ({}))) as { decisionNote?: string | null };
    r.status = 'PROCESSED';
    r.decidedBy = { id: 5, name: 'Hoàng Quản Ca' };
    r.decisionNote = decisionNote ?? null;
    r.decidedAt = new Date().toISOString();
    return HttpResponse.json(r);
  }),
  http.post(`${API}/refunds/:id/reject`, async ({ params, request }) => {
    const r = mockRefunds.find((x) => x.id === Number(params.id));
    if (!r) return errRes(404, 'NOT_FOUND', 'Không tìm thấy yêu cầu hoàn tiền.');
    const { decisionNote } = (await request.json().catch(() => ({}))) as { decisionNote?: string | null };
    r.status = 'REJECTED';
    r.decidedBy = { id: 5, name: 'Hoàng Quản Ca' };
    r.decisionNote = decisionNote ?? null;
    r.decidedAt = new Date().toISOString();
    return HttpResponse.json(r);
  }),

  // ---- Inventory ----
  http.get(`${API}/inventory/ingredients`, () => HttpResponse.json(mockIngredients)),
  http.post(`${API}/inventory/ingredients`, async ({ request }) => {
    const b = (await request.json()) as { name: string; unit: T.Ingredient['unit']; minLevel: number; avgCost?: number };
    const ing: T.Ingredient = {
      id: genId(), name: b.name, unit: b.unit, onHand: 0, minLevel: b.minLevel,
      avgCost: b.avgCost ?? 0, status: 'OUT', nearestExpiry: null,
    };
    mockIngredients.push(ing);
    return HttpResponse.json(ing, { status: 201 });
  }),
  http.put(`${API}/inventory/ingredients/:id`, async ({ params, request }) => {
    const ing = mockIngredients.find((x) => x.id === Number(params.id));
    if (!ing) return errRes(404, 'NOT_FOUND', 'Không tìm thấy nguyên liệu.');
    Object.assign(ing, await request.json());
    recomputeIngredientStatus(ing);
    return HttpResponse.json(ing);
  }),
  http.delete(`${API}/inventory/ingredients/:id`, ({ params }) => {
    const idx = mockIngredients.findIndex((x) => x.id === Number(params.id));
    if (idx < 0) return errRes(404, 'NOT_FOUND', 'Không tìm thấy nguyên liệu.');
    mockIngredients.splice(idx, 1);
    return new HttpResponse(null, { status: 204 });
  }),
  http.get(`${API}/inventory/ingredients/:id/batches`, ({ params }) =>
    HttpResponse.json(mockBatches.filter((b) => b.ingredientId === Number(params.id))),
  ),
  http.get(`${API}/inventory/suppliers`, () => HttpResponse.json(mockSuppliers)),
  http.post(`${API}/inventory/suppliers`, async ({ request }) => {
    const b = (await request.json()) as Omit<T.Supplier, 'id'>;
    const s: T.Supplier = { ...b, id: genId() };
    mockSuppliers.push(s);
    return HttpResponse.json(s, { status: 201 });
  }),
  http.put(`${API}/inventory/suppliers/:id`, async ({ params, request }) => {
    const s = mockSuppliers.find((x) => x.id === Number(params.id));
    if (!s) return errRes(404, 'NOT_FOUND', 'Không tìm thấy nhà cung cấp.');
    Object.assign(s, await request.json());
    return HttpResponse.json(s);
  }),
  http.get(`${API}/inventory/receipts`, () => HttpResponse.json(mockReceipts)),
  http.post(`${API}/inventory/receipts`, async ({ request }) => {
    const b = (await request.json()) as { supplierId: number; lines: T.ReceiptLine[]; note?: string | null };
    const sup = mockSuppliers.find((x) => x.id === b.supplierId);
    const id = genId();
    let total = 0;
    for (const line of b.lines) {
      total += line.quantity * line.unitCost;
      const ing = mockIngredients.find((x) => x.id === line.ingredientId);
      if (ing) {
        const nextQty = ing.onHand + line.quantity;
        ing.avgCost = nextQty > 0 ? Math.round((ing.onHand * ing.avgCost + line.quantity * line.unitCost) / nextQty) : line.unitCost;
        ing.onHand = nextQty;
        if (line.expiryDate && (!ing.nearestExpiry || line.expiryDate < ing.nearestExpiry)) {
          ing.nearestExpiry = line.expiryDate;
        }
        recomputeIngredientStatus(ing);
      }
      mockBatches.push({ id: genId(), ingredientId: line.ingredientId, receiptId: id, quantityRemaining: line.quantity, unitCost: line.unitCost, expiryDate: line.expiryDate });
      mockMovements.unshift({ id: genId(), ingredientId: line.ingredientId, type: 'RECEIPT', quantity: line.quantity, cost: line.quantity * line.unitCost, orderId: null, createdAt: new Date().toISOString(), note: b.note ?? null });
    }
    const rec: T.StockReceipt = {
      id,
      code: `PN-${String(id).padStart(4, '0')}`,
      supplierId: b.supplierId,
      supplierName: sup?.name ?? 'Nhà cung cấp',
      receivedAt: new Date().toISOString(),
      lines: b.lines,
      total,
      note: b.note ?? null,
    };
    mockReceipts.unshift(rec);
    return HttpResponse.json(rec, { status: 201 });
  }),
  http.get(`${API}/inventory/stocktakes`, () => HttpResponse.json(mockStocktakes)),
  http.post(`${API}/inventory/stocktakes`, async ({ request }) => {
    const b = (await request.json()) as { lines: { ingredientId: number; countedQty: number }[]; note?: string | null };
    const id = genId();
    const lines: T.StocktakeLine[] = b.lines.map((l) => {
      const ing = mockIngredients.find((x) => x.id === l.ingredientId);
      const systemQty = ing?.onHand ?? 0;
      const variance = l.countedQty - systemQty;
      return {
        ingredientId: l.ingredientId,
        ingredientName: ing?.name ?? `#${l.ingredientId}`,
        systemQty,
        countedQty: l.countedQty,
        variance,
        varianceValue: Math.round(variance * (ing?.avgCost ?? 0)),
      };
    });
    const st: T.Stocktake = { id, code: `KK-${String(id).padStart(4, '0')}`, countedAt: new Date().toISOString(), status: 'DRAFT', lines, note: b.note ?? null };
    mockStocktakes.unshift(st);
    return HttpResponse.json(st, { status: 201 });
  }),
  http.post(`${API}/inventory/stocktakes/:id/confirm`, ({ params }) => {
    const st = mockStocktakes.find((x) => x.id === Number(params.id));
    if (!st) return errRes(404, 'NOT_FOUND', 'Không tìm thấy phiếu kiểm kho.');
    st.status = 'CONFIRMED';
    for (const line of st.lines) {
      const ing = mockIngredients.find((x) => x.id === line.ingredientId);
      if (ing) {
        ing.onHand = line.countedQty;
        recomputeIngredientStatus(ing);
      }
      if (line.variance !== 0) {
        mockMovements.unshift({
          id: genId(), ingredientId: line.ingredientId, type: 'ADJUST', quantity: line.variance,
          cost: Math.abs(line.varianceValue), orderId: null, createdAt: new Date().toISOString(), note: st.code,
        });
      }
    }
    return HttpResponse.json(st);
  }),
  http.post(`${API}/inventory/waste`, async ({ request }) => {
    const b = (await request.json()) as { ingredientId: number; quantity: number; reason: string; note?: string | null };
    const ing = mockIngredients.find((x) => x.id === b.ingredientId);
    if (!ing) return errRes(404, 'NOT_FOUND', 'Không tìm thấy nguyên liệu.');
    if (b.quantity > ing.onHand) {
      return errRes(409, 'INSUFFICIENT_STOCK', 'Số lượng hao hụt vượt tồn kho hiện tại.');
    }
    ing.onHand -= b.quantity;
    recomputeIngredientStatus(ing);
    const mv: T.StockMovement = {
      id: genId(), ingredientId: ing.id, type: 'WASTE', quantity: -b.quantity,
      cost: Math.round(b.quantity * ing.avgCost), orderId: null, createdAt: new Date().toISOString(), note: b.note ?? b.reason,
    };
    mockMovements.unshift(mv);
    return HttpResponse.json(mv, { status: 201 });
  }),
  http.get(`${API}/inventory/recipes/:productId`, ({ params }) => {
    const productId = Number(params.productId);
    return HttpResponse.json<T.Recipe>(
      mockRecipes.get(productId) ?? { productId, lines: [], optionAdjustments: [], costPerUnit: 0 },
    );
  }),
  http.put(`${API}/inventory/recipes/:productId`, async ({ params, request }) => {
    const productId = Number(params.productId);
    const b = (await request.json()) as { lines: T.RecipeLine[]; optionAdjustments: T.RecipeAdjustment[] };
    const costPerUnit = b.lines.reduce((sum, l) => {
      const ing = mockIngredients.find((x) => x.id === l.ingredientId);
      return sum + Math.round(l.quantity * (ing?.avgCost ?? 0));
    }, 0);
    const rec: T.Recipe = { productId, lines: b.lines, optionAdjustments: b.optionAdjustments, costPerUnit };
    mockRecipes.set(productId, rec);
    return HttpResponse.json(rec);
  }),
  http.get(`${API}/inventory/movements`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    const ingId = sp.get('ingredientId');
    const type = sp.get('type');
    let list = [...mockMovements];
    if (ingId) list = list.filter((m) => m.ingredientId === Number(ingId));
    if (type) list = list.filter((m) => m.type === type);
    return HttpResponse.json<T.Page<T.StockMovement>>({
      content: list, page: 0, size: 20, totalElements: list.length, totalPages: 1,
    });
  }),
  http.get(`${API}/inventory/alerts`, ({ request }) => {
    const ack = new URL(request.url).searchParams.get('acknowledged');
    const list = ack === null ? mockAlerts : mockAlerts.filter((a) => String(a.acknowledged) === ack);
    return HttpResponse.json(list);
  }),
  http.post(`${API}/inventory/alerts/:id/ack`, ({ params }) => {
    const a = mockAlerts.find((x) => x.id === Number(params.id));
    if (!a) return errRes(404, 'NOT_FOUND', 'Không tìm thấy cảnh báo.');
    a.acknowledged = true;
    return HttpResponse.json(a);
  }),
  http.get(`${API}/inventory/variance`, () =>
    HttpResponse.json<T.VarianceRow[]>([
      { ingredientId: 1, name: 'Hạt Robusta rang mộc', theoretical: 200, actual: 250, variance: 50, varianceValue: 11000 },
      { ingredientId: 2, name: 'Sữa tươi thanh trùng', theoretical: 800, actual: 950, variance: 150, varianceValue: 5250 },
    ]),
  ),

  // ---- Loyalty & Vouchers ----
  http.get(`${API}/loyalty/me`, ({ request }) => {
    const u = getUser(request);
    return HttpResponse.json(getLoyaltyAccount(u?.id ?? 1));
  }),
  http.get(`${API}/loyalty/me/history`, ({ request }) => {
    const u = getUser(request);
    const history = getPointsHistory(u?.id ?? 1);
    return HttpResponse.json<T.Page<T.PointsEntry>>({
      content: history, page: 0, size: 20, totalElements: history.length, totalPages: Math.max(1, Math.ceil(history.length / 20)),
    });
  }),
  http.get(`${API}/loyalty/rewards`, () => HttpResponse.json(mockRewards.filter((r) => r.active))),
  http.post(`${API}/loyalty/rewards/:id/redeem`, ({ params, request }) => {
    const u = getUser(request);
    const uid = u?.id ?? 1;
    const acc = getLoyaltyAccount(uid);
    const history = getPointsHistory(uid);
    const reward = mockRewards.find((r) => r.id === Number(params.id));
    if (!reward) return errRes(404, 'NOT_FOUND', 'Không tìm thấy quà đổi điểm.');
    if (acc.points < reward.pointsCost) {
      return errRes(422, 'POINTS_INSUFFICIENT', 'Điểm tích luỹ không đủ.');
    }
    acc.points -= reward.pointsCost;
    history.unshift({
      id: genId(), delta: -reward.pointsCost, reason: 'REDEEM', orderId: null,
      balanceAfter: acc.points, createdAt: new Date().toISOString(),
    });
    const voucher: T.Voucher = {
      id: genId(),
      code: `REWARD${genId()}`,
      name: reward.name,
      type: reward.voucherType,
      value: reward.voucherValue,
      maxDiscount: reward.maxDiscount,
      minOrder: reward.minOrder,
      startAt: new Date().toISOString(),
      endAt: new Date(Date.now() + reward.validDays * 86400_000).toISOString(),
      timeWindow: null,
      weekdays: null,
      channels: null,
      minTier: null,
      usageLimit: 1,
      perUserLimit: 1,
      usedCount: 0,
      ownerUserId: uid,
      active: true,
    };
    mockVouchers.unshift(voucher);
    return HttpResponse.json(voucher, { status: 201 });
  }),

  http.get(`${API}/vouchers/mine`, ({ request }) => {
    const u = getUser(request);
    const uid = u?.id ?? 1;
    const acc = getLoyaltyAccount(uid);
    const list = mockVouchers.filter((v) => {
      if (!v.active) return false;
      if (v.ownerUserId !== null && v.ownerUserId !== uid) return false;
      if (v.minTier && TIER_RANK[acc.tier] < TIER_RANK[v.minTier]) return false;
      return true;
    });
    return HttpResponse.json(list);
  }),
  http.post(`${API}/vouchers/validate`, async ({ request }) => {
    const u = getUser(request);
    const acc = getLoyaltyAccount(u?.id ?? 1);
    const { code, subtotal, channel } = (await request.json()) as { code: string; subtotal: number; channel: T.OrderChannel };
    const v = mockVouchers.find((x) => x.code.toUpperCase() === code.trim().toUpperCase());
    if (!v) return HttpResponse.json<T.VoucherValidation>({ valid: false, discount: 0, reason: 'NOT_FOUND', voucher: null });
    if (!v.active) return HttpResponse.json<T.VoucherValidation>({ valid: false, discount: 0, reason: 'INACTIVE', voucher: null });
    if (Date.now() > Date.parse(v.endAt)) return HttpResponse.json<T.VoucherValidation>({ valid: false, discount: 0, reason: 'EXPIRED', voucher: null });
    if (v.minTier && TIER_RANK[acc.tier] < TIER_RANK[v.minTier]) return HttpResponse.json<T.VoucherValidation>({ valid: false, discount: 0, reason: 'TIER', voucher: null });
    if (subtotal < v.minOrder) return HttpResponse.json<T.VoucherValidation>({ valid: false, discount: 0, reason: 'MIN_ORDER', voucher: null });
    if (v.channels && !v.channels.includes(channel)) return HttpResponse.json<T.VoucherValidation>({ valid: false, discount: 0, reason: 'CHANNEL', voucher: null });
    if (v.usageLimit !== null && v.usedCount >= v.usageLimit) return HttpResponse.json<T.VoucherValidation>({ valid: false, discount: 0, reason: 'USED_UP', voucher: null });
    const rawDiscount = v.type === 'PERCENT' ? Math.round((subtotal * v.value) / 100) : v.value;
    const discount = v.maxDiscount !== null ? Math.min(rawDiscount, v.maxDiscount) : rawDiscount;
    return HttpResponse.json<T.VoucherValidation>({
      valid: true,
      discount: Math.min(discount, subtotal),
      reason: null,
      voucher: { code: v.code, name: v.name, type: v.type, value: v.value },
    });
  }),
  http.get(`${API}/vouchers`, () => HttpResponse.json(mockVouchers)),
  http.post(`${API}/vouchers`, async ({ request }) => {
    const b = (await request.json()) as T.VoucherInput;
    const v: T.Voucher = { ...b, id: genId(), usedCount: 0, ownerUserId: null };
    mockVouchers.unshift(v);
    return HttpResponse.json(v, { status: 201 });
  }),
  http.put(`${API}/vouchers/:id`, async ({ params, request }) => {
    const v = mockVouchers.find((x) => x.id === Number(params.id));
    if (!v) return errRes(404, 'NOT_FOUND', 'Không tìm thấy voucher.');
    Object.assign(v, await request.json());
    return HttpResponse.json(v);
  }),
  http.patch(`${API}/vouchers/:id/active`, async ({ params, request }) => {
    const v = mockVouchers.find((x) => x.id === Number(params.id));
    if (!v) return errRes(404, 'NOT_FOUND', 'Không tìm thấy voucher.');
    const { active } = (await request.json()) as { active: boolean };
    v.active = active;
    return HttpResponse.json(v);
  }),
  http.get(`${API}/admin/rewards`, () => HttpResponse.json(mockRewards)),
  http.post(`${API}/admin/rewards`, async ({ request }) => {
    const b = (await request.json()) as Omit<T.Reward, 'id'>;
    const r: T.Reward = { ...b, id: genId() };
    mockRewards.push(r);
    return HttpResponse.json(r, { status: 201 });
  }),
  http.put(`${API}/admin/rewards/:id`, async ({ params, request }) => {
    const r = mockRewards.find((x) => x.id === Number(params.id));
    if (!r) return errRes(404, 'NOT_FOUND', 'Không tìm thấy quà đổi điểm.');
    Object.assign(r, await request.json());
    return HttpResponse.json(r);
  }),

  // ---- Reviews & Review Cases ----
  http.post(`${API}/reviews`, async ({ request }) => {
    const fd = await request.formData();
    const orderId = Number(fd.get('orderId') ?? 1);
    const productIdRaw = fd.get('productId');
    const rating = Number(fd.get('rating') ?? 5);
    const comment = String(fd.get('comment') ?? '');
    const u = getUser(request);
    const rev: T.Review = {
      id: genId(),
      orderId,
      productId: productIdRaw ? Number(productIdRaw) : null,
      userName: u?.fullName ?? 'Khách hàng',
      rating,
      comment,
      photoUrls: [],
      ownerReply: null,
      repliedAt: null,
      hidden: false,
      createdAt: new Date().toISOString(),
    };
    mockReviews.unshift(rev);
    if (rating <= 2) {
      mockReviewCases.unshift({
        id: genId(), reviewId: rev.id, orderCode: `MC-${orderId}`, customerName: rev.userName,
        rating, comment, status: 'OPEN', assigneeName: null, resolutionNote: null, createdAt: rev.createdAt,
      });
    }
    return HttpResponse.json(rev, { status: 201 });
  }),
  http.get(`${API}/reviews`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    const pid = sp.get('productId');
    let list = mockReviews.filter((r) => !r.hidden);
    if (pid) list = list.filter((r) => r.productId === Number(pid));
    return HttpResponse.json<T.Page<T.Review>>({
      content: list, page: 0, size: 10, totalElements: list.length, totalPages: 1,
    });
  }),
  http.get(`${API}/reviews/mine`, ({ request }) => {
    const u = getUser(request);
    const uid = u?.id ?? 1;
    return HttpResponse.json(mockReviews.filter((r) => (r as T.Review & { userId?: number }).userId === uid || (uid === 1 && (r as T.Review & { userId?: number }).userId === undefined)));
  }),
  http.get(`${API}/admin/reviews`, () =>
    HttpResponse.json<T.Page<T.Review>>({
      content: mockReviews, page: 0, size: 20, totalElements: mockReviews.length, totalPages: 1,
    }),
  ),
  http.post(`${API}/admin/reviews/:id/reply`, async ({ params, request }) => {
    const rev = mockReviews.find((x) => x.id === Number(params.id));
    if (!rev) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đánh giá.');
    const { reply } = (await request.json()) as { reply: string };
    rev.ownerReply = reply;
    rev.repliedAt = new Date().toISOString();
    return HttpResponse.json(rev);
  }),
  http.patch(`${API}/admin/reviews/:id/hidden`, async ({ params, request }) => {
    const rev = mockReviews.find((x) => x.id === Number(params.id));
    if (!rev) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đánh giá.');
    const { hidden } = (await request.json()) as { hidden: boolean };
    rev.hidden = hidden;
    return HttpResponse.json(rev);
  }),
  http.get(`${API}/admin/review-cases`, () => HttpResponse.json(mockReviewCases)),
  http.patch(`${API}/admin/review-cases/:id`, async ({ params, request }) => {
    const rc = mockReviewCases.find((x) => x.id === Number(params.id));
    if (!rc) return errRes(404, 'NOT_FOUND', 'Không tìm thấy case xử lý.');
    const b = (await request.json()) as { status: T.ReviewCase['status']; resolutionNote?: string | null };
    rc.status = b.status;
    if (b.resolutionNote !== undefined) rc.resolutionNote = b.resolutionNote;
    rc.assigneeName = 'Hoàng Quản Ca';
    return HttpResponse.json(rc);
  }),

  // ---- CRM & Campaigns ----
  http.get(`${API}/crm/customers`, ({ request }) => {
    const seg = new URL(request.url).searchParams.get('segment');
    const list = seg ? mockCustomerStats.filter((c) => c.segment === seg) : mockCustomerStats;
    return HttpResponse.json<T.Page<T.CustomerStat>>({
      content: list, page: 0, size: 20, totalElements: list.length, totalPages: 1,
    });
  }),
  http.get(`${API}/crm/segments`, () =>
    HttpResponse.json({
      NEW: mockCustomerStats.filter((c) => c.segment === 'NEW').length,
      RETURNING: mockCustomerStats.filter((c) => c.segment === 'RETURNING').length,
      INACTIVE: mockCustomerStats.filter((c) => c.segment === 'INACTIVE').length,
    }),
  ),
  http.get(`${API}/crm/settings`, () => HttpResponse.json(mockMarketingSettings)),
  http.put(`${API}/crm/settings`, async ({ request }) => {
    mockMarketingSettings = (await request.json()) as T.MarketingSettings;
    return HttpResponse.json(mockMarketingSettings);
  }),
  http.get(`${API}/crm/campaigns`, () => HttpResponse.json(mockCampaigns)),
  http.post(`${API}/crm/campaigns`, async ({ request }) => {
    const b = (await request.json()) as { name: string; segment: T.Campaign['segment']; voucherId: number | null; message: string };
    const c: T.Campaign = { id: genId(), ...b, status: 'DRAFT', sentCount: 0, sentAt: null };
    mockCampaigns.unshift(c);
    return HttpResponse.json(c, { status: 201 });
  }),
  http.post(`${API}/crm/campaigns/:id/send`, ({ params }) => {
    const c = mockCampaigns.find((x) => x.id === Number(params.id));
    if (!c) return errRes(404, 'NOT_FOUND', 'Không tìm thấy chiến dịch.');
    if (c.status === 'SENT') return errRes(409, 'CONFLICT', 'Chiến dịch đã được gửi.');
    c.status = 'SENT';
    c.sentCount = c.segment === 'ALL' ? mockCustomerStats.length : mockCustomerStats.filter((x) => x.segment === c.segment).length;
    c.sentAt = new Date().toISOString();
    return HttpResponse.json(c);
  }),

  // ---- Audit Logs ----
  http.get(`${API}/audit-logs`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    const action = sp.get('action');
    const entityType = sp.get('entityType');
    let list = [...mockAuditLogs];
    if (action) list = list.filter((a) => a.action === action);
    if (entityType) list = list.filter((a) => a.entityType === entityType);
    return HttpResponse.json<T.Page<T.AuditEntry>>({
      content: list, page: 0, size: 20, totalElements: list.length, totalPages: 1,
    });
  }),
  http.get(`${API}/audit-logs/:id`, ({ params }) => {
    const entry = mockAuditLogs.find((x) => x.id === Number(params.id));
    return entry ? HttpResponse.json(entry) : errRes(404, 'NOT_FOUND', 'Không tìm thấy bản ghi audit.');
  }),

  // ---- Group Orders ----
  http.post(`${API}/group-orders`, async ({ request }) => {
    const b = (await request.json()) as { channel: T.OrderChannel; tableToken?: string | null };
    const u = getUser(request);
    const code = `GRP${Math.random().toString(36).slice(2, 6).toUpperCase()}`;
    const group: T.GroupOrder = {
      code,
      status: 'OPEN',
      channel: b.channel,
      tableToken: b.tableToken ?? null,
      participants: [{ id: 'p-host', displayName: u?.fullName ?? 'Chủ nhóm', isHost: true }],
      items: [],
      subtotal: 0,
      expiresAt: new Date(Date.now() + 60 * 60000).toISOString(),
      orderId: null,
      shareUrl: `/group/${code}`,
    };
    mockGroupOrders.set(code, group);
    return HttpResponse.json(group, { status: 201 });
  }),
  http.get(`${API}/group-orders/:code`, ({ params }) => {
    const g = mockGroupOrders.get(String(params.code));
    if (!g) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn nhóm.');
    if (g.status === 'EXPIRED') return errRes(410, 'GROUP_ORDER_EXPIRED', 'Đơn nhóm đã hết hạn.');
    return HttpResponse.json(g);
  }),
  http.post(`${API}/group-orders/:code/join`, async ({ params, request }) => {
    const g = mockGroupOrders.get(String(params.code));
    if (!g) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn nhóm.');
    if (g.status === 'EXPIRED') return errRes(410, 'GROUP_ORDER_EXPIRED', 'Đơn nhóm đã hết hạn.');
    if (g.status !== 'OPEN') return errRes(409, 'GROUP_ORDER_LOCKED', 'Đơn nhóm đã khoá.');
    const { displayName } = (await request.json()) as { displayName: string };
    const pid = `p-${genId()}`;
    g.participants.push({ id: pid, displayName, isHost: false });
    return HttpResponse.json({ participantToken: `ptok-${pid}`, group: g });
  }),
  http.put(`${API}/group-orders/:code/items`, async ({ params, request }) => {
    const g = mockGroupOrders.get(String(params.code));
    if (!g) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn nhóm.');
    if (g.status === 'EXPIRED') return errRes(410, 'GROUP_ORDER_EXPIRED', 'Đơn nhóm đã hết hạn.');
    if (g.status !== 'OPEN') return errRes(409, 'GROUP_ORDER_LOCKED', 'Đơn nhóm đã khoá.');
    const b = (await request.json()) as T.CartLineInput;
    const p = mockProducts.find((x) => x.id === b.productId);
    if (!p) return errRes(404, 'NOT_FOUND', 'Không tìm thấy món.');
    const chosen = buildChosen(p, b.selections);
    const unitPrice = p.basePrice + chosen.reduce((s, c) => s + c.extraPrice, 0);
    const ptok = request.headers.get('X-Participant-Token') ?? 'p-host';
    const participant = g.participants.find((x) => ptok.includes(x.id)) ?? g.participants[0];
    g.items.push({
      itemKey: `${p.id}-${genId()}`,
      productId: p.id,
      productName: p.name,
      imageUrl: p.imageUrl,
      chosen,
      quantity: b.quantity,
      unitPrice,
      lineTotal: unitPrice * b.quantity,
      note: b.note,
      available: true,
      issue: null,
      addedBy: participant?.displayName ?? 'Thành viên',
    });
    g.subtotal = g.items.reduce((s, i) => s + i.lineTotal, 0);
    return HttpResponse.json(g);
  }),
  http.delete(`${API}/group-orders/:code/items/:itemKey`, ({ params }) => {
    const g = mockGroupOrders.get(String(params.code));
    if (!g) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn nhóm.');
    if (g.status === 'EXPIRED') return errRes(410, 'GROUP_ORDER_EXPIRED', 'Đơn nhóm đã hết hạn.');
    if (g.status !== 'OPEN') return errRes(409, 'GROUP_ORDER_LOCKED', 'Đơn nhóm đã khoá.');
    g.items = g.items.filter((i) => i.itemKey !== String(params.itemKey));
    g.subtotal = g.items.reduce((s, i) => s + i.lineTotal, 0);
    return HttpResponse.json(g);
  }),
  http.post(`${API}/group-orders/:code/lock`, ({ params }) => {
    const g = mockGroupOrders.get(String(params.code));
    if (!g) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn nhóm.');
    if (g.status === 'EXPIRED') return errRes(410, 'GROUP_ORDER_EXPIRED', 'Đơn nhóm đã hết hạn.');
    g.status = 'LOCKED';
    return HttpResponse.json(g);
  }),
  http.post(`${API}/group-orders/:code/checkout`, ({ params }) => {
    const g = mockGroupOrders.get(String(params.code));
    if (!g) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn nhóm.');
    if (g.status === 'EXPIRED') return errRes(410, 'GROUP_ORDER_EXPIRED', 'Đơn nhóm đã hết hạn.');
    const id = genId();
    const order: T.Order = {
      id,
      code: `MC-GRP-${String(id).padStart(4, '0')}`,
      branchId: 1,
      channel: g.channel,
      serviceType: g.channel === 'QR_TABLE' ? 'DINE_IN' : 'TAKE_AWAY',
      status: 'PENDING',
      paymentStatus: 'UNPAID',
      paymentMethod: null,
      customerId: 1,
      customerName: g.participants[0]?.displayName ?? 'Nhóm khách',
      customerPhone: null,
      tableId: null,
      tableName: null,
      pickupAt: null,
      delivery: null,
      items: g.items.map((l) => ({
        id: genId(), productId: l.productId, productName: l.productName, quantity: l.quantity,
        unitPrice: l.unitPrice, lineTotal: l.lineTotal, chosen: l.chosen, note: l.note, prepStatus: 'QUEUED',
      })),
      subtotal: g.subtotal, voucherCode: null, voucherDiscount: 0, pointsUsed: 0, pointsDiscount: 0,
      deliveryFee: 0, total: g.subtotal, refundedTotal: 0, note: `Đơn nhóm ${g.code}`, etaMinutes: null,
      reason: null, createdBy: null, createdAt: new Date().toISOString(), confirmedAt: null, readyAt: null, completedAt: null, updatedAt: new Date().toISOString(),
    };
    mockOrders.unshift(order);
    g.status = 'CHECKED_OUT';
    g.orderId = order.id;
    return HttpResponse.json(order, { status: 201 });
  }),
  http.get(`${API}/group-orders/:code/stream`, () => {
    const encoder = new TextEncoder();
    const stream = new ReadableStream({
      start(controller) {
        controller.enqueue(encoder.encode(': keepalive\n\n'));
      },
    });
    return new HttpResponse(stream, {
      headers: { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-cache' },
    });
  }),

  // ---- Quiz ----
  http.get(`${API}/quiz`, () => HttpResponse.json({ questions: mockQuizQuestions })),
  http.post(`${API}/quiz/answers`, async ({ request }) => {
    const body = (await request.json().catch(() => ({}))) as { answers?: Record<string, string> };
    const ans = body.answers ?? {};
    const q1 = ans['1'] ?? '11';
    const q2 = ans['2'] ?? '21';
    const q3 = ans['3'] ?? '32';
    const q4 = ans['4'] ?? '41';
    const q5 = ans['5'] ?? '52';

    const caffeine: T.TasteProfile['caffeine'] = q1 === '13' ? 'NONE' : q1 === '12' ? 'LOW' : 'HIGH';
    const sweetness: T.TasteProfile['sweetness'] = q3 === '31' ? 'LOW' : q3 === '33' ? 'HIGH' : 'MEDIUM';
    const milk = q4 !== '43';

    const flavorSet = new Set<T.FlavorTag>();
    if (q2 === '21') { flavorSet.add('STRONG'); flavorSet.add(milk ? 'MILKY' : 'REFRESHING'); }
    else if (q2 === '22') { flavorSet.add('CREAMY'); flavorSet.add('MILKY'); }
    else if (q2 === '23') { flavorSet.add('FRUITY'); flavorSet.add('REFRESHING'); }
    else { flavorSet.add('REFRESHING'); flavorSet.add(milk ? 'CREAMY' : 'SWEET'); }
    if (sweetness === 'HIGH') flavorSet.add('SWEET');
    const flavors = Array.from(flavorSet).slice(0, 2);

    const scored = mockProducts
      .filter((p) => p.active && p.available && p.categoryId !== 6)
      .map((p) => {
        let score = 0;
        for (const f of flavors) if (p.flavorTags.includes(f)) score += 3;
        const caf = p.caffeineMg ?? 0;
        if (caffeine === 'NONE' && caf === 0) score += 4;
        else if (caffeine === 'LOW' && caf > 0 && caf <= 65) score += 3;
        else if (caffeine === 'HIGH' && caf >= 70) score += 4;
        if (!milk && p.dietaryTags.includes('DAIRY_FREE')) score += 2;
        if (q4 === '42' && p.dietaryTags.includes('VEGAN')) score += 3;
        if (sweetness === 'LOW' && p.dietaryTags.includes('LOW_SUGAR')) score += 2;
        if (q5 === '53' && (p.categoryId === 4 || p.categoryId === 5)) score += 3;
        if (q5 === '54' && (p.categoryId === 3 || p.categoryId === 5)) score += 2;
        if (q5 === '51' && p.name.toLowerCase().includes('nóng')) score += 3;
        return { p, score };
      })
      .sort((a, b) => b.score - a.score || b.p.ratingCount - a.p.ratingCount)
      .slice(0, 6)
      .map((x) => x.p);

    return HttpResponse.json<T.QuizResult>({
      profile: { flavors, caffeine, sweetness, milk },
      products: scored,
    });
  }),

  // ---- HR ----
  http.get(`${API}/hr/staff`, () => HttpResponse.json(mockStaffProfiles)),
  http.put(`${API}/hr/staff/:userId`, async ({ params, request }) => {
    const sp = mockStaffProfiles.find((x) => x.userId === Number(params.userId));
    if (!sp) return errRes(404, 'NOT_FOUND', 'Không tìm thấy hồ sơ nhân sự.');
    Object.assign(sp, await request.json());
    return HttpResponse.json(sp);
  }),
  http.get(`${API}/hr/schedule`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    const userId = sp.get('userId');
    const list = userId ? mockScheduleSlots.filter((s) => s.userId === Number(userId)) : mockScheduleSlots;
    return HttpResponse.json(list);
  }),
  http.post(`${API}/hr/schedule`, async ({ request }) => {
    const b = (await request.json()) as { userId: number; date: string; start: string; end: string; position: T.Role };
    const staff = mockStaffProfiles.find((x) => x.userId === b.userId);
    const slot: T.ScheduleSlot = {
      id: genId(), userId: b.userId, userName: staff?.fullName ?? `NV #${b.userId}`,
      date: b.date, start: b.start, end: b.end, position: b.position, status: 'SCHEDULED',
    };
    mockScheduleSlots.push(slot);
    return HttpResponse.json(slot, { status: 201 });
  }),
  http.put(`${API}/hr/schedule/:id`, async ({ params, request }) => {
    const slot = mockScheduleSlots.find((x) => x.id === Number(params.id));
    if (!slot) return errRes(404, 'NOT_FOUND', 'Không tìm thấy ca làm.');
    Object.assign(slot, await request.json());
    return HttpResponse.json(slot);
  }),
  http.delete(`${API}/hr/schedule/:id`, ({ params }) => {
    const idx = mockScheduleSlots.findIndex((x) => x.id === Number(params.id));
    if (idx < 0) return errRes(404, 'NOT_FOUND', 'Không tìm thấy ca làm.');
    mockScheduleSlots.splice(idx, 1);
    return new HttpResponse(null, { status: 204 });
  }),
  http.get(`${API}/hr/swap-requests`, () => HttpResponse.json(mockSwapRequests)),
  http.post(`${API}/hr/swap-requests`, async ({ request }) => {
    const b = (await request.json()) as { slotId: number; toUserId?: number | null; reason: string };
    const slot = mockScheduleSlots.find((x) => x.id === b.slotId);
    if (!slot) return errRes(404, 'NOT_FOUND', 'Không tìm thấy ca làm.');
    const u = getUser(request);
    const req: T.SwapRequest = {
      id: genId(), slot, fromUserId: u?.id ?? slot.userId, toUserId: b.toUserId ?? null, reason: b.reason, status: 'PENDING',
    };
    mockSwapRequests.unshift(req);
    return HttpResponse.json(req, { status: 201 });
  }),
  http.post(`${API}/hr/swap-requests/:id/respond`, async ({ params, request }) => {
    const r = mockSwapRequests.find((x) => x.id === Number(params.id));
    if (!r) return errRes(404, 'NOT_FOUND', 'Không tìm thấy yêu cầu đổi ca.');
    const { accept } = (await request.json()) as { accept: boolean };
    r.status = accept ? 'ACCEPTED' : 'REJECTED';
    return HttpResponse.json(r);
  }),
  http.post(`${API}/hr/swap-requests/:id/decide`, async ({ params, request }) => {
    const r = mockSwapRequests.find((x) => x.id === Number(params.id));
    if (!r) return errRes(404, 'NOT_FOUND', 'Không tìm thấy yêu cầu đổi ca.');
    const { approve } = (await request.json()) as { approve: boolean };
    r.status = approve ? 'APPROVED' : 'REJECTED';
    return HttpResponse.json(r);
  }),
  http.post(`${API}/hr/attendance/check-in`, ({ request }) => {
    const u = getUser(request);
    const uid = u?.id ?? 2;
    const existing = mockAttendances.find((a) => a.userId === uid && a.date === todayIso && a.checkOut === null);
    if (existing) return errRes(409, 'ALREADY_CHECKED_IN', 'Bạn đã chấm công vào ca hôm nay.');
    const att: T.Attendance = {
      id: genId(), userId: uid, date: todayIso, checkIn: new Date().toISOString(), checkOut: null, workedMinutes: 0, late: false,
    };
    mockAttendances.unshift(att);
    return HttpResponse.json(att, { status: 201 });
  }),
  http.post(`${API}/hr/attendance/check-out`, ({ request }) => {
    const u = getUser(request);
    const uid = u?.id ?? 2;
    const open = mockAttendances.find((a) => a.userId === uid && a.date === todayIso && a.checkOut === null);
    if (!open) return errRes(409, 'NOT_CHECKED_IN', 'Bạn chưa chấm công vào ca.');
    open.checkOut = new Date().toISOString();
    open.workedMinutes = Math.max(1, Math.round((Date.now() - Date.parse(open.checkIn)) / 60000));
    return HttpResponse.json(open);
  }),
  http.get(`${API}/hr/attendance`, ({ request }) => {
    const uid = new URL(request.url).searchParams.get('userId');
    const list = uid ? mockAttendances.filter((a) => a.userId === Number(uid)) : mockAttendances;
    return HttpResponse.json(list);
  }),
  http.get(`${API}/hr/payroll`, ({ request }) => {
    const month = new URL(request.url).searchParams.get('month') ?? currentMonth;
    return HttpResponse.json(mockPayrollLines.map((p) => ({ ...p, month })));
  }),
  http.post(`${API}/hr/payroll/:month/finalize`, ({ params }) => {
    const month = String(params.month);
    for (const p of mockPayrollLines) {
      p.month = month;
      p.finalized = true;
    }
    return HttpResponse.json(mockPayrollLines);
  }),
  http.get(`${API}/hr/payroll/mine`, ({ request }) => {
    const u = getUser(request);
    const month = new URL(request.url).searchParams.get('month') ?? currentMonth;
    const found = mockPayrollLines.find((p) => p.userId === (u?.id ?? 2)) ?? mockPayrollLines[0];
    return HttpResponse.json({ ...found, month });
  }),
];

export const handlers = [
  // System features
  http.get(`${API}/system/features`, () =>
    HttpResponse.json<T.SystemFeatures>({
      services: {
        gateway: 'UP', catalog: 'UP', order: 'UP', store: 'UP', payment: 'UP',
        report: 'UP', inventory: 'UP', marketing: 'UP', hr: 'UP', recommendation: 'UP',
      },
      features: {
        kds: true, payments: true, refunds: true, shifts: true, delivery: true,
        inventory: true, loyalty: true, vouchers: true, reviews: true, crm: true,
        reports: true, finance: true, audit: true, hr: true, groupOrder: true,
        quiz: true, reservations: true, multiBranch: true,
      },
      time: new Date().toISOString(),
    }),
  ),

  // Auth
  http.post(`${API}/auth/login`, async ({ request }) => {
    const b = (await request.json()) as { identifier: string; password: string };
    const u = mockUsers.find((x) => x.email === b.identifier || x.phone === b.identifier);
    if (!u || u.password !== b.password) return errRes(401, 'BAD_CREDENTIALS', 'Sai tài khoản hoặc mật khẩu.');
    if (!u.active) return errRes(403, 'ACCOUNT_DISABLED', 'Tài khoản đã bị khoá.');
    const token = `mock-token-${u.id}`;
    const user: T.AuthUser = { ...u, perms: rolePermsState[u.role] };
    sessions.set(token, { ...u, perms: user.perms });
    return HttpResponse.json<T.AuthResponse>({
      tokens: { accessToken: token, refreshToken: `mock-refresh-${u.id}`, expiresIn: 3600 },
      user,
    });
  }),

  http.post(`${API}/auth/register`, async ({ request }) => {
    const b = (await request.json()) as { fullName: string; email: string; phone: string; password: string };
    if (mockUsers.some((x) => x.email === b.email)) return errRes(409, 'EMAIL_TAKEN', 'Email này đã được đăng ký.');
    if (mockUsers.some((x) => x.phone === b.phone)) return errRes(409, 'PHONE_TAKEN', 'Số điện thoại này đã được đăng ký.');
    const u: MockUser = {
      id: genId(), fullName: b.fullName, email: b.email, phone: b.phone, password: b.password,
      role: 'CUSTOMER', perms: [], branchId: 1, tableId: null, sessionId: null,
      active: true, birthday: null, dietaryPrefs: [], tier: 'MEMBER', points: 0, createdAt: new Date().toISOString(),
    };
    mockUsers.push(u);
    savePersistedMockUsers();
    const token = `mock-token-${u.id}`;
    sessions.set(token, u);
    return HttpResponse.json<T.AuthResponse>({
      tokens: { accessToken: token, refreshToken: `mock-refresh-${u.id}`, expiresIn: 3600 },
      user: u,
    });
  }),

  http.post(`${API}/auth/guest`, async ({ request }) => {
    const b = (await request.json()) as { tableToken: string };
    const entry = Object.entries(mockTableTokens).find(([, tk]) => tk === b.tableToken);
    if (!entry) return errRes(404, 'TABLE_TOKEN_INVALID', 'Mã QR bàn không hợp lệ.');
    const tableId = Number(entry[0]);
    const table = mockTables.find((t) => t.id === tableId)!;
    const sessionId = table.sessionId ?? `sess-t${tableId}-${Date.now()}`;
    table.sessionId = sessionId;
    const guest: MockUser = {
      id: genId(), fullName: `Khách ${table.name}`, email: null, phone: null, password: '',
      role: 'GUEST', perms: [], branchId: 1, tableId, sessionId,
      active: true, birthday: null, dietaryPrefs: [], tier: null, points: null, createdAt: new Date().toISOString(),
    };
    const token = `mock-guest-${guest.id}`;
    sessions.set(token, guest);
    return HttpResponse.json<T.AuthResponse>({
      tokens: { accessToken: token, refreshToken: null, expiresIn: 14400 },
      user: guest,
    });
  }),

  http.post(`${API}/auth/refresh`, async ({ request }) => {
    const b = (await request.json()) as { refreshToken: string };
    const m = /^mock-refresh-(\d+)$/.exec(b.refreshToken ?? '');
    if (!m) return errRes(401, 'TOKEN_INVALID', 'Refresh token không hợp lệ.');
    const id = Number(m[1]);
    return HttpResponse.json<T.AuthTokens>({
      accessToken: `mock-token-${id}`,
      refreshToken: `mock-refresh-${id}`,
      expiresIn: 3600,
    });
  }),

  http.post(`${API}/auth/logout`, () => new HttpResponse(null, { status: 204 })),

  // Profile & Addresses
  http.get(`${API}/users/me`, ({ request }) => {
    const u = getUser(request);
    if (!u) return errRes(401, 'UNAUTHORIZED', 'Chưa đăng nhập.');
    return HttpResponse.json<T.UserProfile>({
      id: u.id, fullName: u.fullName, email: u.email, phone: u.phone,
      birthday: u.birthday, dietaryPrefs: u.dietaryPrefs, tier: u.tier, points: u.points,
    });
  }),

  http.put(`${API}/users/me`, async ({ request }) => {
    const u = getUser(request);
    if (!u) return errRes(401, 'UNAUTHORIZED', 'Chưa đăng nhập.');
    const b = (await request.json()) as { fullName: string; phone: string | null; birthday: string | null; dietaryPrefs: T.DietaryTag[] };
    const found = mockUsers.find((x) => x.id === u.id);
    if (found) Object.assign(found, b);
    return HttpResponse.json<T.UserProfile>({
      id: u.id, fullName: b.fullName, email: u.email, phone: b.phone,
      birthday: b.birthday, dietaryPrefs: b.dietaryPrefs, tier: u.tier, points: u.points,
    });
  }),

  http.put(`${API}/users/me/password`, () => new HttpResponse(null, { status: 204 })),

  http.get(`${API}/users/me/addresses`, ({ request }) => {
    const u = getUser(request);
    return HttpResponse.json(getUserAddresses(u?.id ?? 1));
  }),
  http.post(`${API}/users/me/addresses`, async ({ request }) => {
    const u = getUser(request);
    const list = getUserAddresses(u?.id ?? 1);
    const b = (await request.json()) as Omit<T.Address, 'id'>;
    const created: T.Address = { ...b, id: genId() };
    list.push(created);
    return HttpResponse.json(created, { status: 201 });
  }),
  http.put(`${API}/users/me/addresses/:id`, async ({ params, request }) => {
    const u = getUser(request);
    const list = getUserAddresses(u?.id ?? 1);
    const id = Number(params.id);
    const b = (await request.json()) as Omit<T.Address, 'id'>;
    const idx = list.findIndex((a) => a.id === id);
    if (idx < 0) return errRes(404, 'NOT_FOUND', 'Không tìm thấy địa chỉ.');
    list[idx] = { ...b, id };
    return HttpResponse.json(list[idx]);
  }),
  http.delete(`${API}/users/me/addresses/:id`, ({ params, request }) => {
    const u = getUser(request);
    const list = getUserAddresses(u?.id ?? 1);
    const idx = list.findIndex((a) => a.id === Number(params.id));
    if (idx >= 0) list.splice(idx, 1);
    return new HttpResponse(null, { status: 204 });
  }),
  http.put(`${API}/users/me/addresses/:id/default`, ({ params, request }) => {
    const u = getUser(request);
    const list = getUserAddresses(u?.id ?? 1);
    const id = Number(params.id);
    for (const a of list) a.isDefault = a.id === id;
    const target = list.find((a) => a.id === id);
    return target ? HttpResponse.json(target) : errRes(404, 'NOT_FOUND', 'Không tìm thấy.');
  }),

  http.get(`${API}/staff/customers/lookup`, ({ request }) => {
    const phone = new URL(request.url).searchParams.get('phone');
    const c = mockUsers.find((x) => x.role === 'CUSTOMER' && x.phone === phone);
    if (!c) return errRes(404, 'NOT_FOUND', 'Không tìm thấy khách hàng.');
    return HttpResponse.json<T.CustomerLookup>({ id: c.id, fullName: c.fullName, phone: c.phone!, tier: c.tier, points: c.points });
  }),

  // Catalog
  http.get(`${API}/categories`, ({ request }) => {
    const inc = new URL(request.url).searchParams.get('includeInactive') === 'true';
    return HttpResponse.json(inc ? mockCategories : mockCategories.filter((c) => c.active));
  }),
  http.post(`${API}/categories`, async ({ request }) => {
    const b = (await request.json()) as Partial<T.Category> & { name: string };
    const c: T.Category = { id: genId(), name: b.name, slug: b.name.toLowerCase().replace(/\s+/g, '-'), sortOrder: b.sortOrder ?? 1, active: b.active ?? true };
    mockCategories.push(c);
    return HttpResponse.json(c, { status: 201 });
  }),
  http.put(`${API}/categories/:id`, async ({ params, request }) => {
    const c = mockCategories.find((x) => x.id === Number(params.id));
    if (!c) return errRes(404, 'NOT_FOUND', 'Không tìm thấy danh mục.');
    Object.assign(c, await request.json());
    return HttpResponse.json(c);
  }),
  http.delete(`${API}/categories/:id`, ({ params }) => {
    const id = Number(params.id);
    if (mockProducts.some((p) => p.categoryId === id && p.active)) return errRes(409, 'CONFLICT', 'Danh mục còn món.');
    const idx = mockCategories.findIndex((c) => c.id === id);
    if (idx >= 0) mockCategories.splice(idx, 1);
    return new HttpResponse(null, { status: 204 });
  }),

  http.get(`${API}/products`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    let list = mockProducts.filter((p) => p.active);
    const catId = sp.get('categoryId');
    if (catId) list = list.filter((p) => p.categoryId === Number(catId));
    const q = sp.get('q')?.toLowerCase();
    if (q) list = list.filter((p) => p.name.toLowerCase().includes(q) || p.shortDescription.toLowerCase().includes(q));
    if (sp.get('availableOnly') === 'true') list = list.filter((p) => p.available);
    const tags = sp.get('tags')?.split(',').filter(Boolean) as T.DietaryTag[] | undefined;
    if (tags?.length) list = list.filter((p) => tags.every((t) => p.dietaryTags.includes(t)));
    const flavors = sp.get('flavors')?.split(',').filter(Boolean) as T.FlavorTag[] | undefined;
    if (flavors?.length) list = list.filter((p) => flavors.every((f) => p.flavorTags.includes(f)));

    const sort = sp.get('sort');
    list = [...list].sort((a, b) => {
      if (sort === 'price,asc') return a.basePrice - b.basePrice;
      if (sort === 'price,desc') return b.basePrice - a.basePrice;
      if (sort === 'name,asc') return a.name.localeCompare(b.name, 'vi');
      if (sort === 'rating,desc') return b.ratingAvg - a.ratingAvg;
      return Number(b.available) - Number(a.available);
    });

    const page = Number(sp.get('page') ?? 0);
    const size = Number(sp.get('size') ?? 20);
    const slice = list.slice(page * size, (page + 1) * size);
    return HttpResponse.json<T.Page<T.ProductSummary>>({
      content: slice, page, size, totalElements: list.length, totalPages: Math.max(1, Math.ceil(list.length / size)),
    });
  }),

  http.get(`${API}/products/:id`, ({ params }) => {
    syncProductGroups();
    const p = mockProducts.find((x) => x.id === Number(params.id));
    return p ? HttpResponse.json(p) : errRes(404, 'NOT_FOUND', 'Không tìm thấy món.');
  }),

  http.post(`${API}/products`, async ({ request }) => {
    const b = (await request.json()) as T.ProductInput;
    const p = {
      ...b, id: genId(), slug: b.slug ?? b.name.toLowerCase().replace(/\s+/g, '-'),
      available: true, unavailableReason: null, ratingAvg: 5, ratingCount: 0,
      optionGroups: mockOptionGroups.filter((g) => b.optionGroupIds.includes(g.id)),
    };
    mockProducts.push(p);
    return HttpResponse.json(p, { status: 201 });
  }),

  http.put(`${API}/products/:id`, async ({ params, request }) => {
    const p = mockProducts.find((x) => x.id === Number(params.id));
    if (!p) return errRes(404, 'NOT_FOUND', 'Không tìm thấy món.');
    const b = (await request.json()) as T.ProductInput;
    Object.assign(p, b, { optionGroups: mockOptionGroups.filter((g) => b.optionGroupIds.includes(g.id)) });
    return HttpResponse.json(p);
  }),

  http.delete(`${API}/products/:id`, ({ params }) => {
    const p = mockProducts.find((x) => x.id === Number(params.id));
    if (p) p.active = false;
    return new HttpResponse(null, { status: 204 });
  }),

  http.post(`${API}/products/:id/image`, async ({ params, request }) => {
    const p = mockProducts.find((x) => x.id === Number(params.id));
    let imageUrl = `https://images.unsplash.com/photo-1461023058943-07fcbe16d735?auto=format&fit=crop&w=600&q=80`;
    try {
      const fd = await request.formData();
      const file = fd.get('file');
      if (file instanceof File) {
        const buf = await file.arrayBuffer();
        const bytes = new Uint8Array(buf);
        let bin = '';
        for (let i = 0; i < bytes.length; i += 8192) {
          bin += String.fromCharCode(...bytes.subarray(i, i + 8192));
        }
        imageUrl = `data:${file.type || 'image/jpeg'};base64,${btoa(bin)}`;
      }
    } catch {
      // fallback to default imageUrl
    }
    if (p) p.imageUrl = imageUrl;
    return HttpResponse.json({ imageUrl });
  }),

  http.patch(`${API}/products/:id/availability`, async ({ params, request }) => {
    const p = mockProducts.find((x) => x.id === Number(params.id));
    if (!p) return errRes(404, 'NOT_FOUND', 'Không tìm thấy món.');
    const { available } = (await request.json()) as { available: boolean };
    p.available = available;
    p.unavailableReason = available ? null : 'MANUAL';
    return HttpResponse.json(p);
  }),

  http.get(`${API}/option-groups`, () => HttpResponse.json(mockOptionGroups)),
  http.post(`${API}/option-groups`, async ({ request }) => {
    const b = (await request.json()) as T.OptionGroupInput;
    const g: T.OptionGroup = {
      id: genId(), code: b.code, name: b.name, selectionType: b.selectionType,
      required: b.required, minSelect: b.minSelect, maxSelect: b.maxSelect,
      options: b.options.map((o) => ({ ...o, id: o.id ?? genId() })),
    };
    mockOptionGroups.push(g);
    return HttpResponse.json(g, { status: 201 });
  }),
  http.put(`${API}/option-groups/:id`, async ({ params, request }) => {
    const g = mockOptionGroups.find((x) => x.id === Number(params.id));
    if (!g) return errRes(404, 'NOT_FOUND', 'Không tìm thấy nhóm.');
    const b = (await request.json()) as T.OptionGroupInput;
    Object.assign(g, b, { options: b.options.map((o) => ({ ...o, id: o.id ?? genId() })) });
    syncProductGroups();
    return HttpResponse.json(g);
  }),
  http.delete(`${API}/option-groups/:id`, ({ params }) => {
    const id = Number(params.id);
    if (mockProducts.some((p) => p.optionGroupIds.includes(id))) return errRes(409, 'CONFLICT', 'Nhóm đang được gắn vào món.');
    const idx = mockOptionGroups.findIndex((g) => g.id === id);
    if (idx >= 0) mockOptionGroups.splice(idx, 1);
    return new HttpResponse(null, { status: 204 });
  }),
  http.patch(`${API}/options/:id/availability`, async ({ params, request }) => {
    const id = Number(params.id);
    const { available } = (await request.json()) as { available: boolean };
    for (const g of mockOptionGroups) {
      const o = g.options.find((x) => x.id === id);
      if (o) {
        o.available = available;
        return HttpResponse.json(o);
      }
    }
    return errRes(404, 'NOT_FOUND', 'Không tìm thấy tuỳ chọn.');
  }),

  http.get(`${API}/recommendations/popular`, ({ request }) => {
    const limit = Number(new URL(request.url).searchParams.get('limit') ?? 8);
    return HttpResponse.json(mockProducts.filter((p) => p.active).slice(0, limit));
  }),

  http.get(`${API}/recommendations/similar/:id`, ({ params, request }) => {
    const id = Number(params.id);
    const limit = Number(new URL(request.url).searchParams.get('limit') ?? 4);
    const current = mockProducts.find((p) => p.id === id);
    const sameCat = mockProducts.filter((p) => p.active && p.id !== id && (!current || p.categoryId === current.categoryId));
    const others = mockProducts.filter((p) => p.active && p.id !== id && current && p.categoryId !== current.categoryId);
    return HttpResponse.json([...sameCat, ...others].slice(0, limit));
  }),

  // Cart
  http.get(`${API}/cart`, () => HttpResponse.json(cartSummary())),
  http.post(`${API}/cart/items`, async ({ request }) => {
    const b = (await request.json()) as T.CartLineInput;
    const p = mockProducts.find((x) => x.id === b.productId);
    if (!p || !p.available) return errRes(409, 'PRODUCT_UNAVAILABLE', 'Món đã hết hàng.');
    const chosen = buildChosen(p, b.selections);
    const unitPrice = p.basePrice + chosen.reduce((s, c) => s + c.extraPrice, 0);
    const key = `${p.id}-${chosen.map((c) => c.optionId).sort().join('_')}-${b.note ?? ''}`;
    const existing = cartLines.find((l) => l.itemKey === key);
    if (existing) {
      existing.quantity += b.quantity;
    } else {
      cartLines.push({
        itemKey: key, productId: p.id, productName: p.name, imageUrl: p.imageUrl,
        chosen, quantity: b.quantity, unitPrice, lineTotal: unitPrice * b.quantity,
        note: b.note, available: true, issue: null,
      });
    }
    return HttpResponse.json(cartSummary());
  }),
  http.put(`${API}/cart/items/:key`, async ({ params, request }) => {
    const key = String(params.key);
    const b = (await request.json()) as { quantity: number; selections: T.OptionSelection[]; note: string | null };
    const idx = cartLines.findIndex((l) => l.itemKey === key);
    if (idx < 0) return errRes(404, 'NOT_FOUND', 'Không tìm thấy món trong giỏ.');
    if (b.quantity <= 0) {
      cartLines.splice(idx, 1);
    } else {
      const line = cartLines[idx];
      const p = mockProducts.find((x) => x.id === line.productId)!;
      const chosen = buildChosen(p, b.selections);
      const unitPrice = p.basePrice + chosen.reduce((s, c) => s + c.extraPrice, 0);
      cartLines[idx] = { ...line, quantity: b.quantity, chosen, unitPrice, lineTotal: unitPrice * b.quantity, note: b.note };
    }
    return HttpResponse.json(cartSummary());
  }),
  http.delete(`${API}/cart/items/:key`, ({ params }) => {
    cartLines = cartLines.filter((l) => l.itemKey !== String(params.key));
    return HttpResponse.json(cartSummary());
  }),
  http.delete(`${API}/cart`, () => {
    cartLines = [];
    return HttpResponse.json(cartSummary());
  }),

  // Orders (Customer)
  http.post(`${API}/orders/quote`, async ({ request }) => {
    const b = (await request.json()) as T.CreateOrderRequest;
    const c = cartSummary();
    const problems: { code: T.ErrorCode; message: string }[] = [];
    if (c.items.length === 0) problems.push({ code: 'CART_EMPTY', message: 'Giỏ hàng đang trống.' });
    if (b.channel === 'QR_TABLE' && !b.tableToken) problems.push({ code: 'TABLE_TOKEN_INVALID', message: 'Thiếu mã QR bàn.' });
    if (b.channel === 'PICKUP' && !b.pickupSlotStart) problems.push({ code: 'SLOT_INVALID', message: 'Chưa chọn khung giờ nhận.' });
    return HttpResponse.json<T.PriceQuote>({
      subtotal: c.subtotal, voucherDiscount: 0, pointsDiscount: 0, deliveryFee: 0,
      total: c.subtotal, pointsToEarn: Math.floor(c.subtotal / 10000), voucher: null, problems,
    });
  }),

  http.post(`${API}/orders`, async ({ request }) => {
    const idemKey = request.headers.get('Idempotency-Key');
    if (!idemKey) return errRes(400, 'VALIDATION_FAILED', 'Thiếu Idempotency-Key.');
    const raw = await request.text();
    if (idempotencyCache.has(idemKey)) {
      const cached = idempotencyCache.get(idemKey)!;
      if (cached.body !== raw) return errRes(422, 'IDEMPOTENCY_KEY_REUSED', 'Trùng khoá nhưng khác nội dung.');
      return HttpResponse.json(cached.data as T.Order, { status: cached.status, headers: { 'Idempotent-Replay': 'true' } });
    }
    const b = JSON.parse(raw) as T.CreateOrderRequest;
    const c = cartSummary();
    if (c.items.length === 0) return errRes(422, 'CART_EMPTY', 'Giỏ hàng trống.');
    const u = getUser(request);
    let table: T.DiningTable | undefined;
    if (b.channel === 'QR_TABLE' && b.tableToken) {
      const entry = Object.entries(mockTableTokens).find(([, tk]) => tk === b.tableToken);
      if (entry) table = mockTables.find((t) => t.id === Number(entry[0]));
    }
    const id = genId();
    const order: T.Order = {
      id, code: `MC-261218-${String(id).padStart(4, '0')}`, branchId: 1,
      channel: b.channel, serviceType: b.serviceType ?? (b.channel === 'QR_TABLE' ? 'DINE_IN' : 'TAKE_AWAY'),
      status: 'PENDING', paymentStatus: 'UNPAID', paymentMethod: null,
      customerId: u?.id ?? null, customerName: u?.fullName ?? 'Khách lẻ', customerPhone: u?.phone ?? null,
      tableId: table?.id ?? null, tableName: table?.name ?? null,
      pickupAt: b.pickupSlotStart, delivery: null,
      items: c.items.map((l) => ({
        id: genId(), productId: l.productId, productName: l.productName, quantity: l.quantity,
        unitPrice: l.unitPrice, lineTotal: l.lineTotal, chosen: l.chosen, note: l.note, prepStatus: 'QUEUED',
      })),
      subtotal: c.subtotal, voucherCode: null, voucherDiscount: 0, pointsUsed: 0, pointsDiscount: 0, deliveryFee: 0, total: c.subtotal, refundedTotal: 0,
      note: b.note, etaMinutes: null, reason: null, createdBy: null,
      createdAt: new Date().toISOString(), confirmedAt: null, readyAt: null, completedAt: null, updatedAt: new Date().toISOString(),
    };
    mockOrders.unshift(order);
    if (table) {
      table.status = 'OCCUPIED';
      table.openOrderIds.push(order.id);
      table.amountDue += order.total;
    }
    cartLines = [];
    idempotencyCache.set(idemKey, { body: raw, status: 201, data: order });
    return HttpResponse.json(order, { status: 201 });
  }),

  http.get(`${API}/orders/me`, ({ request }) => {
    const u = getUser(request);
    const sp = new URL(request.url).searchParams;
    const st = sp.get('status');
    let list = mockOrders.filter((o) => {
      if (!u) return true;
      if (u.role === 'GUEST') return o.tableId === u.tableId;
      return o.customerId === u.id;
    });
    if (st) list = list.filter((o) => o.status === st);
    return HttpResponse.json<T.Page<T.OrderSummary>>({
      content: list.map(toOrderSummary), page: 0, size: 20, totalElements: list.length, totalPages: Math.max(1, Math.ceil(list.length / 20)),
    });
  }),

  http.get(`${API}/orders/:id`, ({ params }) => {
    const o = mockOrders.find((x) => x.id === Number(params.id));
    return o ? HttpResponse.json(o) : errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn hàng.');
  }),

  http.post(`${API}/orders/:id/cancel`, async ({ params, request }) => {
    const o = mockOrders.find((x) => x.id === Number(params.id));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    if (o.status !== 'PENDING') return errRes(409, 'INVALID_STATUS_TRANSITION', 'Chỉ có thể huỷ đơn khi còn PENDING.');
    const { reason } = (await request.json()) as { reason: string };
    o.status = 'CANCELLED';
    o.reason = reason;
    o.updatedAt = new Date().toISOString();
    return HttpResponse.json(o);
  }),

  http.post(`${API}/orders/:id/cancel-request`, () => new HttpResponse(null, { status: 202 })),

  http.post(`${API}/orders/:id/reorder`, ({ params }) => {
    const o = mockOrders.find((x) => x.id === Number(params.id));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    const skipped: T.ReorderResult['skipped'] = [];
    for (const it of o.items) {
      const p = mockProducts.find((x) => x.id === it.productId);
      if (!p || !p.available) {
        skipped.push({ productId: it.productId, productName: it.productName, reason: 'PRODUCT_UNAVAILABLE' });
        continue;
      }
      cartLines.push({
        itemKey: `${p.id}-re-${genId()}`, productId: p.id, productName: p.name, imageUrl: p.imageUrl,
        chosen: it.chosen, quantity: it.quantity, unitPrice: it.unitPrice, lineTotal: it.lineTotal,
        note: it.note, available: true, issue: null,
      });
    }
    return HttpResponse.json<T.ReorderResult>({ cart: cartSummary(), skipped });
  }),

  // Staff orders & POS & KDS
  http.get(`${API}/staff/orders`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    let list = [...mockOrders];
    const st = sp.get('status');
    const ch = sp.get('channel');
    const ps = sp.get('paymentStatus');
    const q = sp.get('q')?.toLowerCase();
    if (st) list = list.filter((o) => o.status === st);
    if (ch) list = list.filter((o) => o.channel === ch);
    if (ps) list = list.filter((o) => o.paymentStatus === ps);
    if (q) list = list.filter((o) => o.code.toLowerCase().includes(q) || o.customerName.toLowerCase().includes(q));
    return HttpResponse.json<T.Page<T.OrderSummary>>({
      content: list.map(toOrderSummary), page: 0, size: 20, totalElements: list.length, totalPages: 1,
    });
  }),

  http.get(`${API}/staff/orders/inbox`, () => {
    const pending = mockOrders
      .filter((o) => o.status === 'PENDING')
      .sort((a, b) => new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime());
    return HttpResponse.json(pending);
  }),

  http.post(`${API}/staff/orders`, async ({ request }) => {
    const b = (await request.json()) as T.CreateOrderRequest;
    const u = getUser(request);
    const table = b.tableId ? mockTables.find((t) => t.id === b.tableId) : undefined;
    const items: T.OrderItem[] = (b.items ?? []).map((l) => {
      const p = mockProducts.find((x) => x.id === l.productId)!;
      const chosen = buildChosen(p, l.selections);
      const unitPrice = p.basePrice + chosen.reduce((s, c) => s + c.extraPrice, 0);
      return {
        id: genId(), productId: p.id, productName: p.name, quantity: l.quantity,
        unitPrice, lineTotal: unitPrice * l.quantity, chosen, note: l.note, prepStatus: 'QUEUED',
      };
    });
    const subtotal = items.reduce((s, i) => s + i.lineTotal, 0);
    const id = genId();
    const order: T.Order = {
      id, code: `MC-261218-${String(id).padStart(4, '0')}`, branchId: 1,
      channel: 'POS', serviceType: b.serviceType ?? 'TAKE_AWAY',
      status: 'CONFIRMED', paymentStatus: 'UNPAID', paymentMethod: null,
      customerId: null, customerName: b.customerName ?? 'Khách tại quầy', customerPhone: b.customerPhone,
      tableId: table?.id ?? null, tableName: table?.name ?? null,
      pickupAt: null, delivery: null, items,
      subtotal, voucherCode: null, voucherDiscount: 0, pointsUsed: 0, pointsDiscount: 0, deliveryFee: 0, total: subtotal, refundedTotal: 0,
      note: b.note, etaMinutes: 8, reason: null, createdBy: u ? { id: u.id, name: u.fullName } : null,
      createdAt: new Date().toISOString(), confirmedAt: new Date().toISOString(), readyAt: null, completedAt: null, updatedAt: new Date().toISOString(),
    };
    mockOrders.unshift(order);
    if (table) {
      table.status = 'OCCUPIED';
      table.openOrderIds.push(order.id);
      table.amountDue += order.total;
    }
    return HttpResponse.json(order, { status: 201 });
  }),

  http.post(`${API}/staff/orders/:id/items`, async ({ params, request }) => {
    const o = mockOrders.find((x) => x.id === Number(params.id));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    if (o.paymentStatus === 'PAID') return errRes(409, 'ORDER_ALREADY_PAID', 'Đơn đã thanh toán.');
    const { items } = (await request.json()) as { items: T.CartLineInput[] };
    for (const l of items) {
      const p = mockProducts.find((x) => x.id === l.productId)!;
      const chosen = buildChosen(p, l.selections);
      const unitPrice = p.basePrice + chosen.reduce((s, c) => s + c.extraPrice, 0);
      o.items.push({
        id: genId(), productId: p.id, productName: p.name, quantity: l.quantity,
        unitPrice, lineTotal: unitPrice * l.quantity, chosen, note: l.note, prepStatus: 'QUEUED',
      });
    }
    recalcOrder(o);
    return HttpResponse.json(o);
  }),

  http.delete(`${API}/staff/orders/:id/items/:itemId`, ({ params }) => {
    const o = mockOrders.find((x) => x.id === Number(params.id));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    const it = o.items.find((x) => x.id === Number(params.itemId));
    if (!it) return errRes(404, 'NOT_FOUND', 'Không tìm thấy món.');
    if (it.prepStatus !== 'QUEUED') return errRes(409, 'ITEM_NOT_VOIDABLE', 'Món đã pha, không thể bỏ.');
    o.items = o.items.filter((x) => x.id !== it.id);
    recalcOrder(o);
    return HttpResponse.json(o);
  }),

  http.post(`${API}/staff/orders/:id/confirm`, async ({ params, request }) => {
    const o = mockOrders.find((x) => x.id === Number(params.id));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    const { etaMinutes } = (await request.json()) as { etaMinutes: number | null };
    o.status = 'CONFIRMED';
    o.etaMinutes = etaMinutes;
    o.confirmedAt = new Date().toISOString();
    o.updatedAt = new Date().toISOString();
    return HttpResponse.json(o);
  }),

  http.post(`${API}/staff/orders/:id/reject`, async ({ params, request }) => {
    const o = mockOrders.find((x) => x.id === Number(params.id));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    const { reason } = (await request.json()) as { reason: string };
    o.status = 'REJECTED';
    o.reason = reason;
    o.updatedAt = new Date().toISOString();
    return HttpResponse.json(o);
  }),

  http.post(`${API}/staff/orders/:id/cancel`, async ({ params, request }) => {
    const o = mockOrders.find((x) => x.id === Number(params.id));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    const u = getUser(request);
    const { reason, approvalCode } = (await request.json()) as { reason: string; approvalCode: string | null };
    if (o.paymentStatus === 'PAID' && !u?.perms.includes('REFUND_EXECUTE')) {
      if (!approvalCode) return errRes(403, 'APPROVAL_REQUIRED', 'Cần mã xác nhận quản lý.');
      const found = mockApprovals.find((a) => a.code === approvalCode && a.orderId === o.id);
      if (!found) return errRes(403, 'APPROVAL_INVALID', 'Mã xác nhận không đúng hoặc đã hết hạn.');
    }
    o.status = 'CANCELLED';
    o.reason = reason;
    if (o.paymentStatus === 'PAID') {
      o.paymentStatus = 'REFUNDED';
      o.refundedTotal = o.total;
    }
    o.updatedAt = new Date().toISOString();
    return HttpResponse.json(o);
  }),

  http.post(`${API}/staff/orders/:id/status`, async ({ params, request }) => {
    const o = mockOrders.find((x) => x.id === Number(params.id));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    const { to } = (await request.json()) as { to: 'DELIVERING' | 'COMPLETED' };
    if (to === 'COMPLETED' && o.paymentStatus !== 'PAID') return errRes(409, 'ORDER_NOT_PAID', 'Đơn chưa thanh toán.');
    o.status = to;
    if (to === 'COMPLETED') o.completedAt = new Date().toISOString();
    o.updatedAt = new Date().toISOString();
    return HttpResponse.json(o);
  }),

  http.get(`${API}/staff/orders/:id/labels`, ({ params }) => {
    const o = mockOrders.find((x) => x.id === Number(params.id));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    const totalCups = o.items.reduce((s, i) => s + i.quantity, 0);
    const labels: T.CupLabel[] = [];
    let seq = 0;
    for (const it of o.items) {
      for (let i = 0; i < it.quantity; i++) {
        seq++;
        labels.push({
          orderCode: o.code,
          sequence: `${seq}/${totalCups}`,
          productName: it.productName,
          options: it.chosen.map((c) => c.optionName),
          note: it.note ?? o.note,
          label: o.tableName ?? `Mang đi · ${o.customerName}`,
          printedAt: new Date().toISOString(),
        });
      }
    }
    return HttpResponse.json(labels);
  }),

  // KDS
  http.get(`${API}/kds/tickets`, () => {
    const active = mockOrders.filter((o) => o.status === 'CONFIRMED' || o.status === 'PREPARING');
    return HttpResponse.json(active.map(toKdsTicket));
  }),

  http.post(`${API}/kds/items/:itemId/status`, async ({ params, request }) => {
    const itemId = Number(params.itemId);
    const { to } = (await request.json()) as { to: T.PrepStatus };
    const o = mockOrders.find((ord) => ord.items.some((i) => i.id === itemId));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy món.');
    const it = o.items.find((i) => i.id === itemId)!;
    it.prepStatus = to;
    if (o.items.every((i) => i.prepStatus === 'DONE')) {
      o.status = 'READY';
      o.readyAt = new Date().toISOString();
    } else if (o.items.some((i) => i.prepStatus === 'MAKING' || i.prepStatus === 'DONE')) {
      o.status = 'PREPARING';
    } else {
      o.status = 'CONFIRMED';
    }
    o.updatedAt = new Date().toISOString();
    return HttpResponse.json(toKdsTicket(o));
  }),

  http.post(`${API}/kds/orders/:orderId/bump`, ({ params }) => {
    const o = mockOrders.find((x) => x.id === Number(params.orderId));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    for (const it of o.items) it.prepStatus = 'DONE';
    o.status = 'READY';
    o.readyAt = new Date().toISOString();
    o.updatedAt = new Date().toISOString();
    return HttpResponse.json(toKdsTicket(o));
  }),

  // Store & Tables
  http.get(`${API}/store/branches/:id`, () => HttpResponse.json(mockBranch)),
  http.put(`${API}/store/branches/:id`, async ({ request }) => {
    Object.assign(mockBranch, await request.json());
    return HttpResponse.json(mockBranch);
  }),

  http.get(`${API}/store/pickup-slots`, () => {
    const now = Date.now();
    const slots: T.PickupSlot[] = Array.from({ length: 6 }, (_, i) => {
      const start = new Date(now + (15 + i * 15) * 60000);
      const end = new Date(start.getTime() + 15 * 60000);
      return { start: start.toISOString(), end: end.toISOString(), remaining: 5 - (i % 3), available: true };
    });
    return HttpResponse.json(slots);
  }),

  http.get(`${API}/store/tables/by-token/:qrToken`, ({ params }) => {
    const entry = Object.entries(mockTableTokens).find(([, tk]) => tk === String(params.qrToken));
    if (!entry) return errRes(404, 'TABLE_TOKEN_INVALID', 'Mã QR bàn không hợp lệ.');
    const t = mockTables.find((x) => x.id === Number(entry[0]))!;
    return HttpResponse.json<T.TableLanding>({
      table: { id: t.id, name: t.name, zone: t.zone },
      branch: { id: mockBranch.id, name: mockBranch.name, isOpenNow: mockBranch.isOpenNow },
    });
  }),

  http.get(`${API}/store/tables`, () => HttpResponse.json(mockTables)),
  http.post(`${API}/store/tables`, async ({ request }) => {
    const b = (await request.json()) as { name: string; zone: string; seats: number; x: number; y: number };
    const id = genId();
    const t: T.DiningTable = {
      id, ...b, status: 'EMPTY', mergedIntoId: null, mergedWithIds: [],
      sessionId: null, openOrderIds: [], amountDue: 0, openedAt: null,
    };
    mockTables.push(t);
    mockTableTokens[id] = `qr-ban-${id}-moc`;
    return HttpResponse.json(t, { status: 201 });
  }),
  http.put(`${API}/store/tables/:id`, async ({ params, request }) => {
    const t = mockTables.find((x) => x.id === Number(params.id));
    if (!t) return errRes(404, 'NOT_FOUND', 'Không tìm thấy bàn.');
    Object.assign(t, await request.json());
    return HttpResponse.json(t);
  }),
  http.delete(`${API}/store/tables/:id`, ({ params }) => {
    const idx = mockTables.findIndex((x) => x.id === Number(params.id));
    if (idx < 0) return errRes(404, 'NOT_FOUND', 'Không tìm thấy bàn.');
    if (mockTables[idx].status !== 'EMPTY') return errRes(409, 'TABLE_HAS_OPEN_ORDERS', 'Chỉ xoá được bàn trống.');
    mockTables.splice(idx, 1);
    return new HttpResponse(null, { status: 204 });
  }),

  http.get(`${API}/store/tables/:id/qr`, ({ params }) => {
    const id = Number(params.id);
    const qrToken = mockTableTokens[id] ?? `qr-ban-${id}-moc`;
    mockTableTokens[id] = qrToken;
    return HttpResponse.json<T.TableQr>({ tableId: id, qrToken, url: `/t/${qrToken}` });
  }),
  http.post(`${API}/store/tables/:id/qr/rotate`, ({ params }) => {
    const id = Number(params.id);
    const qrToken = `qr-ban-${id}-${Math.random().toString(36).slice(2, 8)}`;
    mockTableTokens[id] = qrToken;
    return HttpResponse.json<T.TableQr>({ tableId: id, qrToken, url: `/t/${qrToken}` });
  }),

  http.post(`${API}/store/tables/:id/seat`, ({ params }) => {
    const t = mockTables.find((x) => x.id === Number(params.id));
    if (!t) return errRes(404, 'NOT_FOUND', 'Không tìm thấy bàn.');
    t.status = 'OCCUPIED';
    t.openedAt = new Date().toISOString();
    t.sessionId = `sess-t${t.id}-${Date.now()}`;
    return HttpResponse.json(t);
  }),
  http.post(`${API}/store/tables/:id/request-bill`, ({ params }) => {
    const t = mockTables.find((x) => x.id === Number(params.id));
    if (!t) return errRes(404, 'NOT_FOUND', 'Không tìm thấy bàn.');
    t.status = 'AWAITING_PAYMENT';
    return HttpResponse.json(t);
  }),
  http.post(`${API}/store/tables/:id/release`, ({ params }) => {
    const t = mockTables.find((x) => x.id === Number(params.id));
    if (!t) return errRes(404, 'NOT_FOUND', 'Không tìm thấy bàn.');
    if (t.amountDue > 0) return errRes(409, 'TABLE_HAS_OPEN_ORDERS', 'Bàn còn đơn chưa thanh toán.');
    t.status = 'EMPTY';
    t.sessionId = null;
    t.openOrderIds = [];
    t.openedAt = null;
    for (const subId of t.mergedWithIds) {
      const sub = mockTables.find((x) => x.id === subId);
      if (sub) { sub.status = 'EMPTY'; sub.mergedIntoId = null; }
    }
    t.mergedWithIds = [];
    return HttpResponse.json(t);
  }),
  http.post(`${API}/store/tables/:id/move`, async ({ params, request }) => {
    const src = mockTables.find((x) => x.id === Number(params.id));
    const { toTableId } = (await request.json()) as { toTableId: number };
    const dst = mockTables.find((x) => x.id === toTableId);
    if (!src || !dst) return errRes(404, 'NOT_FOUND', 'Không tìm thấy bàn.');
    if (dst.status !== 'EMPTY') return errRes(409, 'TABLE_BUSY', 'Bàn đích đang có khách.');
    dst.status = src.status;
    dst.sessionId = src.sessionId;
    dst.openOrderIds = [...src.openOrderIds];
    dst.amountDue = src.amountDue;
    dst.openedAt = src.openedAt;
    src.status = 'EMPTY';
    src.sessionId = null;
    src.openOrderIds = [];
    src.amountDue = 0;
    src.openedAt = null;
    return HttpResponse.json(dst);
  }),
  http.post(`${API}/store/tables/:id/merge`, async ({ params, request }) => {
    const main = mockTables.find((x) => x.id === Number(params.id));
    const { withTableIds } = (await request.json()) as { withTableIds: number[] };
    if (!main) return errRes(404, 'NOT_FOUND', 'Không tìm thấy bàn.');
    for (const sid of withTableIds) {
      const sub = mockTables.find((x) => x.id === sid);
      if (sub) {
        sub.mergedIntoId = main.id;
        sub.status = main.status === 'EMPTY' ? 'OCCUPIED' : main.status;
        if (!main.mergedWithIds.includes(sid)) main.mergedWithIds.push(sid);
      }
    }
    return HttpResponse.json(main);
  }),
  http.post(`${API}/store/tables/:id/unmerge`, ({ params }) => {
    const id = Number(params.id);
    const affected: T.DiningTable[] = [];
    for (const t of mockTables) {
      if (t.id === id) { t.mergedWithIds = []; t.mergedIntoId = null; affected.push(t); }
      else if (t.mergedIntoId === id) { t.mergedIntoId = null; affected.push(t); }
    }
    return HttpResponse.json(affected);
  }),

  // Payments
  http.post(`${API}/payments/orders/:orderId/pay`, async ({ params, request }) => {
    const o = mockOrders.find((x) => x.id === Number(params.orderId));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    const b = (await request.json()) as T.PayRequest;
    if (b.method === 'CASH' && (b.tendered ?? 0) < o.total) return errRes(422, 'TENDERED_TOO_LOW', 'Tiền khách đưa chưa đủ.');
    o.paymentStatus = 'PAID';
    o.paymentMethod = b.method;
    if (o.tableId) {
      const tbl = mockTables.find((t) => t.id === o.tableId);
      if (tbl) tbl.amountDue = Math.max(0, tbl.amountDue - o.total);
    }
    const pay: T.Payment = {
      id: genId(), orderId: o.id, billId: b.billId, method: b.method, amount: o.total,
      tendered: b.tendered, change: b.tendered !== null ? b.tendered - o.total : null,
      status: 'SUCCEEDED', reference: b.reference, paidAt: new Date().toISOString(),
      cashierId: 4, shiftId: null, invoiceNumber: `HD-261218-${String(o.id).padStart(4, '0')}`,
    };
    mockPayments.push(pay);
    return HttpResponse.json(pay);
  }),

  http.get(`${API}/payments/orders/:orderId/vietqr`, ({ params }) => {
    const o = mockOrders.find((x) => x.id === Number(params.orderId));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    return HttpResponse.json<T.VietQrPayload>({
      orderId: o.id, amount: o.total, transferContent: o.code,
      bank: mockBranch.vietQr!,
      qrString: `00020101021238570010A00000072701270006970436011300710012345670208QRIBFTTA53037045405${o.total}5802VN62180814${o.code}630429B1`,
    });
  }),

  http.post(`${API}/payments/orders/:orderId/vietqr/confirm`, async ({ params, request }) => {
    const o = mockOrders.find((x) => x.id === Number(params.orderId));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    const { reference } = (await request.json()) as { reference: string };
    o.paymentStatus = 'PAID';
    o.paymentMethod = 'VIETQR';
    if (o.tableId) {
      const tbl = mockTables.find((t) => t.id === o.tableId);
      if (tbl) tbl.amountDue = Math.max(0, tbl.amountDue - o.total);
    }
    const pay: T.Payment = {
      id: genId(), orderId: o.id, billId: null, method: 'VIETQR', amount: o.total,
      tendered: null, change: null, status: 'SUCCEEDED', reference, paidAt: new Date().toISOString(),
      cashierId: 4, shiftId: null, invoiceNumber: `HD-261218-${String(o.id).padStart(4, '0')}`,
    };
    mockPayments.push(pay);
    return HttpResponse.json(pay);
  }),

  http.post(`${API}/payments/mock/vietqr/:orderId/simulate`, ({ params }) => {
    const o = mockOrders.find((x) => x.id === Number(params.orderId));
    if (!o) return errRes(404, 'NOT_FOUND', 'Không tìm thấy đơn.');
    o.paymentStatus = 'PAID';
    o.paymentMethod = 'VIETQR';
    if (o.tableId) {
      const tbl = mockTables.find((t) => t.id === o.tableId);
      if (tbl) tbl.amountDue = Math.max(0, tbl.amountDue - o.total);
    }
    const pay: T.Payment = {
      id: genId(), orderId: o.id, billId: null, method: 'VIETQR', amount: o.total,
      tendered: null, change: null, status: 'SUCCEEDED', reference: 'MOCK-SIM', paidAt: new Date().toISOString(),
      cashierId: null, shiftId: null, invoiceNumber: `HD-261218-${String(o.id).padStart(4, '0')}`,
    };
    mockPayments.push(pay);
    return HttpResponse.json(pay);
  }),

  http.get(`${API}/payments/orders/:orderId/invoice`, ({ params }) => {
    const o = mockOrders.find((x) => x.id === Number(params.orderId));
    if (!o || o.paymentStatus !== 'PAID') return errRes(409, 'ORDER_NOT_PAID', 'Đơn chưa thanh toán.');
    const pay = mockPayments.find((p) => p.orderId === o.id);
    return HttpResponse.json<T.Invoice>({
      number: pay?.invoiceNumber ?? `HD-261218-${String(o.id).padStart(4, '0')}`,
      orderId: o.id, orderCode: o.code, issuedAt: pay?.paidAt ?? new Date().toISOString(),
      cashierName: 'Phạm Thu Ngân', branchName: mockBranch.name, branchAddress: mockBranch.address, branchPhone: mockBranch.phone,
      lines: o.items.map((i) => ({ name: i.productName, options: i.chosen.map((c) => c.optionName), quantity: i.quantity, unitPrice: i.unitPrice, lineTotal: i.lineTotal })),
      subtotal: o.subtotal, voucherDiscount: o.voucherDiscount, pointsDiscount: o.pointsDiscount, deliveryFee: o.deliveryFee, total: o.total,
      paymentMethod: o.paymentMethod ?? 'CASH', tendered: pay?.tendered ?? null, change: pay?.change ?? null,
      footer: 'Cảm ơn quý khách đã ghé Mộc Coffee!',
    });
  }),

  // Admin
  http.get(`${API}/admin/staff`, () =>
    HttpResponse.json<T.StaffAccount[]>(
      mockUsers
        .filter((u) => u.role !== 'CUSTOMER' && u.role !== 'GUEST')
        .map((u) => ({ id: u.id, fullName: u.fullName, email: u.email!, phone: u.phone, role: u.role, active: u.active, hourlyRate: null, createdAt: u.createdAt })),
    ),
  ),
  http.post(`${API}/admin/staff`, async ({ request }) => {
    const b = (await request.json()) as { fullName: string; email: string; phone: string | null; role: T.Role; password: string };
    const u: MockUser = {
      id: genId(), fullName: b.fullName, email: b.email, phone: b.phone, role: b.role,
      perms: rolePermsState[b.role], branchId: 1, tableId: null, sessionId: null,
      password: b.password, active: true, birthday: null, dietaryPrefs: [], tier: null, points: null, createdAt: new Date().toISOString(),
    };
    mockUsers.push(u);
    return HttpResponse.json<T.StaffAccount>({ id: u.id, fullName: u.fullName, email: u.email!, phone: u.phone, role: u.role, active: u.active, hourlyRate: null, createdAt: u.createdAt }, { status: 201 });
  }),
  http.put(`${API}/admin/staff/:id`, async ({ params, request }) => {
    const u = mockUsers.find((x) => x.id === Number(params.id));
    if (!u) return errRes(404, 'NOT_FOUND', 'Không tìm thấy nhân viên.');
    const b = (await request.json()) as Partial<MockUser>;
    Object.assign(u, b);
    if (b.role) u.perms = rolePermsState[b.role];
    return HttpResponse.json<T.StaffAccount>({ id: u.id, fullName: u.fullName, email: u.email!, phone: u.phone, role: u.role, active: u.active, hourlyRate: null, createdAt: u.createdAt });
  }),

  http.get(`${API}/admin/permissions`, () => HttpResponse.json(ALL_PERMISSIONS)),
  http.get(`${API}/admin/roles`, () =>
    HttpResponse.json<T.RolePermissions[]>(
      (['WAITER', 'BARISTA', 'CASHIER', 'SHIFT_MANAGER', 'OWNER'] as T.Role[]).map((role) => ({ role, permissions: rolePermsState[role] })),
    ),
  ),
  http.put(`${API}/admin/roles/:role/permissions`, async ({ params, request }) => {
    const role = String(params.role) as T.Role;
    if (role === 'OWNER' || role === 'GUEST' || role === 'CUSTOMER') {
      return errRes(403, 'PERMISSION_DENIED', 'Không thể sửa quyền vai trò này.');
    }
    const { permissions } = (await request.json()) as { permissions: T.Permission[] };
    rolePermsState[role] = permissions;
    return HttpResponse.json<T.RolePermissions>({ role, permissions });
  }),

  http.post(`${API}/approvals`, async ({ request }) => {
    const { purpose, orderId } = (await request.json()) as { purpose: T.ApprovalPurpose; orderId: number };
    const code: T.ApprovalCode = {
      code: String(Math.floor(100000 + Math.random() * 900000)),
      purpose,
      orderId,
      expiresAt: new Date(Date.now() + 5 * 60000).toISOString(),
    };
    mockApprovals.push(code);
    return HttpResponse.json(code, { status: 201 });
  }),

  // Reports
  http.get(`${API}/reports/overview`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    const to = sp.get('to') ?? new Date(Date.now() + 7 * 3600_000).toISOString().slice(0, 10);
    const from = sp.get('from') ?? to;
    return HttpResponse.json<T.ReportOverview>({
      from,
      to,
      revenue: 1234000,
      orderCount: 24,
      avgOrderValue: 51417,
      discountTotal: 45000,
      refundTotal: 29000,
      byChannel: { POS: 620000, QR_TABLE: 414000, PICKUP: 200000 },
      byPaymentMethod: { CASH: 710000, VIETQR: 524000 },
      cogs: null,
      grossProfit: null,
      grossMarginPct: null,
    });
  }),

  http.get(`${API}/reports/revenue/daily`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    const to = sp.get('to') ?? new Date(Date.now() + 7 * 3600_000).toISOString().slice(0, 10);
    const from = sp.get('from') ?? to;
    const start = new Date(`${from}T00:00:00Z`);
    const end = new Date(`${to}T00:00:00Z`);
    const points: T.DailyPoint[] = [];
    for (let d = new Date(start), idx = 0; d <= end && idx < 60; d.setUTCDate(d.getUTCDate() + 1), idx++) {
      const iso = d.toISOString().slice(0, 10);
      const rev = 150000 + ((idx * 73000) % 280000);
      points.push({ date: iso, revenue: rev, orderCount: Math.max(1, Math.round(rev / 48000)) });
    }
    return HttpResponse.json<T.DailyPoint[]>(points);
  }),

  http.get(`${API}/reports/revenue/hourly`, () => {
    const points: T.HourlyPoint[] = Array.from({ length: 24 }, (_, hour) => {
      const peakFactor = hour >= 8 && hour <= 10 ? 3 : hour >= 14 && hour <= 16 ? 2 : hour >= 7 && hour <= 21 ? 1 : 0;
      const revenue = peakFactor * 95000 + (hour === 9 ? 140000 : 0);
      return { hour, revenue, orderCount: revenue > 0 ? Math.max(1, Math.round(revenue / 45000)) : 0 };
    });
    return HttpResponse.json<T.HourlyPoint[]>(points);
  }),

  http.get(`${API}/reports/products`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    const sort = sp.get('sort') === 'slow' ? 'slow' : 'top';
    const limit = Number(sp.get('limit') ?? 10);
    const list: T.ProductStat[] = [
      { productId: 1, productName: 'Cà phê sữa đá', quantity: 42, revenue: 1218000 },
      { productId: 2, productName: 'Bạc xỉu kem muối', quantity: 31, revenue: 1178000 },
      { productId: 3, productName: 'Trà đào cam sả', quantity: 25, revenue: 1125000 },
      { productId: 4, productName: 'Americano lạnh', quantity: 14, revenue: 490000 },
      { productId: 5, productName: 'Matcha Latte', quantity: 8, revenue: 392000 },
    ];
    const sorted = sort === 'slow' ? [...list].reverse() : list;
    return HttpResponse.json<T.ProductStat[]>(sorted.slice(0, limit));
  }),

  http.get(`${API}/reports/retention`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    const to = sp.get('to') ?? new Date(Date.now() + 7 * 3600_000).toISOString().slice(0, 10);
    const from = sp.get('from') ?? to;
    return HttpResponse.json<T.Retention>({
      from,
      to,
      newCustomers: 18,
      returningCustomers: 32,
      returningRate: 0.64,
    });
  }),

  http.get(`${API}/reports/export`, ({ request }) => {
    const sp = new URL(request.url).searchParams;
    const type = sp.get('type') ?? 'daily';
    const to = sp.get('to') ?? new Date(Date.now() + 7 * 3600_000).toISOString().slice(0, 10);
    const from = sp.get('from') ?? to;
    const csv = `\uFEFFtype,from,to\n${type},${from},${to}\n`;
    return new HttpResponse(csv, {
      status: 200,
      headers: {
        'Content-Type': 'text/csv; charset=utf-8',
        'Content-Disposition': `attachment; filename="report-${type}-${from}-${to}.csv"`,
      },
    });
  }),

  // Realtime SSE stream mock (keeps stream open with periodic keepalive)
  http.get(`${API}/realtime/stream`, () => {
    const encoder = new TextEncoder();
    const stream = new ReadableStream({
      start(controller) {
        controller.enqueue(encoder.encode(': keepalive\n\n'));
      },
    });
    return new HttpResponse(stream, {
      headers: { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-cache' },
    });
  }),

  // ==================== Tầng 2 & Tầng 3 Handlers ====================
  ...tier23Handlers,
];

