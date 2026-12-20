import type * as T from '@/types/api';

export const ALL_PERMISSIONS: T.PermissionInfo[] = [
  { code: 'MENU_TOGGLE', description: 'Bật/tắt nhanh hết món & topping' },
  { code: 'MENU_MANAGE', description: 'Quản lý thực đơn, danh mục, nhóm tuỳ chọn' },
  { code: 'ORDER_VIEW_ALL', description: 'Xem danh sách & chi tiết mọi đơn hàng' },
  { code: 'ORDER_POS_CREATE', description: 'Tạo đơn POS, thêm/bỏ món, tra khách' },
  { code: 'ORDER_CONFIRM', description: 'Duyệt, từ chối và huỷ đơn hàng' },
  { code: 'ORDER_KDS', description: 'Sử dụng màn hình Bếp / Pha chế (KDS)' },
  { code: 'ORDER_HANDOVER', description: 'Bàn giao / hoàn tất đơn hàng' },
  { code: 'TABLE_VIEW', description: 'Xem sơ đồ bàn' },
  { code: 'TABLE_MANAGE', description: 'Xếp khách, chuyển/gộp/tách/trả bàn' },
  { code: 'PAYMENT_TAKE', description: 'Thu tiền mặt & xác nhận VietQR' },
  { code: 'REFUND_EXECUTE', description: 'Thực hiện hoàn tiền / huỷ đơn đã thu' },
  { code: 'APPROVAL_ISSUE', description: 'Cấp mã xác nhận 6 số cho nhân viên' },
  { code: 'SHIFT_OPERATE', description: 'Mở/đóng ca thu ngân' },
  { code: 'SHIFT_VIEW_ALL', description: 'Xem mọi ca thu ngân' },
  { code: 'CASH_DRAWER_OPEN', description: 'Mở két tiền' },
  { code: 'INVENTORY_MANAGE', description: 'Quản lý kho nguyên liệu (Tầng 2)' },
  { code: 'REPORT_VIEW', description: 'Xem báo cáo vận hành (Tầng 2)' },
  { code: 'REPORT_FINANCE', description: 'Xem báo cáo tài chính (Tầng 2)' },
  { code: 'HR_MANAGE', description: 'Quản lý nhân sự (Tầng 3)' },
  { code: 'HR_SELF', description: 'Chấm công cá nhân' },
  { code: 'SCHEDULE_MANAGE', description: 'Xếp lịch ca làm việc' },
  { code: 'STAFF_MANAGE', description: 'Quản lý tài khoản nhân viên' },
  { code: 'AUDIT_VIEW', description: 'Xem nhật ký hệ thống' },
  { code: 'CRM_MANAGE', description: 'Quản lý khách hàng (Tầng 2)' },
  { code: 'VOUCHER_MANAGE', description: 'Quản lý voucher (Tầng 2)' },
  { code: 'REVIEW_MODERATE', description: 'Kiểm duyệt đánh giá' },
  { code: 'CONFIG_MANAGE', description: 'Cấu hình cửa hàng, bàn & phân quyền' },
  { code: 'RESERVATION_MANAGE', description: 'Quản lý đặt bàn (Tầng 3)' },
];

