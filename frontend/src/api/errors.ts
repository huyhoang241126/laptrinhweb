import type { ErrorCode, ErrorResponse } from '@/types/api';
import { messageForCode } from '@/lib/errorMessages';

export class ApiError extends Error {
  status: number;
  code: ErrorCode | 'NETWORK_ERROR';
  fieldErrors: { field: string; message: string }[];
  details: Record<string, unknown> | null;
  traceId: string;
  retryAfter?: number;
  constructor(status: number, code: ErrorCode | 'NETWORK_ERROR', serverMessage: string | undefined, opts: Partial<Pick<ApiError, 'fieldErrors' | 'details' | 'traceId' | 'retryAfter'>> = {}) {
    super(messageForCode(code, serverMessage));
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.fieldErrors = opts.fieldErrors ?? [];
    this.details = opts.details ?? null;
    this.traceId = opts.traceId ?? '';
    this.retryAfter = opts.retryAfter;
  }
  get isFeatureUnavailable() { return this.status === 503 && this.code === 'FEATURE_UNAVAILABLE'; }
}

export function fromErrorResponse(status: number, body: Partial<ErrorResponse> | null, headers?: { retryAfter?: number; traceId?: string }): ApiError {
  const fallback: ErrorCode = status === 401 ? 'UNAUTHORIZED' : status === 403 ? 'PERMISSION_DENIED' : status === 404 ? 'NOT_FOUND' : status === 429 ? 'RATE_LIMITED' : status === 503 ? 'SERVICE_UNAVAILABLE' : status === 400 ? 'VALIDATION_FAILED' : 'INTERNAL_ERROR';
  return new ApiError(status, (body?.code as ErrorCode) ?? fallback, body?.message, {
    fieldErrors: body?.fieldErrors ?? [], details: body?.details ?? null,
    traceId: body?.traceId ?? headers?.traceId, retryAfter: headers?.retryAfter,
  });
}

export function errMsg(e: unknown): string {
  if (e instanceof ApiError) return e.message;
  if (e instanceof Error) return e.message;
  return 'Đã có lỗi xảy ra.';
}
export const isApiError = (e: unknown): e is ApiError => e instanceof ApiError;
