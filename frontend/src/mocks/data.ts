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
  { id: 4, name: 'Matcha & Đá xay', slug: 'matcha-da-xay', sortOrder: 4, active: true },
  { id: 5, name: 'Nước ép & Sinh tố', slug: 'nuoc-ep-sinh-to', sortOrder: 5, active: true },
  { id: 6, name: 'Bánh ngọt', slug: 'banh-ngot', sortOrder: 6, active: true },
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

const img = (photoId: string) => `https://images.unsplash.com/${photoId}?auto=format&fit=crop&w=600&q=80`;

const makeProduct = (
  id: number,
  name: string,
  slug: string,
  shortDescription: string,
  description: string,
  photoId: string,
  categoryId: number,
  basePrice: number,
  dietaryTags: T.DietaryTag[],
  flavorTags: T.FlavorTag[],
  caffeineMg: number | null,
  ratingAvg: number,
  ratingCount: number,
  prepSeconds: number,
  optionGroupIds: number[] = [1, 2, 3, 4],
  available = true,
  unavailableReason: T.UnavailableReason | null = null,
): MockProduct => ({
  id,
  name,
  slug,
  shortDescription,
  description,
  imageUrl: img(photoId),
  categoryId,
  basePrice,
  dietaryTags,
  flavorTags,
  caffeineMg,
  available,
  unavailableReason,
  ratingAvg,
  ratingCount,
  prepSeconds,
  optionGroupIds,
  optionGroups: mockOptionGroups.filter((g) => optionGroupIds.includes(g.id)),
  active: true,
});

