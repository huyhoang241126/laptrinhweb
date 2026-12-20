import { describe, expect, it } from 'vitest';
import { backoffDelay, createSseParser, POLL_AFTER_FAILURES, POLL_INTERVAL_MS, type SseMessage } from '@/realtime/sse';

describe('SSE backoff & parser', () => {
  it('follows 1, 2, 4, 8, 16, 30, 30s backoff schedule', () => {
    expect(backoffDelay(0)).toBe(1000);
    expect(backoffDelay(1)).toBe(2000);
    expect(backoffDelay(2)).toBe(4000);
    expect(backoffDelay(3)).toBe(8000);
    expect(backoffDelay(4)).toBe(16000);
    expect(backoffDelay(5)).toBe(30000);
    expect(backoffDelay(10)).toBe(30000);
    expect(POLL_AFTER_FAILURES).toBe(3);
    expect(POLL_INTERVAL_MS).toBe(5000);
  });

  it('parses chunked SSE streams and ignores keepalive comments', () => {
    const out: SseMessage[] = [];
    const parser = createSseParser((m) => out.push(m));

    parser.push(': keepalive\n\n');
    parser.push('id: 1\nevent: order.new\nda');
    parser.push('ta: {"id":101}\n\n');

    expect(out).toHaveLength(1);
    expect(out[0]).toEqual({ id: '1', event: 'order.new', data: '{"id":101}' });
  });
});