export const DEFAULT_ROLE_PERMS: Record<T.Role, T.Permission[]> = {
  GUEST: [],
  CUSTOMER: [],
  WAITER: ['MENU_TOGGLE', 'ORDER_VIEW_ALL', 'ORDER_HANDOVER', 'TABLE_VIEW', 'HR_SELF', 'ORDER_POS_CREATE', 'ORDER_CONFIRM', 'TABLE_MANAGE', 'RESERVATION_MANAGE'],
  BARISTA: ['MENU_TOGGLE', 'ORDER_VIEW_ALL', 'ORDER_HANDOVER', 'TABLE_VIEW', 'HR_SELF', 'ORDER_KDS'],
  CASHIER: ['MENU_TOGGLE', 'ORDER_VIEW_ALL', 'ORDER_HANDOVER', 'TABLE_VIEW', 'HR_SELF', 'ORDER_POS_CREATE', 'ORDER_CONFIRM', 'TABLE_MANAGE', 'RESERVATION_MANAGE', 'PAYMENT_TAKE', 'SHIFT_OPERATE', 'CASH_DRAWER_OPEN'],
  SHIFT_MANAGER: ['MENU_TOGGLE', 'ORDER_VIEW_ALL', 'ORDER_HANDOVER', 'TABLE_VIEW', 'HR_SELF', 'ORDER_POS_CREATE', 'ORDER_CONFIRM', 'TABLE_MANAGE', 'RESERVATION_MANAGE', 'ORDER_KDS', 'PAYMENT_TAKE', 'SHIFT_OPERATE', 'CASH_DRAWER_OPEN', 'REFUND_EXECUTE', 'APPROVAL_ISSUE', 'SHIFT_VIEW_ALL', 'SCHEDULE_MANAGE', 'REVIEW_MODERATE'],
  OWNER: ALL_PERMISSIONS.map((p) => p.code),
};

export interface MockUser extends T.AuthUser {
  password: string;
  active: boolean;
  birthday: string | null;
  dietaryPrefs: T.DietaryTag[];
  tier: T.MemberTier | null;
  points: number | null;
  createdAt: string;
}

export const mockUsers: MockUser[] = [
  { id: 1, fullName: 'Nguyễn Minh Anh', email: 'customer@moc.vn', phone: '0901234567', role: 'CUSTOMER', perms: [], branchId: 1, tableId: null, sessionId: null, password: 'Moc12345', active: true, birthday: '1998-05-15', dietaryPrefs: ['LOW_SUGAR'], tier: 'GOLD', points: 320, createdAt: '2026-01-10T08:00:00+07:00' },
  { id: 2, fullName: 'Trần Văn Phục', email: 'waiter@moc.vn', phone: '0902222222', role: 'WAITER', perms: DEFAULT_ROLE_PERMS.WAITER, branchId: 1, tableId: null, sessionId: null, password: 'Moc12345', active: true, birthday: null, dietaryPrefs: [], tier: null, points: null, createdAt: '2026-01-11T08:00:00+07:00' },
  { id: 3, fullName: 'Lê Thị Pha', email: 'barista@moc.vn', phone: '0903333333', role: 'BARISTA', perms: DEFAULT_ROLE_PERMS.BARISTA, branchId: 1, tableId: null, sessionId: null, password: 'Moc12345', active: true, birthday: null, dietaryPrefs: [], tier: null, points: null, createdAt: '2026-01-12T08:00:00+07:00' },
  { id: 4, fullName: 'Phạm Thu Ngân', email: 'cashier@moc.vn', phone: '0904444444', role: 'CASHIER', perms: DEFAULT_ROLE_PERMS.CASHIER, branchId: 1, tableId: null, sessionId: null, password: 'Moc12345', active: true, birthday: null, dietaryPrefs: [], tier: null, points: null, createdAt: '2026-01-13T08:00:00+07:00' },
  { id: 5, fullName: 'Hoàng Quản Ca', email: 'manager@moc.vn', phone: '0905555555', role: 'SHIFT_MANAGER', perms: DEFAULT_ROLE_PERMS.SHIFT_MANAGER, branchId: 1, tableId: null, sessionId: null, password: 'Moc12345', active: true, birthday: null, dietaryPrefs: [], tier: null, points: null, createdAt: '2026-01-14T08:00:00+07:00' },
  { id: 6, fullName: 'Đặng Chủ Quán', email: 'owner@moc.vn', phone: '0906666666', role: 'OWNER', perms: DEFAULT_ROLE_PERMS.OWNER, branchId: 1, tableId: null, sessionId: null, password: 'Moc12345', active: true, birthday: null, dietaryPrefs: [], tier: null, points: null, createdAt: '2026-01-01T08:00:00+07:00' },
];