export const mockProducts: MockProduct[] = [
  // 1..7: giữ nguyên ID và thuộc tính cốt lõi của dữ liệu mẫu ban đầu + thêm ảnh
  makeProduct(1, 'Cà phê sữa đá', 'ca-phe-sua-da', 'Phin truyền thống đậm đà hoà quyện sữa đặc.', 'Cà phê Robusta rang mộc pha phin chậm, kết hợp sữa đặc thơm béo.', 'photo-1509042239860-f550ce710b93', 1, 29000, [], ['STRONG', 'SWEET', 'MILKY'], 120, 4.9, 128, 120, [1, 2, 3, 4]),
  makeProduct(2, 'Bạc xỉu Mộc', 'bac-xiu-moc', 'Nhiều sữa tươi, lớp cà phê nhẹ nhàng thơm dịu.', 'Sữa tươi thanh trùng kết hợp sữa đặc và một shot cà phê phin.', 'photo-1461023058943-07fcbe16d735', 1, 32000, [], ['SWEET', 'MILKY', 'CREAMY'], 60, 4.8, 94, 120, [1, 2, 3, 4]),
  makeProduct(3, 'Cold Brew Cam Sả', 'cold-brew-cam-sa', 'Ủ lạnh 16 giờ cùng cam vàng và sả tươi.', 'Hạt Arabica Cầu Đất ủ lạnh 16 tiếng, hương cam vàng thanh mát.', 'photo-1517701550927-30cf4ba1dba5', 2, 45000, ['LOW_SUGAR', 'DAIRY_FREE', 'VEGAN'], ['FRUITY', 'REFRESHING'], 110, 4.9, 72, 90, [1, 2, 3]),
  makeProduct(4, 'Latte Sữa Yến Mạch', 'latte-sua-yen-mach', 'Espresso rang vừa cùng sữa yến mạch béo dịu.', 'Phù hợp người không dùng sữa bò, vị ngọt tự nhiên từ yến mạch.', 'photo-1517701604599-bb29b565090c', 2, 52000, ['VEGAN', 'DAIRY_FREE', 'LOW_SUGAR'], ['MILKY', 'CREAMY'], 85, 4.7, 51, 150, [1, 2, 3, 4]),
  makeProduct(5, 'Trà Đào Cam Sả', 'tra-dao-cam-sa', 'Trà đen ủ thơm, đào miếng giòn và sả tươi.', 'Thức uống giải nhiệt bán chạy nhất tại Mộc Coffee.', 'photo-1556679343-c7306c1976bc', 3, 42000, ['DAIRY_FREE', 'VEGAN'], ['FRUITY', 'REFRESHING', 'SWEET'], 35, 4.8, 110, 120, [1, 2, 3, 4]),
  makeProduct(6, 'Matcha Latte Uji', 'matcha-latte-uji', 'Bột trà xanh Uji Nhật Bản đánh tay mịn màng.', 'Matcha nguyên chất không phẩm màu, vị chát nhẹ hậu ngọt.', 'photo-1536256263959-770b48d82b0a', 4, 48000, ['LOW_SUGAR'], ['CREAMY', 'MILKY'], 55, 4.9, 83, 150, [1, 2, 3, 4]),
  makeProduct(7, 'Trà Hoa Cúc Mật Ong', 'tra-hoa-cuc-mat-ong', 'Thảo mộc không caffeine, thanh mát nhẹ nhàng.', 'Hoa cúc khô ủ nóng/lạnh cùng mật ong rừng nguyên chất.', 'photo-1576092768241-dec231879fc3', 3, 38000, ['CAFFEINE_FREE', 'DAIRY_FREE'], ['REFRESHING', 'SWEET'], 0, 4.6, 29, 120, [1, 2, 3], false, 'MANUAL'),

  // 8..16: Cà phê Việt & Espresso
  makeProduct(8, 'Cà phê đen đá', 'ca-phe-den-da', 'Đậm vị nguyên bản, thơm nồng hậu vị sô-cô-la.', 'Chiết xuất phin chậm từ 100% Robusta rang vừa, giữ trọn vị đắng thanh.', 'photo-1514432324607-a09d9b4aefdd', 1, 25000, ['VEGAN', 'DAIRY_FREE', 'LOW_SUGAR'], ['STRONG'], 110, 4.8, 165, 90, [1, 2, 3]),
  makeProduct(9, 'Cà phê muối Huế', 'ca-phe-muoi-hue', 'Lớp kem muối mịn màng tôn lên vị đậm cà phê.', 'Đặc sản Huế với lớp kem béo mặn dịu hoà cùng cà phê phin đậm đà.', 'photo-1572442388796-11668a67e53d', 1, 39000, [], ['STRONG', 'SWEET', 'CREAMY'], 85, 4.9, 174, 150, [1, 2, 3, 4]),
  makeProduct(10, 'Cà phê trứng Hà Nội', 'ca-phe-trung-ha-noi', 'Lớp kem trứng đánh bông béo mịn trên cà phê phin nóng.', 'Lòng đỏ trứng đánh bông cùng mật ong và sữa đặc, hoà quyện cà phê Robusta.', 'photo-1495474472287-4d71bcdd2085', 1, 45000, [], ['STRONG', 'SWEET', 'CREAMY'], 85, 4.9, 148, 180, [1, 2]),
  makeProduct(11, 'Cà phê cốt dừa', 'ca-phe-cot-dua', 'Cốt dừa xay đá mịn béo thơm kết hợp cà phê phin.', 'Sữa dừa Bến Tre xay nhuyễn mát lạnh, rưới cà phê phin nguyên chất.', 'photo-1511920170033-f8396924c348', 1, 45000, ['VEGAN', 'DAIRY_FREE'], ['SWEET', 'CREAMY', 'REFRESHING'], 75, 4.8, 162, 150, [1, 2, 4]),
  makeProduct(12, 'Espresso đơn', 'espresso-don', 'Shot espresso nguyên chất chiết xuất áp suất cao.', 'Một shot espresso đậm đặc từ hạt Arabica kết hợp Robusta rang vừa.', 'photo-1510591509098-f4fdc6d0ff04', 2, 32000, ['VEGAN', 'DAIRY_FREE', 'LOW_SUGAR'], ['STRONG'], 80, 4.7, 64, 90, [1, 2]),
  makeProduct(13, 'Americano đá', 'americano-da', 'Espresso pha loãng thanh nhẹ, tỉnh táo suốt ngày dài.', 'Hai shot espresso hoà cùng nước lọc tinh khiết và đá viên.', 'photo-1551030173-122aabc4489c', 2, 35000, ['VEGAN', 'DAIRY_FREE', 'LOW_SUGAR'], ['STRONG', 'REFRESHING'], 100, 4.7, 118, 90, [1, 2, 3]),
  makeProduct(14, 'Cappuccino nóng', 'cappuccino-nong', 'Cân bằng hoàn hảo giữa espresso, sữa nóng và bọt sữa.', 'Thức uống Ý kinh điển với tỷ lệ 1:1:1 giữa espresso, sữa hấp và bọt sữa.', 'photo-1534778101976-62847782c213', 2, 45000, [], ['MILKY', 'CREAMY'], 75, 4.8, 95, 150, [1, 2]),
  makeProduct(15, 'Latte nóng', 'latte-nong', 'Espresso mịn mượt kết hợp sữa nóng tạo hình.', 'Một shot espresso đậm thơm hoà cùng lớp sữa đánh mịn.', 'photo-1541167760496-1628856ab772', 2, 45000, [], ['MILKY', 'CREAMY'], 75, 4.6, 84, 150, [1, 2]),
  makeProduct(16, 'Caramel Macchiato', 'caramel-macchiato', 'Espresso đánh tầng cùng sữa tươi và sốt caramel.', 'Hương vị béo ngậy của sữa tươi, espresso và sốt caramel nấu thủ công.', 'photo-1485808191679-5f86510681a2', 2, 49000, [], ['SWEET', 'MILKY', 'CREAMY'], 80, 4.8, 134, 150, [1, 2, 3, 4]),
  makeProduct(17, 'Mocha nóng', 'mocha-nong', 'Sự kết hợp ấm áp giữa espresso, cacao Bỉ và sữa nóng.', 'Shot espresso pha cùng sốt sô-cô-la đen nguyên chất và lớp bọt sữa mịn.', 'photo-1578314675249-a6910f80cc4e', 2, 49000, [], ['STRONG', 'SWEET', 'CREAMY'], 80, 4.7, 78, 150, [1, 2]),
  makeProduct(18, 'Flat White', 'flat-white', 'Double ristretto cùng lớp microfoam siêu mịn chuẩn Úc.', 'Cân bằng đậm vị cà phê hơn Latte với lớp bọt sữa mỏng mịn mượt mà.', 'photo-1497935586351-b67a49e012bf', 2, 47000, ['LOW_SUGAR'], ['STRONG', 'MILKY'], 110, 4.8, 67, 150, [1, 2]),
  makeProduct(19, 'Cold Brew truyền thống', 'cold-brew-truyen-thong', 'Arabica Cầu Đất ủ lạnh 18 giờ, êm mượt ít đắng.', 'Chiết xuất lạnh chậm giữ trọn hương hoa quả nhẹ và hậu ngọt thanh.', 'photo-1507133750040-4a8f57021571', 2, 42000, ['VEGAN', 'DAIRY_FREE', 'LOW_SUGAR'], ['STRONG', 'REFRESHING'], 120, 4.7, 94, 90, [1, 2, 3]),

  // 20..29: Trà & Trái cây
  makeProduct(20, 'Trà Sen Vàng', 'tra-sen-vang', 'Trà ô long hương sen cùng củ năng giòn và kem mịn.', 'Trà ô long thanh tao kết hợp hạt sen bùi, củ năng giòn và lớp kem sữa.', 'photo-1558160074-4d7d8bdf4256', 3, 49000, [], ['SWEET', 'CREAMY', 'REFRESHING'], 25, 4.7, 142, 150, [1, 2, 3, 4]),
  makeProduct(21, 'Trà sữa Ô long nướng', 'tra-sua-o-long-nuong', 'Trà ô long rang thơm nồng hoà quyện sữa béo mịn.', 'Lá trà ô long nướng thủ công ủ đậm, pha cùng sữa tươi béo thơm.', 'photo-1563822249366-3efb23b8e0c9', 3, 49000, [], ['SWEET', 'MILKY', 'CREAMY'], 35, 4.8, 156, 150, [1, 2, 3, 4]),
  makeProduct(22, 'Trà vải hoa hồng', 'tra-vai-hoa-hong', 'Trà nhài thanh mát kết hợp vải thiều mọng nước.', 'Hương hoa hồng dịu nhẹ hoà cùng trà nhài ủ lạnh và trái vải tươi.', 'photo-1544787219-7f47ccb76574', 3, 47000, ['VEGAN', 'DAIRY_FREE'], ['FRUITY', 'REFRESHING', 'SWEET'], 25, 4.7, 104, 120, [1, 2, 3, 4]),
  makeProduct(23, 'Trà sữa trân châu đường đen', 'tra-sua-tran-chau-duong-den', 'Hồng trà sữa thơm béo cùng trân châu đường đen dẻo mềm.', 'Trà đen ủ đậm pha sữa tươi, kết hợp trân châu đường đen nấu mới mỗi ngày.', 'photo-1597318181409-cf64d0b5d8a2', 3, 49000, [], ['SWEET', 'MILKY', 'CREAMY'], 35, 4.8, 178, 150, [1, 2, 3, 4]),
  makeProduct(24, 'Trà chanh mật ong', 'tra-chanh-mat-ong', 'Trà xanh thanh mát kết hợp chanh tươi và mật ong rừng.', 'Giải khát tức thì với vị chua dịu của chanh tươi, ngọt thanh từ mật ong.', 'photo-1571934811356-5cc061b6821f', 3, 35000, ['VEGAN', 'DAIRY_FREE', 'LOW_SUGAR'], ['FRUITY', 'REFRESHING'], 20, 4.6, 88, 90, [1, 2, 3]),
  makeProduct(25, 'Trà xanh nhài kem cheese', 'tra-xanh-nhai-kem-cheese', 'Trà nhài ủ lạnh thơm dịu phủ lớp kem phô mai mặn béo.', 'Lá trà xanh ướp hoa nhài tự nhiên kết hợp lớp macchiato kem phô mai.', 'photo-1594631252845-29fc4cc8cde9', 3, 47000, [], ['CREAMY', 'REFRESHING', 'SWEET'], 30, 4.8, 129, 150, [1, 2, 3, 4]),
  makeProduct(26, 'Trà tắc xí muội', 'tra-tac-xi-muoi', 'Chua ngọt mặn dịu sảng khoái từ tắc tươi và xí muội.', 'Thức uống giải nhiệt dân dã với trà xanh tươi, nước cốt tắc và xí muội.', 'photo-1525385133512-2f3bdd039054', 3, 35000, ['VEGAN', 'DAIRY_FREE'], ['FRUITY', 'REFRESHING', 'SWEET'], 20, 4.7, 112, 90, [1, 2, 3]),
  makeProduct(27, 'Trà dâu tằm ủ lạnh', 'tra-dau-tam-u-lanh', 'Trà ô long ủ lạnh cùng mứt dâu tằm Đà Lạt chua ngọt.', 'Sắc tím hồng tự nhiên từ dâu tằm Đà Lạt ngâm đường phèn, thanh mát.', 'photo-1556679343-c7306c1976bc', 3, 45000, ['VEGAN', 'DAIRY_FREE'], ['FRUITY', 'REFRESHING', 'SWEET'], 25, 4.8, 97, 120, [1, 2, 3, 4]),
  makeProduct(28, 'Hồng trà kem sữa', 'hong-tra-kem-sua', 'Hồng trà đậm vị phủ lớp kem sữa béo nhẹ tan trên đầu lưỡi.', 'Hồng trà Ceylon ủ chuẩn nhiệt độ, kết hợp lớp kem sữa mặn nhẹ thơm ngậy.', 'photo-1558160074-4d7d8bdf4256', 3, 44000, [], ['SWEET', 'CREAMY', 'MILKY'], 35, 4.7, 84, 120, [1, 2, 3, 4]),
  makeProduct(29, 'Trà bưởi hồng mật ong', 'tra-buoi-hong-mat-ong', 'Trà ô long thanh mát kết hợp tép bưởi hồng tươi giòn.', 'Hương bưởi hồng thơm dịu hoà cùng mật ong nguyên chất, ít ngọt giải nhiệt.', 'photo-1544787219-7f47ccb76574', 3, 46000, ['VEGAN', 'DAIRY_FREE', 'LOW_SUGAR'], ['FRUITY', 'REFRESHING'], 20, 4.8, 76, 120, [1, 2, 3]),

  // 30..37: Matcha & Đá xay
  makeProduct(30, 'Matcha đá xay', 'matcha-da-xay', 'Trà xanh Uji Nhật Bản xay mịn cùng sữa tươi.', 'Bột matcha Uji thơm đậm xay nhuyễn với đá và sữa tươi, phủ lớp kem tươi.', 'photo-1515823064-d6e0c04616a7', 4, 55000, [], ['SWEET', 'MILKY', 'CREAMY'], 55, 4.8, 130, 180, [1, 2, 4]),
  makeProduct(31, 'Đá xay việt quất', 'da-xay-viet-quat', 'Việt quất chua ngọt sảng khoái, không caffeine.', 'Mứt việt quất tự nhiên xay mịn cùng sữa chua mát lạnh, giải nhiệt tức thì.', 'photo-1553530666-ba11a7da3888', 4, 55000, ['CAFFEINE_FREE'], ['FRUITY', 'SWEET', 'REFRESHING'], 0, 4.5, 68, 180, [1, 2, 4]),
  makeProduct(32, 'Chocolate đá xay', 'chocolate-da-xay', 'Sô-cô-la Bỉ đậm vị xay mịn cùng kem tươi mát lạnh.', 'Bột cacao nguyên chất kết hợp sốt sô-cô-la Bỉ xay nhuyễn với sữa tươi.', 'photo-1572490122747-3968b75cc699', 4, 55000, ['CAFFEINE_FREE'], ['SWEET', 'CREAMY', 'MILKY'], 0, 4.7, 89, 180, [1, 2, 4]),
  makeProduct(33, 'Cookies & Cream đá xay', 'cookies-cream-da-xay', 'Bánh quy sô-cô-la xay nhuyễn cùng sữa tươi và kem béo.', 'Vị giòn thơm của bánh quy Oreo kết hợp kem tươi mát lạnh.', 'photo-1577805947697-89e18249d767', 4, 55000, ['CAFFEINE_FREE'], ['SWEET', 'CREAMY', 'MILKY'], 0, 4.8, 136, 180, [1, 2, 4]),
  makeProduct(34, 'Caramel đá xay', 'caramel-da-xay', 'Cà phê nhẹ xay đá mịn cùng sốt caramel thơm lừng.', 'Hương caramel béo ngậy hoà quyện cà phê và đá xay nhuyễn, phủ kem tươi.', 'photo-1563805042-7684c019e1cb', 4, 55000, [], ['SWEET', 'CREAMY', 'MILKY'], 45, 4.7, 91, 180, [1, 2, 4]),
  makeProduct(35, 'Cà phê đá xay', 'ca-phe-da-xay', 'Espresso đậm vị xay mịn cùng sữa tươi và đá viên.', 'Vị cà phê rõ nét kết hợp độ mịn mát lạnh của đá xay, tỉnh táo dễ uống.', 'photo-1559496417-e7f25cb247f3', 4, 52000, [], ['STRONG', 'SWEET', 'CREAMY'], 80, 4.8, 108, 180, [1, 2, 4]),
  makeProduct(36, 'Dâu tây đá xay', 'dau-tay-da-xay', 'Dâu tây Đà Lạt chua ngọt xay mịn cùng sữa chua mát lạnh.', 'Không caffeine, sắc hồng bắt mắt từ mứt dâu tây tự nhiên.', 'photo-1579954115545-a95591f28bfc', 4, 55000, ['CAFFEINE_FREE'], ['FRUITY', 'SWEET', 'REFRESHING'], 0, 4.7, 82, 180, [1, 2, 4]),
  makeProduct(37, 'Hojicha đá xay', 'hojicha-da-xay', 'Trà xanh rang Nhật Bản thơm khói nhẹ xay cùng sữa tươi.', 'Hương trà rang trầm ấm ít caffeine, xay mịn với sữa tươi và kem béo dịu.', 'photo-1582793988951-9aed5509eb97', 4, 55000, ['LOW_SUGAR'], ['CREAMY', 'MILKY'], 20, 4.8, 74, 180, [1, 2, 4]),

  // 38..43: Nước ép & Sinh tố
  makeProduct(38, 'Nước ép cam tươi', 'nuoc-ep-cam-tuoi', '100% cam sành vắt tươi giàu vitamin C.', 'Cam sành tuyển chọn vắt trực tiếp khi gọi món, không chất bảo quản.', 'photo-1610970881699-44a5587cabec', 5, 45000, ['VEGAN', 'DAIRY_FREE', 'CAFFEINE_FREE', 'LOW_SUGAR'], ['FRUITY', 'REFRESHING'], 0, 4.8, 121, 120, [1, 2, 3]),
  makeProduct(39, 'Sinh tố xoài sữa chua', 'sinh-to-xoai-sua-chua', 'Xoài cát chín ngọt xay cùng sữa chua sánh mịn.', 'Xoài chín cây hoà quyện sữa chua lên men tự nhiên, thơm béo nhẹ.', 'photo-1505252585461-04db1eb84625', 5, 49000, ['CAFFEINE_FREE'], ['FRUITY', 'SWEET', 'CREAMY', 'REFRESHING'], 0, 4.8, 86, 180, [1, 2, 4]),
  makeProduct(40, 'Nước ép dưa hấu bạc hà', 'nuoc-ep-dua-hau-bac-ha', 'Dưa hấu đỏ ép lạnh thanh mát điểm lá bạc hà tươi.', '100% nước ép nguyên chất không đường thêm, giải nhiệt ngày nắng.', 'photo-1622597467836-f3285f2131b8', 5, 42000, ['VEGAN', 'DAIRY_FREE', 'CAFFEINE_FREE', 'LOW_SUGAR'], ['FRUITY', 'REFRESHING'], 0, 4.7, 76, 120, [1, 2, 3]),
  makeProduct(41, 'Nước ép táo cần tây', 'nuoc-ep-tao-can-tay', 'Thanh lọc cơ thể với táo xanh ngọt dịu và cần tây tươi.', 'Ép chậm giữ nguyên vitamin và chất xơ hoà tan, vị dễ uống thanh nhẹ.', 'photo-1534353473418-4cfa6c56fd38', 5, 45000, ['VEGAN', 'DAIRY_FREE', 'CAFFEINE_FREE', 'LOW_SUGAR'], ['FRUITY', 'REFRESHING'], 0, 4.6, 64, 120, [1, 2, 3]),
  makeProduct(42, 'Sinh tố bơ sáp', 'sinh-to-bo-sap', 'Bơ sáp Đắk Lắk dẻo béo xay mịn cùng sữa tươi.', 'Bơ chín cây tuyển chọn xay sánh mịn, thơm ngậy tự nhiên giàu dinh dưỡng.', 'photo-1546173159-315724a31696', 5, 49000, ['CAFFEINE_FREE'], ['CREAMY', 'SWEET', 'MILKY'], 0, 4.9, 118, 180, [1, 2, 4]),
  makeProduct(43, 'Sinh tố dâu chuối yến mạch', 'sinh-to-dau-chuoi-yen-mach', 'Bữa phụ lành mạnh từ dâu tây, chuối chín và yến mạch.', 'Giàu năng lượng tự nhiên, ngọt dịu từ trái cây chín.', 'photo-1488477181946-6428a0291777', 5, 49000, ['CAFFEINE_FREE', 'LOW_SUGAR'], ['FRUITY', 'CREAMY'], 0, 4.7, 72, 180, [1, 2, 4]),

  // 44..50: Bánh ngọt
  makeProduct(44, 'Bánh Tiramisu', 'banh-tiramisu', 'Bánh Ý mềm mịn thấm vị espresso và mascarpone.', 'Lớp bánh ladyfinger thấm cà phê espresso hoà quyện kem mascarpone.', 'photo-1571877227200-a0d98ea607e9', 6, 45000, [], ['SWEET', 'CREAMY'], 20, 4.9, 112, 60, []),
  makeProduct(45, 'Bánh Croissant bơ tỏi', 'banh-croissant-bo-toi', 'Bánh sừng bò nghìn lớp nướng giòn thơm bơ tỏi.', 'Vỏ bánh ngàn lớp giòn rụm, bên trong mềm xốp thấm sốt bơ tỏi phô mai.', 'photo-1555507036-ab1f4038808a', 6, 38000, ['CAFFEINE_FREE'], ['CREAMY'], 0, 4.8, 92, 60, []),
  makeProduct(46, 'Bánh Mousse chanh dây', 'banh-mousse-chanh-day', 'Kem mousse chua thanh vị chanh dây tươi mát.', 'Lớp mousse mềm tan kết hợp lớp thạch chanh dây chua ngọt cân bằng.', 'photo-1565958011703-44f9829ba187', 6, 42000, ['CAFFEINE_FREE'], ['FRUITY', 'SWEET', 'CREAMY'], 0, 4.7, 73, 60, []),
  makeProduct(47, 'Cheesecake Basque cháy', 'cheesecake-basque-chay', 'Bánh phô mai nướng mặt caramel thơm béo tan chảy.', 'Lớp mặt nướng xém nhẹ thơm caramel, bên trong phô mai kem mềm ẩm.', 'photo-1578985545062-69928b1d9587', 6, 49000, ['CAFFEINE_FREE'], ['SWEET', 'CREAMY'], 0, 4.9, 134, 60, []),
  makeProduct(48, 'Bánh Red Velvet', 'banh-red-velvet', 'Cốt bánh nhung đỏ mềm ẩm phủ kem phô mai thanh béo.', 'Hương cacao nhẹ kết hợp lớp kem cream cheese mịn mượt không quá ngọt.', 'photo-1586985289688-ca3cf47d3e6e', 6, 45000, ['CAFFEINE_FREE'], ['SWEET', 'CREAMY'], 0, 4.7, 88, 60, []),
  makeProduct(49, 'Brownie sô-cô-la hạnh nhân', 'brownie-so-co-la-hanh-nhan', 'Bánh sô-cô-la đen đậm vị giòn thơm hạnh nhân lát.', 'Nướng từ sô-cô-la đen 70% cùng bơ lạt và hạnh nhân rang.', 'photo-1607958996333-41aef7caefaa', 6, 39000, ['CAFFEINE_FREE'], ['SWEET', 'STRONG'], 0, 4.8, 79, 60, []),
  makeProduct(50, 'Bánh sừng bò phô mai', 'banh-sung-bo-pho-mai', 'Croissant bơ Pháp ngàn lớp kèm nhân phô mai tan chảy.', 'Bánh nướng mới mỗi sáng, vỏ giòn xốp thơm bơ kết hợp nhân phô mai béo.', 'photo-1509440159596-0249088772ff', 6, 36000, ['CAFFEINE_FREE'], ['CREAMY'], 0, 4.8, 102, 60, []),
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

