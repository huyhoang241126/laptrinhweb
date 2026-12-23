import { api, request } from './http';
import type * as T from '@/types/api';

type Q = Record<string, unknown>;
const idem = (key?: string) => ({ idempotencyKey: key ?? true });

export const authApi = {
  register: (b: { fullName: string; email: string; phone: string; password: string }) => api.post<T.AuthResponse>('/auth/register', b, { auth: false }),
  login: (b: { identifier: string; password: string }) => api.post<T.AuthResponse>('/auth/login', b, { auth: false }),
  guest: (tableToken: string) => api.post<T.AuthResponse>('/auth/guest', { tableToken }, { auth: false }),
  logout: (refreshToken: string | null) => api.post<void>('/auth/logout', { refreshToken }),
  me: () => api.get<T.UserProfile>('/users/me'),
  updateMe: (b: { fullName: string; phone: string | null; birthday: string | null; dietaryPrefs: T.DietaryTag[] }) => api.put<T.UserProfile>('/users/me', b),
  changePassword: (b: { oldPassword: string; newPassword: string }) => api.put<void>('/users/me/password', b),
  addresses: () => api.get<T.Address[]>('/users/me/addresses'),
  createAddress: (b: Omit<T.Address, 'id'>) => api.post<T.Address>('/users/me/addresses', b),
  updateAddress: (id: number, b: Omit<T.Address, 'id'>) => api.put<T.Address>(`/users/me/addresses/${id}`, b),
  deleteAddress: (id: number) => api.del<void>(`/users/me/addresses/${id}`),
  setDefaultAddress: (id: number) => api.put<T.Address>(`/users/me/addresses/${id}/default`),
  lookupCustomer: (phone: string) => api.get<T.CustomerLookup>('/staff/customers/lookup', { phone }),
};

export const systemApi = { features: () => api.get<T.SystemFeatures>('/system/features', undefined, { auth: false }) };

export const catalogApi = {
  categories: (includeInactive = false) => api.get<T.Category[]>('/categories', { includeInactive }),
  products: (q: Q) => api.get<T.Page<T.ProductSummary>>('/products', q),
  product: (id: number) => api.get<T.Product>(`/products/${id}`),
  popular: (limit = 8) => api.get<T.ProductSummary[]>('/recommendations/popular', { limit }),
  similar: (id: number, limit = 4) => api.get<T.ProductSummary[]>(`/recommendations/similar/${id}`, { limit }),
  createProduct: (b: T.ProductInput) => api.post<T.Product>('/products', b),
  updateProduct: (id: number, b: T.ProductInput) => api.put<T.Product>(`/products/${id}`, b),
  deleteProduct: (id: number) => api.del<void>(`/products/${id}`),
  uploadImage: (id: number, f: File) => api.upload<{ imageUrl: string }>(`/products/${id}/image`, f),
  setAvailable: (id: number, available: boolean) => api.patch<T.ProductSummary>(`/products/${id}/availability`, { available }),
  setOptionAvailable: (id: number, available: boolean) => api.patch<T.Option>(`/options/${id}/availability`, { available }),
  saveCategory: (c: Partial<T.Category> & { name: string }) => c.id ? api.put<T.Category>(`/categories/${c.id}`, c) : api.post<T.Category>('/categories', c),
  deleteCategory: (id: number) => api.del<void>(`/categories/${id}`),
  optionGroups: () => api.get<T.OptionGroup[]>('/option-groups'),
  saveOptionGroup: (id: number | null, b: T.OptionGroupInput) => id ? api.put<T.OptionGroup>(`/option-groups/${id}`, b) : api.post<T.OptionGroup>('/option-groups', b),
  deleteOptionGroup: (id: number) => api.del<void>(`/option-groups/${id}`),
};

export const cartApi = {
  get: () => api.get<T.Cart>('/cart'),
  add: (l: T.CartLineInput) => api.post<T.Cart>('/cart/items', l),
  update: (key: string, b: { quantity: number; selections: T.OptionSelection[]; note: string | null }) => api.put<T.Cart>(`/cart/items/${key}`, b),
  remove: (key: string) => api.del<T.Cart>(`/cart/items/${key}`),
  clear: () => api.del<T.Cart>('/cart'),
};