export const mockAddresses: T.Address[] = [
  { id: 1, label: 'Nhà riêng', recipient: 'Nguyễn Minh Anh', phone: '0901234567', line1: '45 Lê Lợi', ward: 'Bến Nghé', district: 'Quận 1', city: 'TP. Hồ Chí Minh', lat: 10.773, lng: 106.701, isDefault: true },
];

export const mockBranch: T.Branch = {
  id: 1,
  name: 'Mộc Coffee — Nguyễn Huệ',
  address: '123 Nguyễn Huệ, Quận 1, TP. Hồ Chí Minh',
  phone: '0901 234 567',
  lat: 10.7745,
  lng: 106.7036,
  openingHours: [1, 2, 3, 4, 5, 6, 7].map((weekday) => ({ weekday, open: '07:00', close: '22:00', closed: false })),
  isOpenNow: true,
  vietQr: { bankBin: '970436', bankName: 'Vietcombank', accountNo: '0071001234567', accountName: 'MOC COFFEE' },
  shipping: { enabled: false, maxRadiusKm: 6, tiers: [{ uptoKm: 2, fee: 15000 }, { uptoKm: 4, fee: 25000 }, { uptoKm: 6, fee: 35000 }], freeShipThreshold: 200000, etaBaseMinutes: 15, etaPerKmMinutes: 5 },
  pickup: { slotMinutes: 15, maxOrdersPerSlot: 8, leadMinutes: 10 },
  acceptTimeoutMinutes: 10,
};

export const mockCategories: T.Category[] = [
  { id: 1, name: 'Cà phê Việt', slug: 'ca-phe-viet', sortOrder: 1, active: true },
  { id: 2, name: 'Espresso & Latte', slug: 'espresso-latte', sortOrder: 2, active: true },
  { id: 3, name: 'Trà & Trái cây', slug: 'tra-trai-cay', sortOrder: 3, active: true },
  { id: 4, name: 'Matcha & Sữa', slug: 'matcha-sua', sortOrder: 4, active: true },
];

export const mockOptionGroups: T.OptionGroup[] = [
  {
    id: 1, code: 'SIZE', name: 'Kích cỡ', selectionType: 'SINGLE', required: true, minSelect: 1, maxSelect: 1,
    options: [
      { id: 101, name: 'Size M', extraPrice: 0, available: true, isDefault: true },
      { id: 102, name: 'Size L', extraPrice: 6000, available: true, isDefault: false },
    ],
  },
  {
    id: 2, code: 'SUGAR', name: 'Độ ngọt', selectionType: 'SINGLE', required: true, minSelect: 1, maxSelect: 1,
    options: [
      { id: 201, name: '100% đường', extraPrice: 0, available: true, isDefault: true },
      { id: 202, name: '50% đường', extraPrice: 0, available: true, isDefault: false },
      { id: 203, name: '30% đường', extraPrice: 0, available: true, isDefault: false },
      { id: 204, name: 'Không đường', extraPrice: 0, available: true, isDefault: false },
    ],
  },
  {
    id: 3, code: 'ICE', name: 'Lượng đá', selectionType: 'SINGLE', required: false, minSelect: 0, maxSelect: 1,
    options: [
      { id: 301, name: 'Đá bình thường', extraPrice: 0, available: true, isDefault: true },
      { id: 302, name: 'Ít đá', extraPrice: 0, available: true, isDefault: false },
      { id: 303, name: 'Đá riêng', extraPrice: 0, available: true, isDefault: false },
    ],
  },
  {
    id: 4, code: 'TOPPING', name: 'Topping thêm', selectionType: 'MULTI', required: false, minSelect: 0, maxSelect: 3,
    options: [
      { id: 401, name: 'Trân châu đường đen', extraPrice: 8000, available: true, isDefault: false },
      { id: 402, name: 'Kem phô mai macchiato', extraPrice: 10000, available: true, isDefault: false },
      { id: 403, name: 'Sữa yến mạch', extraPrice: 10000, available: true, isDefault: false },
      { id: 404, name: 'Thạch cà phê', extraPrice: 7000, available: true, isDefault: false },
    ],
  },
];

