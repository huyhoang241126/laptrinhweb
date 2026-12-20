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

let nextId = 500;
const genId = () => ++nextId;

// Simple in-memory session & cart state
const sessions = new Map<string, MockUser>();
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

export const handlers = [
  // System features
  http.get(`${API}/system/features`, () =>
    HttpResponse.json<T.SystemFeatures>({
      services: { gateway: 'UP', catalog: 'UP', order: 'UP', store: 'UP', payment: 'UP' },
      features: {
        kds: true, payments: true, refunds: false, shifts: false, delivery: false,
        inventory: false, loyalty: false, vouchers: false, reviews: false, crm: false,
        reports: false, finance: false, audit: false, hr: false, groupOrder: false,
        quiz: false, reservations: false, multiBranch: false,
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

  http.get(`${API}/users/me/addresses`, () => HttpResponse.json(mockAddresses)),
  http.post(`${API}/users/me/addresses`, async ({ request }) => {
    const b = (await request.json()) as Omit<T.Address, 'id'>;
    const created: T.Address = { ...b, id: genId() };
    mockAddresses.push(created);
    return HttpResponse.json(created, { status: 201 });
  }),
  http.put(`${API}/users/me/addresses/:id`, async ({ params, request }) => {
    const id = Number(params.id);
    const b = (await request.json()) as Omit<T.Address, 'id'>;
    const idx = mockAddresses.findIndex((a) => a.id === id);
    if (idx < 0) return errRes(404, 'NOT_FOUND', 'Không tìm thấy địa chỉ.');
    mockAddresses[idx] = { ...b, id };
    return HttpResponse.json(mockAddresses[idx]);
  }),
  http.delete(`${API}/users/me/addresses/:id`, ({ params }) => {
    const idx = mockAddresses.findIndex((a) => a.id === Number(params.id));
    if (idx >= 0) mockAddresses.splice(idx, 1);
    return new HttpResponse(null, { status: 204 });
  }),
  http.put(`${API}/users/me/addresses/:id/default`, ({ params }) => {
    const id = Number(params.id);
    for (const a of mockAddresses) a.isDefault = a.id === id;
    const target = mockAddresses.find((a) => a.id === id);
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

  http.post(`${API}/products/:id/image`, ({ params }) => {
    const p = mockProducts.find((x) => x.id === Number(params.id));
    const imageUrl = `https://images.unsplash.com/photo-1509042239860-f550ce710b93?w=400&sig=${params.id}`;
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
    const sp = new URL(request.url).searchParams;
    const st = sp.get('status');
    const list = st ? mockOrders.filter((o) => o.status === st) : mockOrders;
    return HttpResponse.json<T.Page<T.OrderSummary>>({
      content: list.map(toOrderSummary), page: 0, size: 20, totalElements: list.length, totalPages: 1,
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
];