export const orderApi = {
  quote: (b: T.CreateOrderRequest) => api.post<T.PriceQuote>('/orders/quote', b),
  create: (b: T.CreateOrderRequest, key?: string) => api.post<T.Order>('/orders', b, idem(key)),
  mine: (q: Q) => api.get<T.Page<T.OrderSummary>>('/orders/me', q),
  get: (id: number) => api.get<T.Order>(`/orders/${id}`),
  cancel: (id: number, reason: string) => api.post<T.Order>(`/orders/${id}/cancel`, { reason }),
  cancelRequest: (id: number, reason: string) => api.post<void>(`/orders/${id}/cancel-request`, { reason }),
  reorder: (id: number) => api.post<T.ReorderResult>(`/orders/${id}/reorder`),
};

export const staffApi = {
  orders: (q: Q) => api.get<T.Page<T.OrderSummary>>('/staff/orders', q),
  inbox: () => api.get<T.Order[]>('/staff/orders/inbox'),
  create: (b: T.CreateOrderRequest, key?: string) => api.post<T.Order>('/staff/orders', b, idem(key)),
  addItems: (id: number, items: T.CartLineInput[]) => api.post<T.Order>(`/staff/orders/${id}/items`, { items }),
  voidItem: (id: number, itemId: number, reason: string) => api.del<T.Order>(`/staff/orders/${id}/items/${itemId}`, { reason }),
  confirm: (id: number, etaMinutes: number | null) => api.post<T.Order>(`/staff/orders/${id}/confirm`, { etaMinutes }),
  reject: (id: number, reason: string) => api.post<T.Order>(`/staff/orders/${id}/reject`, { reason }),
  cancel: (id: number, reason: string, approvalCode: string | null) => api.post<T.Order>(`/staff/orders/${id}/cancel`, { reason, approvalCode }),
  setStatus: (id: number, to: 'DELIVERING' | 'COMPLETED') => api.post<T.Order>(`/staff/orders/${id}/status`, { to }),
  labels: (id: number) => api.get<T.CupLabel[]>(`/staff/orders/${id}/labels`),
  kdsTickets: () => api.get<T.KdsTicket[]>('/kds/tickets'),
  kdsItem: (itemId: number, to: T.PrepStatus) => api.post<T.KdsTicket>(`/kds/items/${itemId}/status`, { to }),
  bump: (orderId: number) => api.post<T.KdsTicket>(`/kds/orders/${orderId}/bump`),
};