export interface MockProduct extends T.Product {
  optionGroupIds: number[];
}

export const mockProducts: MockProduct[] = [
  {
    id: 1, name: 'Cà phê sữa đá', slug: 'ca-phe-sua-da', shortDescription: 'Phin truyền thống đậm đà hoà quyện sữa đặc.',
    description: 'Cà phê Robusta rang mộc pha phin chậm, kết hợp sữa đặc thơm béo.', imageUrl: null,
    categoryId: 1, basePrice: 29000, dietaryTags: [], flavorTags: ['STRONG', 'SWEET', 'MILKY'], caffeineMg: 120,
    available: true, unavailableReason: null, ratingAvg: 4.9, ratingCount: 128, prepSeconds: 120,
    optionGroupIds: [1, 2, 3, 4], optionGroups: mockOptionGroups, active: true,
  },
  {
    id: 2, name: 'Bạc xỉu Mộc', slug: 'bac-xiu-moc', shortDescription: 'Nhiều sữa tươi, lớp cà phê nhẹ nhàng thơm dịu.',
    description: 'Sữa tươi thanh trùng kết hợp sữa đặc và một shot cà phê phin.', imageUrl: null,
    categoryId: 1, basePrice: 32000, dietaryTags: [], flavorTags: ['SWEET', 'MILKY', 'CREAMY'], caffeineMg: 60,
    available: true, unavailableReason: null, ratingAvg: 4.8, ratingCount: 94, prepSeconds: 120,
    optionGroupIds: [1, 2, 3, 4], optionGroups: mockOptionGroups, active: true,
  },
  {
    id: 3, name: 'Cold Brew Cam Sả', slug: 'cold-brew-cam-sa', shortDescription: 'Ủ lạnh 16 giờ cùng cam vàng và sả tươi.',
    description: 'Hạt Arabica Cầu Đất ủ lạnh 16 tiếng, hương cam vàng thanh mát.', imageUrl: null,
    categoryId: 2, basePrice: 45000, dietaryTags: ['LOW_SUGAR', 'DAIRY_FREE', 'VEGAN'], flavorTags: ['FRUITY', 'REFRESHING'], caffeineMg: 110,
    available: true, unavailableReason: null, ratingAvg: 4.9, ratingCount: 72, prepSeconds: 90,
    optionGroupIds: [1, 2, 3], optionGroups: mockOptionGroups.slice(0, 3), active: true,
  },
  {
    id: 4, name: 'Latte Sữa Yến Mạch', slug: 'latte-sua-yen-mach', shortDescription: 'Espresso rang vừa cùng sữa yến mạch béo dịu.',
    description: 'Phù hợp người không dùng sữa bò, vị ngọt tự nhiên từ yến mạch.', imageUrl: null,
    categoryId: 2, basePrice: 52000, dietaryTags: ['VEGAN', 'DAIRY_FREE', 'LOW_SUGAR'], flavorTags: ['MILKY', 'CREAMY'], caffeineMg: 85,
    available: true, unavailableReason: null, ratingAvg: 4.7, ratingCount: 51, prepSeconds: 150,
    optionGroupIds: [1, 2, 3, 4], optionGroups: mockOptionGroups, active: true,
  },
  {
    id: 5, name: 'Trà Đào Cam Sả', slug: 'tra-dao-cam-sa', shortDescription: 'Trà đen ủ thơm, đào miếng giòn và sả tươi.',
    description: 'Thức uống giải nhiệt bán chạy nhất tại Mộc Coffee.', imageUrl: null,
    categoryId: 3, basePrice: 42000, dietaryTags: ['DAIRY_FREE', 'VEGAN'], flavorTags: ['FRUITY', 'REFRESHING', 'SWEET'], caffeineMg: 35,
    available: true, unavailableReason: null, ratingAvg: 4.8, ratingCount: 110, prepSeconds: 120,
    optionGroupIds: [1, 2, 3, 4], optionGroups: mockOptionGroups, active: true,
  },
  {
    id: 6, name: 'Matcha Latte Uji', slug: 'matcha-latte-uji', shortDescription: 'Bột trà xanh Uji Nhật Bản đánh tay mịn màng.',
    description: 'Matcha nguyên chất không phẩm màu, vị chát nhẹ hậu ngọt.', imageUrl: null,
    categoryId: 4, basePrice: 48000, dietaryTags: ['LOW_SUGAR'], flavorTags: ['CREAMY', 'MILKY'], caffeineMg: 55,
    available: true, unavailableReason: null, ratingAvg: 4.9, ratingCount: 83, prepSeconds: 150,
    optionGroupIds: [1, 2, 3, 4], optionGroups: mockOptionGroups, active: true,
  },
  {
    id: 7, name: 'Trà Hoa Cúc Mật Ong', slug: 'tra-hoa-cuc-mat-ong', shortDescription: 'Thảo mộc không caffeine, thanh mát nhẹ nhàng.',
    description: 'Hoa cúc khô ủ nóng/lạnh cùng mật ong rừng nguyên chất.', imageUrl: null,
    categoryId: 3, basePrice: 38000, dietaryTags: ['CAFFEINE_FREE', 'DAIRY_FREE'], flavorTags: ['REFRESHING', 'SWEET'], caffeineMg: 0,
    available: false, unavailableReason: 'MANUAL', ratingAvg: 4.6, ratingCount: 29, prepSeconds: 120,
    optionGroupIds: [1, 2, 3], optionGroups: mockOptionGroups.slice(0, 3), active: true,
  },
];

