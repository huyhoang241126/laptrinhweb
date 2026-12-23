import { API_URL } from '@/lib/config';
import { uuid } from '@/lib/idempotency';
import { useAuthStore } from '@/store/authStore';
import { useBranchStore } from '@/store/branchStore';
import type { AuthTokens, ErrorResponse } from '@/types/api';
import { ApiError, fromErrorResponse } from './errors';

export interface ReqOpts {
  params?: Record<string, unknown>;
  body?: unknown;
  /** true = sinh UUID mới; string = dùng key do caller giữ (xem createIdempotencyStore) */
  idempotencyKey?: boolean | string;
  auth?: boolean;
  formData?: FormData;
  signal?: AbortSignal;
  responseType?: 'json' | 'blob';
  headers?: Record<string, string>;
}

export function buildQuery(params?: Record<string, unknown>): string {
  if (!params) return '';
  const sp = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) {
    if (v === undefined || v === null || v === '') continue;
    sp.set(k, Array.isArray(v) ? v.join(',') : String(v));
  }
  const s = sp.toString();
  return s ? `?${s}` : '';
}

function forceLogout() {
  const wasGuest = useAuthStore.getState().user?.role === 'GUEST';
  useAuthStore.getState().logout();
  if (typeof window !== 'undefined' && !window.location.pathname.startsWith('/login') && !window.location.pathname.startsWith('/t/')) {
    window.location.assign(wasGuest ? '/' : '/login?expired=1');
  }
}

let refreshing: Promise<boolean> | null = null;
/** Single-flight refresh. GUEST không có refresh token → false. */
export function refreshSession(): Promise<boolean> {
  if (refreshing) return refreshing;
  const { refreshToken, user } = useAuthStore.getState();
  if (!refreshToken || user?.role === 'GUEST') return Promise.resolve(false);
  refreshing = (async () => {
    try {
      const res = await fetch(`${API_URL}/auth/refresh`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Correlation-Id': uuid() },
        body: JSON.stringify({ refreshToken }),
      });
      if (!res.ok) return false;
      const tokens = (await res.json()) as AuthTokens;
      const curUser = useAuthStore.getState().user;
      let nextUser = curUser ?? undefined;
      if (curUser && tokens.accessToken.split('.').length === 3) {
        try {
          const payload = JSON.parse(atob(tokens.accessToken.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')));
          if (Array.isArray(payload.perms)) nextUser = { ...curUser, perms: payload.perms };
        } catch { /* non-JWT or opaque token */ }
      }
      useAuthStore.getState().setTokens(tokens, nextUser);
      return true;
    } catch {
      return false;
    } finally {
      setTimeout(() => { refreshing = null; }, 0);
    }
  })();
  return refreshing;
}

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));

export async function request<T>(method: string, path: string, opts: ReqOpts = {}): Promise<T> {
  const idemKey = opts.idempotencyKey === true ? uuid() : typeof opts.idempotencyKey === 'string' ? opts.idempotencyKey : undefined;
  const correlationId = uuid();
  const url = `${API_URL}${path}${buildQuery(opts.params)}`;

  const doFetch = async (): Promise<Response> => {
    const accept = opts.responseType === 'blob' ? 'text/csv, application/json, */*' : 'application/json';
    const branchId = useBranchStore.getState().branchId;
    const headers: Record<string, string> = {
      Accept: accept,
      'X-Correlation-Id': correlationId,
      'X-Branch-Id': String(branchId),
      ...opts.headers,
    };
    const token = useAuthStore.getState().accessToken;
    if (token && opts.auth !== false) headers.Authorization = `Bearer ${token}`;
    if (idemKey) headers['Idempotency-Key'] = idemKey;
    let body: BodyInit | undefined;
    if (opts.formData) body = opts.formData;
    else if (opts.body !== undefined) { headers['Content-Type'] = 'application/json'; body = JSON.stringify(opts.body); }
    try {
      return await fetch(url, { method, headers, body, signal: opts.signal });
    } catch (e) {
      if ((e as Error)?.name === 'AbortError') throw e;
      throw new ApiError(0, 'NETWORK_ERROR', undefined);
    }
  };

  const parseError = async (res: Response): Promise<ApiError> => {
    let body: Partial<ErrorResponse> | null = null;
    try { body = await res.json(); } catch { /* không phải JSON */ }
    const ra = res.headers.get('Retry-After');
    return fromErrorResponse(res.status, body, { retryAfter: ra ? parseInt(ra, 10) : undefined, traceId: res.headers.get('X-Correlation-Id') ?? undefined });
  };

  let res = await doFetch();
  let retriedAuth = false;
  let retried429 = false;
  for (;;) {
    if (res.ok) break;
    const err = await parseError(res);
    if (opts.auth !== false && !retriedAuth && useAuthStore.getState().accessToken &&
        ((res.status === 401 && err.code === 'TOKEN_EXPIRED') || (res.status === 403 && err.code === 'PERMISSION_DENIED'))) {
      retriedAuth = true; // 403: refresh đúng 1 lần rồi thử lại đúng 1 lần
      const ok = await refreshSession();
      if (ok) { res = await doFetch(); continue; }
      if (res.status === 401) { forceLogout(); throw err; }
      throw err;
    }
    if (res.status === 401 && opts.auth !== false && (err.code === 'TOKEN_INVALID' || err.code === 'TOKEN_EXPIRED') && useAuthStore.getState().accessToken) forceLogout();
    if (res.status === 429 && !retried429 && err.retryAfter !== undefined && err.retryAfter <= 5 && method === 'GET') {
      retried429 = true; await sleep(err.retryAfter * 1000); res = await doFetch(); continue;
    }
    throw err;
  }
  if (res.status === 204) return undefined as T;
  if (opts.responseType === 'blob') return (await res.blob()) as T;
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export const api = {
  get: <T>(p: string, params?: Record<string, unknown>, o?: ReqOpts) => request<T>('GET', p, { ...o, params }),
  post: <T>(p: string, body?: unknown, o?: ReqOpts) => request<T>('POST', p, { ...o, body }),
  put: <T>(p: string, body?: unknown, o?: ReqOpts) => request<T>('PUT', p, { ...o, body }),
  patch: <T>(p: string, body?: unknown, o?: ReqOpts) => request<T>('PATCH', p, { ...o, body }),
  del: <T>(p: string, body?: unknown, o?: ReqOpts) => request<T>('DELETE', p, { ...o, body }),
  upload: <T>(p: string, file: File) => { const fd = new FormData(); fd.append('file', file); return request<T>('POST', p, { formData: fd }); },
};