export const storeApi = {
  branches: () => api.get<T.Branch[]>('/store/branches', undefined, { auth: false }),
  branch: (id = 1) => api.get<T.Branch>(`/store/branches/${id}`, undefined, { auth: false }),
  createBranch: (b: T.BranchInput) => api.post<T.Branch>('/store/branches', b),
  updateBranch: (id: number, b: T.BranchInput) => api.put<T.Branch>(`/store/branches/${id}`, b),
  deliveryQuote: (lat: number, lng: number, subtotal: number) =>
    api.get<T.DeliveryQuote>('/store/delivery-quote', { lat, lng, subtotal }),
  pickupSlots: (date: string) => api.get<T.PickupSlot[]>('/store/pickup-slots', { date }, { auth: false }),
  landing: (qrToken: string) => api.get<T.TableLanding>(`/store/tables/by-token/${encodeURIComponent(qrToken)}`, undefined, { auth: false }),
  mine: () => api.get<T.DiningTable>('/store/tables/mine'),
  tables: () => api.get<T.DiningTable[]>('/store/tables'),
  saveTable: (id: number | null, b: { name: string; zone: string; seats: number; x: number; y: number }) => id ? api.put<T.DiningTable>(`/store/tables/${id}`, b) : api.post<T.DiningTable>('/store/tables', b),
  deleteTable: (id: number) => api.del<void>(`/store/tables/${id}`),
  layout: (positions: { id: number; x: number; y: number }[]) => api.put<T.DiningTable[]>('/store/tables/layout', { positions }),
  qr: (id: number) => api.get<T.TableQr>(`/store/tables/${id}/qr`),
  rotateQr: (id: number) => api.post<T.TableQr>(`/store/tables/${id}/qr/rotate`),
  seat: (id: number) => api.post<T.DiningTable>(`/store/tables/${id}/seat`),
  requestBill: (id: number) => api.post<T.DiningTable>(`/store/tables/${id}/request-bill`),
  release: (id: number) => api.post<T.DiningTable>(`/store/tables/${id}/release`),
  move: (id: number, toTableId: number) => api.post<T.DiningTable>(`/store/tables/${id}/move`, { toTableId }),
  merge: (id: number, withTableIds: number[]) => api.post<T.DiningTable>(`/store/tables/${id}/merge`, { withTableIds }),
  unmerge: (id: number) => api.post<T.DiningTable[]>(`/store/tables/${id}/unmerge`),
  reservationsAvailability: (date: string, partySize: number) =>
    api.get<T.ReservationSlot[]>('/store/reservations/availability', { date, partySize }, { auth: false }),
  createReservation: (b: { customerName: string; phone: string; partySize: number; startAt: string; durationMinutes?: number; note?: string | null }) =>
    api.post<T.Reservation>('/store/reservations', b),
  myReservations: () => api.get<T.Reservation[]>('/store/reservations/mine'),
  cancelMyReservation: (id: number) => api.del<void>(`/store/reservations/${id}`),
  staffReservations: (q?: Q) => api.get<T.Reservation[]>('/store/reservations', q),
  confirmReservation: (id: number, tableId?: number | null) =>
    api.post<T.Reservation>(`/store/reservations/${id}/confirm`, tableId !== undefined ? { tableId } : {}),
  seatReservation: (id: number, tableId?: number | null) =>
    api.post<T.Reservation>(`/store/reservations/${id}/seat`, tableId !== undefined ? { tableId } : {}),
  cancelReservation: (id: number, reason?: string) =>
    api.post<T.Reservation>(`/store/reservations/${id}/cancel`, reason ? { reason } : {}),
  noShowReservation: (id: number) => api.post<T.Reservation>(`/store/reservations/${id}/no-show`, {}),
};

export const paymentApi = {
  pay: (orderId: number, b: T.PayRequest, key?: string) => api.post<T.Payment>(`/payments/orders/${orderId}/pay`, b, idem(key)),
  list: (orderId: number) => api.get<T.Payment[]>(`/payments/orders/${orderId}`),
  vietqr: (orderId: number) => api.get<T.VietQrPayload>(`/payments/orders/${orderId}/vietqr`),
  confirmVietqr: (orderId: number, reference: string, key?: string) => api.post<T.Payment>(`/payments/orders/${orderId}/vietqr/confirm`, { reference }, idem(key)),
  simulateVietqr: (orderId: number) => api.post<T.Payment>(`/payments/mock/vietqr/${orderId}/simulate`, {}),
  invoice: (orderId: number) => api.get<T.Invoice>(`/payments/orders/${orderId}/invoice`),
  bills: (orderId: number) => api.get<T.Bill[]>(`/payments/orders/${orderId}/bills`),
  splitBills: (orderId: number, groups: { label: string; orderItemIds: number[] }[]) =>
    api.post<T.Bill[]>(`/payments/orders/${orderId}/split`, { groups }),
};
export const paymentsApi = paymentApi;

export const shiftsApi = {
  open: (openingFloat: number) => api.post<T.CashShift>('/shifts/open', { openingFloat }),
  current: () => api.get<T.CashShift | null>('/shifts/current'),
  close: (countedCash: number, note?: string | null) =>
    api.post<T.CashShift>('/shifts/current/close', { countedCash, note: note ?? null }),
  drawerOpen: (reason: string) => api.post<void>('/shifts/current/drawer-open', { reason }),
  list: (q?: Q) => api.get<T.Page<T.CashShift>>('/shifts', q),
  get: (id: number) => api.get<T.CashShift>(`/shifts/${id}`),
};

