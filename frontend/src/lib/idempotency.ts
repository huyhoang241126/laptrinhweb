export function uuid(): string {
  if (typeof crypto !== 'undefined' && 'randomUUID' in crypto) return crypto.randomUUID();
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    return (c === 'x' ? r : (r & 0x3) | 0x8).toString(16);
  });
}

/**
 * Giữ cùng một Idempotency-Key cho cùng một body (bấm lặp / thử lại mạng),
 * đổi key khi body đổi, và reset sau khi thành công.
 */
export function createIdempotencyStore() {
  let lastBody: string | null = null;
  let lastKey: string | null = null;
  return {
    keyFor(body: unknown): string {
      const s = JSON.stringify(body ?? null);
      if (lastKey && s === lastBody) return lastKey;
      lastBody = s;
      lastKey = uuid();
      return lastKey;
    },
    reset() { lastBody = null; lastKey = null; },
  };
}