export const mockTableTokens: Record<number, string> = {
  1: 'qr-ban-1-moc',
  2: 'qr-ban-2-moc',
  3: 'qr-ban-3-moc',
  4: 'qr-ban-4-moc',
  5: 'qr-ban-5-moc',
  6: 'qr-ban-6-moc',
};

export const mockTables: T.DiningTable[] = [
  { id: 1, name: 'Bàn 1', zone: 'Tầng 1', seats: 2, status: 'OCCUPIED', x: 0, y: 0, mergedIntoId: null, mergedWithIds: [], sessionId: 'sess-t1', openOrderIds: [101], amountDue: 87000, openedAt: new Date(Date.now() - 20 * 60000).toISOString() },
  { id: 2, name: 'Bàn 2', zone: 'Tầng 1', seats: 4, status: 'EMPTY', x: 1, y: 0, mergedIntoId: null, mergedWithIds: [], sessionId: null, openOrderIds: [], amountDue: 0, openedAt: null },
  { id: 3, name: 'Bàn 3', zone: 'Tầng 1', seats: 4, status: 'AWAITING_PAYMENT', x: 2, y: 0, mergedIntoId: null, mergedWithIds: [], sessionId: 'sess-t3', openOrderIds: [102], amountDue: 48000, openedAt: new Date(Date.now() - 45 * 60000).toISOString() },
  { id: 4, name: 'Bàn 4', zone: 'Tầng 2', seats: 4, status: 'EMPTY', x: 0, y: 1, mergedIntoId: null, mergedWithIds: [], sessionId: null, openOrderIds: [], amountDue: 0, openedAt: null },
  { id: 5, name: 'Bàn 5', zone: 'Tầng 2', seats: 6, status: 'EMPTY', x: 1, y: 1, mergedIntoId: null, mergedWithIds: [], sessionId: null, openOrderIds: [], amountDue: 0, openedAt: null },
  { id: 6, name: 'Sân vườn 1', zone: 'Sân vườn', seats: 4, status: 'EMPTY', x: 0, y: 2, mergedIntoId: null, mergedWithIds: [], sessionId: null, openOrderIds: [], amountDue: 0, openedAt: null },
];