export const refundsApi = {
  request: (b: { orderId: number; amount: number; reason: string }) => api.post<T.Refund>('/refunds/request', b),
  mine: () => api.get<T.Refund[]>('/refunds/mine'),
  list: (q?: Q) => api.get<T.Page<T.Refund>>('/refunds', q),
  create: (
    b: { orderId: number; amount: number; reason: string; method?: T.PaymentMethod; approvalCode?: string | null },
    key?: string,
  ) => api.post<T.Refund>('/refunds', b, idem(key)),
  approve: (id: number, decisionNote?: string | null) =>
    api.post<T.Refund>(`/refunds/${id}/approve`, { decisionNote: decisionNote ?? null }),
  reject: (id: number, decisionNote?: string | null) =>
    api.post<T.Refund>(`/refunds/${id}/reject`, { decisionNote: decisionNote ?? null }),
};

export const inventoryApi = {
  ingredients: (q?: Q) => api.get<T.Ingredient[]>('/inventory/ingredients', q),
  createIngredient: (b: { name: string; unit: T.Ingredient['unit']; minLevel: number; avgCost?: number }) =>
    api.post<T.Ingredient>('/inventory/ingredients', b),
  updateIngredient: (id: number, b: Partial<Pick<T.Ingredient, 'name' | 'unit' | 'minLevel' | 'avgCost'>>) =>
    api.put<T.Ingredient>(`/inventory/ingredients/${id}`, b),
  deleteIngredient: (id: number) => api.del<void>(`/inventory/ingredients/${id}`),
  batches: (id: number) => api.get<T.StockBatch[]>(`/inventory/ingredients/${id}/batches`),
  suppliers: () => api.get<T.Supplier[]>('/inventory/suppliers'),
  createSupplier: (b: Omit<T.Supplier, 'id'>) => api.post<T.Supplier>('/inventory/suppliers', b),
  updateSupplier: (id: number, b: Omit<T.Supplier, 'id'>) => api.put<T.Supplier>(`/inventory/suppliers/${id}`, b),
  receipts: (q?: Q) => api.get<T.StockReceipt[]>('/inventory/receipts', q),
  createReceipt: (b: { supplierId: number; lines: T.ReceiptLine[]; note?: string | null }) =>
    api.post<T.StockReceipt>('/inventory/receipts', b),
  stocktakes: (q?: Q) => api.get<T.Stocktake[]>('/inventory/stocktakes', q),
  createStocktake: (b: { lines: { ingredientId: number; countedQty: number }[]; note?: string | null }) =>
    api.post<T.Stocktake>('/inventory/stocktakes', b),
  confirmStocktake: (id: number) => api.post<T.Stocktake>(`/inventory/stocktakes/${id}/confirm`, {}),
  waste: (b: { ingredientId: number; quantity: number; reason: 'EXPIRED' | 'SPILLED' | 'DAMAGED' | 'OTHER'; note?: string | null }) =>
    api.post<T.StockMovement>('/inventory/waste', b),
  getRecipe: (productId: number) => api.get<T.Recipe>(`/inventory/recipes/${productId}`),
  saveRecipe: (productId: number, b: { lines: T.RecipeLine[]; optionAdjustments: T.RecipeAdjustment[] }) =>
    api.put<T.Recipe>(`/inventory/recipes/${productId}`, b),
  movements: (q?: Q) => api.get<T.Page<T.StockMovement>>('/inventory/movements', q),
  alerts: (acknowledged?: boolean) =>
    api.get<T.InventoryAlert[]>('/inventory/alerts', acknowledged === undefined ? undefined : { acknowledged }),
  ackAlert: (id: number) => api.post<T.InventoryAlert>(`/inventory/alerts/${id}/ack`, {}),
  variance: (from: string, to: string) => api.get<T.VarianceRow[]>('/inventory/variance', { from, to }),
};

export const loyaltyApi = {
  me: () => api.get<T.LoyaltyAccount>('/loyalty/me'),
  history: (q?: Q) => api.get<T.Page<T.PointsEntry>>('/loyalty/me/history', q),
  rewards: () => api.get<T.Reward[]>('/loyalty/rewards'),
  redeem: (id: number) => api.post<T.Voucher>(`/loyalty/rewards/${id}/redeem`, {}),
};

