import { API_URL } from '@/lib/config';
import { useAuthStore } from '@/store/authStore';
import { refreshSession } from '@/api/http';
import type { RealtimeEvent } from '@/types/api';

export interface SseMessage { id?: string; event: string; data: string }

/** Backoff 1,2,4,8,16,30,30… giây (attempt bắt đầu từ 0). */
export function backoffDelay(attempt: number): number {
  return Math.min(30, 2 ** Math.max(0, attempt)) * 1000;
}
export const POLL_AFTER_FAILURES = 3;
export const POLL_INTERVAL_MS = 5000;

/** Bộ phân tích SSE tăng dần (chunk có thể cắt giữa dòng). */
export function createSseParser(onMessage: (m: SseMessage) => void) {
  let buf = '';
  let id: string | undefined; let event = ''; let data: string[] = [];
  const flush = () => {
    if (data.length) onMessage({ id, event: event || 'message', data: data.join('\n') });
    event = ''; data = [];
  };
  return {
    push(chunk: string) {
      buf += chunk;
      let idx: number;
      while ((idx = buf.search(/\r\n|\n|\r/)) >= 0) {
        const m = /^(\r\n|\n|\r)/.exec(buf.slice(idx))!;
        const line = buf.slice(0, idx);
        buf = buf.slice(idx + m[0].length);
        if (line === '') { flush(); continue; }
        if (line.startsWith(':')) continue; // keepalive/comment
        const c = line.indexOf(':');
        const field = c < 0 ? line : line.slice(0, c);
        let value = c < 0 ? '' : line.slice(c + 1);
        if (value.startsWith(' ')) value = value.slice(1);
        if (field === 'event') event = value;
        else if (field === 'data') data.push(value);
        else if (field === 'id') id = value;
      }
    },
  };
}

export interface RealtimeHandlers {
  onEvent: (e: RealtimeEvent) => void;
  /** Gọi sau mỗi lần (nối lại) thành công → refetch dữ liệu màn hình. */
  onConnected: () => void;
  /** Polling 5s khi SSE lỗi liên tiếp. */
  onPoll: () => void;
  onState?: (s: 'connecting' | 'open' | 'polling' | 'closed') => void;
}

export function startRealtime(h: RealtimeHandlers): () => void {
  let stopped = false;
  let attempt = 0;
  let failures = 0;
  let pollTimer: ReturnType<typeof setInterval> | null = null;
  let retryTimer: ReturnType<typeof setTimeout> | null = null;
  let ctrl: AbortController | null = null;

  const startPolling = () => {
    if (pollTimer) return;
    h.onState?.('polling');
    pollTimer = setInterval(h.onPoll, POLL_INTERVAL_MS);
  };
  const stopPolling = () => { if (pollTimer) { clearInterval(pollTimer); pollTimer = null; } };

  const scheduleRetry = () => {
    if (stopped) return;
    failures += 1;
    if (failures >= POLL_AFTER_FAILURES) startPolling();
    const d = backoffDelay(attempt++);
    retryTimer = setTimeout(connect, d);
  };

  async function connect() {
    if (stopped) return;
    const token = useAuthStore.getState().accessToken;
    if (!token) return;
    ctrl = new AbortController();
    h.onState?.(pollTimer ? 'polling' : 'connecting');
    try {
      const res = await fetch(`${API_URL}/realtime/stream`, {
        headers: { Authorization: `Bearer ${token}`, Accept: 'text/event-stream', 'Cache-Control': 'no-cache' },
        signal: ctrl.signal,
      });
      if (res.status === 401 || res.status === 403) {
        const ok = await refreshSession();
        if (ok && !stopped) { return void connect(); }
        throw new Error('auth');
      }
      if (!res.ok || !res.body) throw new Error(`HTTP ${res.status}`);
      failures = 0; attempt = 0; stopPolling();
      h.onState?.('open');
      h.onConnected();
      const reader = res.body.getReader();
      const dec = new TextDecoder();
      const parser = createSseParser((m) => {
        try { h.onEvent({ type: m.event, data: JSON.parse(m.data) } as RealtimeEvent); } catch { /* bỏ qua */ }
      });
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        parser.push(dec.decode(value, { stream: true }));
      }
      // server đóng luồng (vd token hết hạn) → refresh rồi nối lại
      if (!stopped) { await refreshSession(); scheduleRetryQuick(); }
    } catch {
      if (!stopped) scheduleRetry();
    }
  }
  // sau khi luồng đóng bình thường nối lại ngay (sau backoff đầu tiên)
  function scheduleRetryQuick() { retryTimer = setTimeout(connect, backoffDelay(0)); }

  connect();
  return () => {
    stopped = true;
    stopPolling();
    if (retryTimer) clearTimeout(retryTimer);
    ctrl?.abort();
    h.onState?.('closed');
  };
}