const nowIso = () => new Date().toISOString();

export const mockOrders: T.Order[] = [
  {
    id: 101, code: 'MC-261218-0001', branchId: 1, channel: 'QR_TABLE', serviceType: 'DINE_IN',
    status: 'PENDING', paymentStatus: 'UNPAID', paymentMethod: null,
    customerId: 1, customerName: 'Nguyễn Minh Anh', customerPhone: '0901234567',
    tableId: 1, tableName: 'Bàn 1', pickupAt: null, delivery: null,
    items: [
      {
        id: 1001, productId: 1, productName: 'Cà phê sữa đá', quantity: 2, unitPrice: 35000, lineTotal: 70000,
        chosen: [
          { groupId: 1, groupName: 'Kích cỡ', optionId: 102, optionName: 'Size L', extraPrice: 6000 },
          { groupId: 2, groupName: 'Độ ngọt', optionId: 203, optionName: '30% đường', extraPrice: 0 },
        ],
        note: 'Ít đá riêng', prepStatus: 'QUEUED',
      },
      {
        id: 1002, productId: 5, productName: 'Trà Đào Cam Sả', quantity: 1, unitPrice: 42000, lineTotal: 42000,
        chosen: [{ groupId: 1, groupName: 'Kích cỡ', optionId: 101, optionName: 'Size M', extraPrice: 0 }],
        note: null, prepStatus: 'QUEUED',
      },
    ],
    subtotal: 112000, voucherCode: null, voucherDiscount: 0, pointsUsed: 0, pointsDiscount: 0, deliveryFee: 0, total: 112000, refundedTotal: 0,
    note: 'Cho thêm 2 ống hút giấy', etaMinutes: null, reason: null, createdBy: null,
    createdAt: new Date(Date.now() - 4 * 60000).toISOString(), confirmedAt: null, readyAt: null, completedAt: null, updatedAt: nowIso(),
  },
  {
    id: 102, code: 'MC-261218-0002', branchId: 1, channel: 'POS', serviceType: 'DINE_IN',
    status: 'CONFIRMED', paymentStatus: 'UNPAID', paymentMethod: null,
    customerId: null, customerName: 'Khách Bàn 3', customerPhone: null,
    tableId: 3, tableName: 'Bàn 3', pickupAt: null, delivery: null,
    items: [
      {
        id: 1003, productId: 6, productName: 'Matcha Latte Uji', quantity: 1, unitPrice: 48000, lineTotal: 48000,
        chosen: [
          { groupId: 1, groupName: 'Kích cỡ', optionId: 101, optionName: 'Size M', extraPrice: 0 },
          { groupId: 2, groupName: 'Độ ngọt', optionId: 202, optionName: '50% đường', extraPrice: 0 },
        ],
        note: 'Đánh thật mịn', prepStatus: 'MAKING',
      },
    ],
    subtotal: 48000, voucherCode: null, voucherDiscount: 0, pointsUsed: 0, pointsDiscount: 0, deliveryFee: 0, total: 48000, refundedTotal: 0,
    note: null, etaMinutes: 8, reason: null, createdBy: { id: 4, name: 'Phạm Thu Ngân' },
    createdAt: new Date(Date.now() - 10 * 60000).toISOString(), confirmedAt: new Date(Date.now() - 9 * 60000).toISOString(), readyAt: null, completedAt: null, updatedAt: nowIso(),
  },
];

export const mockPayments: T.Payment[] = [];
export const mockApprovals: T.ApprovalCode[] = [];