export const vouchersApi = {
  mine: () => api.get<T.Voucher[]>('/vouchers/mine'),
  validate: (b: { code: string; subtotal: number; channel: T.OrderChannel }) =>
    api.post<T.VoucherValidation>('/vouchers/validate', b),
  list: (q?: Q) => api.get<T.Voucher[]>('/vouchers', q),
  create: (b: T.VoucherInput) => api.post<T.Voucher>('/vouchers', b),
  update: (id: number, b: T.VoucherInput) => api.put<T.Voucher>(`/vouchers/${id}`, b),
  toggleActive: (id: number, active: boolean) => api.patch<T.Voucher>(`/vouchers/${id}/active`, { active }),
  adminRewards: () => api.get<T.Reward[]>('/admin/rewards'),
  createReward: (b: Omit<T.Reward, 'id'>) => api.post<T.Reward>('/admin/rewards', b),
  updateReward: (id: number, b: Omit<T.Reward, 'id'>) => api.put<T.Reward>(`/admin/rewards/${id}`, b),
};

export const reviewsApi = {
  create: (formData: FormData) => request<T.Review>('POST', '/reviews', { formData }),
  list: (productId?: number, page = 0, size = 10) =>
    api.get<T.Page<T.Review>>('/reviews', { productId, page, size }, { auth: false }),
  mine: () => api.get<T.Review[]>('/reviews/mine'),
  adminList: (q?: Q) => api.get<T.Page<T.Review>>('/admin/reviews', q),
  reply: (id: number, reply: string) => api.post<T.Review>(`/admin/reviews/${id}/reply`, { reply }),
  setHidden: (id: number, hidden: boolean) => api.patch<T.Review>(`/admin/reviews/${id}/hidden`, { hidden }),
  cases: (q?: Q) => api.get<T.ReviewCase[]>('/admin/review-cases', q),
  updateCase: (id: number, b: { status: T.ReviewCase['status']; resolutionNote?: string | null }) =>
    api.patch<T.ReviewCase>(`/admin/review-cases/${id}`, b),
};

export const crmApi = {
  customers: (q?: Q) => api.get<T.Page<T.CustomerStat>>('/crm/customers', q),
  segments: () => api.get<Record<'NEW' | 'RETURNING' | 'INACTIVE', number>>('/crm/segments'),
  settings: () => api.get<T.MarketingSettings>('/crm/settings'),
  updateSettings: (b: T.MarketingSettings) => api.put<T.MarketingSettings>('/crm/settings', b),
  campaigns: () => api.get<T.Campaign[]>('/crm/campaigns'),
  createCampaign: (b: { name: string; segment: T.Campaign['segment']; voucherId: number | null; message: string }) =>
    api.post<T.Campaign>('/crm/campaigns', b),
  sendCampaign: (id: number) => api.post<T.Campaign>(`/crm/campaigns/${id}/send`, {}),
};

export const auditApi = {
  list: (q?: Q) => api.get<T.Page<T.AuditEntry>>('/audit-logs', q),
  get: (id: number) => api.get<T.AuditEntry>(`/audit-logs/${id}`),
};

export const groupOrdersApi = {
  create: (b: { channel: T.OrderChannel; tableToken?: string | null }) => api.post<T.GroupOrder>('/group-orders', b),
  get: (code: string) => api.get<T.GroupOrder>(`/group-orders/${encodeURIComponent(code)}`, undefined, { auth: false }),
  join: (code: string, displayName: string) =>
    api.post<{ participantToken: string; group: T.GroupOrder }>(
      `/group-orders/${encodeURIComponent(code)}/join`,
      { displayName },
      { auth: false },
    ),
  putItem: (code: string, token: string, body: T.CartLineInput) =>
    api.put<T.GroupOrder>(`/group-orders/${encodeURIComponent(code)}/items`, body, {
      auth: false,
      headers: { 'X-Participant-Token': token },
    }),
  deleteItem: (code: string, token: string, itemKey: string) =>
    api.del<T.GroupOrder>(`/group-orders/${encodeURIComponent(code)}/items/${encodeURIComponent(itemKey)}`, undefined, {
      auth: false,
      headers: { 'X-Participant-Token': token },
    }),
  lock: (code: string) => api.post<T.GroupOrder>(`/group-orders/${encodeURIComponent(code)}/lock`, {}),
  checkout: (code: string, body: Partial<T.CreateOrderRequest>, idemKey?: string) =>
    api.post<T.Order>(`/group-orders/${encodeURIComponent(code)}/checkout`, body, idem(idemKey)),
};

