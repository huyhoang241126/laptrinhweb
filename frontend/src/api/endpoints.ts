import { api } from './http';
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
  branch: (id = 1) => api.get<T.Branch>(`/store/branches/${id}`, undefined, { auth: false }),
  updateBranch: (id: number, b: T.BranchInput) => api.put<T.Branch>(`/store/branches/${id}`, b),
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
};

export const paymentApi = {
  pay: (orderId: number, b: T.PayRequest, key?: string) => api.post<T.Payment>(`/payments/orders/${orderId}/pay`, b, idem(key)),
  list: (orderId: number) => api.get<T.Payment[]>(`/payments/orders/${orderId}`),
  vietqr: (orderId: number) => api.get<T.VietQrPayload>(`/payments/orders/${orderId}/vietqr`),
  confirmVietqr: (orderId: number, reference: string, key?: string) => api.post<T.Payment>(`/payments/orders/${orderId}/vietqr/confirm`, { reference }, idem(key)),
  simulateVietqr: (orderId: number) => api.post<T.Payment>(`/payments/mock/vietqr/${orderId}/simulate`, {}),
  invoice: (orderId: number) => api.get<T.Invoice>(`/payments/orders/${orderId}/invoice`),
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