export const quizApi = {
  questions: () => api.get<{ questions: T.QuizQuestion[] }>('/quiz', undefined, { auth: false }),
  submit: (answers: Record<string, string>) => api.post<T.QuizResult>('/quiz/answers', { answers }),
};

export const hrApi = {
  staff: () => api.get<T.StaffProfile[]>('/hr/staff'),
  updateStaff: (userId: number, b: Partial<Pick<T.StaffProfile, 'hourlyRate' | 'phone' | 'active'>>) =>
    api.put<T.StaffProfile>(`/hr/staff/${userId}`, b),
  schedule: (q?: Q) => api.get<T.ScheduleSlot[]>('/hr/schedule', q),
  createSchedule: (b: { userId: number; date: string; start: string; end: string; position: T.Role }) =>
    api.post<T.ScheduleSlot>('/hr/schedule', b),
  updateSchedule: (id: number, b: Partial<Pick<T.ScheduleSlot, 'date' | 'start' | 'end' | 'position' | 'status'>>) =>
    api.put<T.ScheduleSlot>(`/hr/schedule/${id}`, b),
  deleteSchedule: (id: number) => api.del<void>(`/hr/schedule/${id}`),
  swapRequests: (q?: Q) => api.get<T.SwapRequest[]>('/hr/swap-requests', q),
  createSwap: (b: { slotId: number; toUserId?: number | null; reason: string }) =>
    api.post<T.SwapRequest>('/hr/swap-requests', b),
  respondSwap: (id: number, accept: boolean) => api.post<T.SwapRequest>(`/hr/swap-requests/${id}/respond`, { accept }),
  decideSwap: (id: number, approve: boolean) => api.post<T.SwapRequest>(`/hr/swap-requests/${id}/decide`, { approve }),
  checkIn: () => api.post<T.Attendance>('/hr/attendance/check-in', {}),
  checkOut: () => api.post<T.Attendance>('/hr/attendance/check-out', {}),
  attendance: (q?: Q) => api.get<T.Attendance[]>('/hr/attendance', q),
  payroll: (month: string) => api.get<T.PayrollLine[]>('/hr/payroll', { month }),
  finalizePayroll: (month: string) => api.post<T.PayrollLine[]>(`/hr/payroll/${encodeURIComponent(month)}/finalize`, {}),
  myPayroll: (month: string) => api.get<T.PayrollLine>('/hr/payroll/mine', { month }),
};

export const adminApi = {
  staff: () => api.get<T.StaffAccount[]>('/admin/staff'),
  createStaff: (b: Record<string, unknown>) => api.post<T.StaffAccount>('/admin/staff', b),
  updateStaff: (id: number, b: Record<string, unknown>) => api.put<T.StaffAccount>(`/admin/staff/${id}`, b),
  permissions: () => api.get<T.PermissionInfo[]>('/admin/permissions'),
  roles: () => api.get<T.RolePermissions[]>('/admin/roles'),
  setRole: (role: T.Role, permissions: T.Permission[]) => api.put<T.RolePermissions>(`/admin/roles/${role}/permissions`, { permissions }),
  approval: (purpose: T.ApprovalPurpose, orderId: number) => api.post<T.ApprovalCode>('/approvals', { purpose, orderId }),
};

export const reportsApi = {
  overview: (from: string, to: string) => api.get<T.ReportOverview>('/reports/overview', { from, to }),
  dailyRevenue: (from: string, to: string) => api.get<T.DailyPoint[]>('/reports/revenue/daily', { from, to }),
  hourlyRevenue: (from: string, to: string) => api.get<T.HourlyPoint[]>('/reports/revenue/hourly', { from, to }),
  products: (from: string, to: string, sort: T.ReportProductSort = 'top', limit = 10) =>
    api.get<T.ProductStat[]>('/reports/products', { from, to, sort, limit }),
  retention: (from: string, to: string) => api.get<T.Retention>('/reports/retention', { from, to }),
  exportCsv: (type: T.ReportExportType, from: string, to: string) =>
    api.get<Blob>('/reports/export', { type, from, to }, { responseType: 'blob' }),
};
