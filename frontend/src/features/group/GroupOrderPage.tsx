import { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  CheckCircle2,
  Clock,
  Lock,
  Plus,
  Share2,
  ShoppingCart,
  Trash2,
  Users,
  XCircle,
} from 'lucide-react';
import { toast } from 'sonner';
import { catalogApi, groupOrdersApi } from '@/api/endpoints';
import { errMsg, isApiError } from '@/api/errors';
import { API_URL } from '@/lib/config';
import { formatDateTime, formatVND } from '@/lib/format';
import { useAuthStore } from '@/store/authStore';
import type { CartLineInput, GroupOrder } from '@/types/api';
import { Badge, Button, Card, Empty, Field, Input } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { FeatureGate } from '@/components/ui/FeatureGate';
import { QrCode } from '@/components/ui/QrCanvas';
import { ProductImage } from '@/components/ui/ProductImage';
import { ProductPickerModal } from '@/features/menu/ProductPickerModal';

const vndFormatter = new Intl.NumberFormat('vi-VN');
function formatDongShort(n: number): string {
  return `${vndFormatter.format(Math.round(n))}đ`;
}

export function groupTokenKey(code: string): string {
  return `group_token_${code}`;
}

function readStorage(key: string): string | null {
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}

function writeStorage(key: string, value: string): void {
  try {
    localStorage.setItem(key, value);
  } catch {
    // ignore storage quota / private mode errors
  }
}

export function GroupOrderPage() {
  return (
    <FeatureGate feature="groupOrder" tier={3} title="Đơn nhóm">
      <GroupOrderContent />
    </FeatureGate>
  );
}

function GroupOrderContent() {
  const { code = '' } = useParams();
  const nav = useNavigate();
  const qc = useQueryClient();
  const user = useAuthStore((s) => s.user);

  const [participantToken, setParticipantToken] = useState<string | null>(() =>
    code ? readStorage(groupTokenKey(code)) : null,
  );
  const [myDisplayName, setMyDisplayName] = useState<string>(
    () => (code ? readStorage(`group_name_${code}`) : null) ?? user?.fullName ?? '',
  );
  const [joinName, setJoinName] = useState(user?.fullName ?? '');
  const [sseFallback, setSseFallback] = useState(false);
  const [pickedProductId, setPickedProductId] = useState<number | null>(null);

  useEffect(() => {
    if (!code) return;
    setParticipantToken(readStorage(groupTokenKey(code)));
    const savedName = readStorage(`group_name_${code}`);
    if (savedName) setMyDisplayName(savedName);
  }, [code]);

  const groupQ = useQuery({
    queryKey: ['group-order', code],
    queryFn: () => groupOrdersApi.get(code),
    enabled: !!code,
    retry: false,
    refetchInterval: sseFallback ? 5000 : false,
  });

  const group = groupQ.data;
  const isExpiredError = isApiError(groupQ.error) && groupQ.error.code === 'GROUP_ORDER_EXPIRED';

  // SSE realtime updates with 5s polling fallback
  useEffect(() => {
    if (!code || !group || (group.status !== 'OPEN' && group.status !== 'LOCKED')) return;
    if (typeof EventSource === 'undefined') {
      setSseFallback(true);
      return;
    }

    const streamUrl = `${API_URL}/group-orders/${encodeURIComponent(code)}/stream`;
    let es: EventSource | null = null;
    try {
      es = new EventSource(streamUrl);
      const handleData = (raw: string) => {
        try {
          const parsed = JSON.parse(raw) as GroupOrder | { data?: GroupOrder };
          const next = 'code' in parsed ? parsed : parsed.data;
          if (next && next.code) {
            qc.setQueryData(['group-order', code], next);
          }
        } catch {
          // ignore malformed keepalive
        }
      };
      es.addEventListener('group-order.updated', (ev) => handleData((ev as MessageEvent).data));
      es.onmessage = (ev) => handleData(ev.data);
      es.onerror = () => {
        setSseFallback(true);
        es?.close();
      };
    } catch {
      setSseFallback(true);
    }

    return () => {
      es?.close();
    };
  }, [code, group?.status, qc]);

  const productsQ = useQuery({
    queryKey: ['group-quick-menu'],
    queryFn: () => catalogApi.products({ size: 12 }),
    enabled: group?.status === 'OPEN',
  });

  const hostParticipant = group?.participants.find((p) => p.isHost) ?? null;
  const isHost = useMemo(() => {
    if (!group || !user) return false;
    if (hostParticipant && user.fullName && hostParticipant.displayName === user.fullName) return true;
    return false;
  }, [group, user, hostParticipant]);

  const activeToken = participantToken ?? (isHost ? `ptok-${hostParticipant?.id ?? 'p-host'}` : null);

  const joinMut = useMutation({
    mutationFn: (displayName: string) => groupOrdersApi.join(code, displayName),
    onSuccess: (res, displayName) => {
      writeStorage(groupTokenKey(code), res.participantToken);
      writeStorage(`group_name_${code}`, displayName);
      setParticipantToken(res.participantToken);
      setMyDisplayName(displayName);
      qc.setQueryData(['group-order', code], res.group);
      toast.success(`Chào mừng ${displayName} đã vào nhóm!`);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const addItemMut = useMutation({
    mutationFn: (line: CartLineInput) => groupOrdersApi.putItem(code, activeToken ?? '', line),
    onSuccess: (updated) => {
      qc.setQueryData(['group-order', code], updated);
      setPickedProductId(null);
      toast.success('Đã thêm món vào đơn nhóm');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const deleteItemMut = useMutation({
    mutationFn: (itemKey: string) => groupOrdersApi.deleteItem(code, activeToken ?? '', itemKey),
    onSuccess: (updated) => {
      qc.setQueryData(['group-order', code], updated);
      toast.success('Đã xoá món');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const lockMut = useMutation({
    mutationFn: () => groupOrdersApi.lock(code),
    onSuccess: (updated) => {
      qc.setQueryData(['group-order', code], updated);
      toast.success('Đã khoá đơn nhóm');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const participantSummaries = useMemo(() => {
    if (!group) return [];
    const map = new Map<string, { name: string; isHost: boolean; count: number; total: number }>();
    for (const p of group.participants) {
      map.set(p.displayName, { name: p.displayName, isHost: p.isHost, count: 0, total: 0 });
    }
    for (const item of group.items) {
      const matched = group.participants.find(
        (p) => p.displayName === item.addedBy || p.id === item.addedBy,
      );
      const key = matched?.displayName ?? item.addedBy;
      const cur = map.get(key) ?? { name: key, isHost: false, count: 0, total: 0 };
      cur.count += item.quantity;
      cur.total += item.lineTotal;
      map.set(key, cur);
    }
    return Array.from(map.values());
  }, [group]);

  const fullShareUrl = useMemo(() => {
    if (!group) return '';
    if (group.shareUrl.startsWith('http')) return group.shareUrl;
    const origin = typeof window !== 'undefined' ? window.location.origin : '';
    return `${origin}${group.shareUrl.startsWith('/') ? '' : '/'}${group.shareUrl}`;
  }, [group]);

  const handleShare = async () => {
    if (!fullShareUrl) return;
    if (typeof navigator !== 'undefined' && typeof navigator.share === 'function') {
      try {
        await navigator.share({
          title: `Đơn nhóm Mộc Coffee (${code})`,
          text: 'Cùng chọn món chung tại Mộc Coffee nhé!',
          url: fullShareUrl,
        });
        return;
      } catch {
        // user cancelled or unsupported -> fallback to copy
      }
    }
    try {
      await navigator.clipboard.writeText(fullShareUrl);
      toast.success('Đã sao chép liên kết mời nhóm');
    } catch {
      toast.info(fullShareUrl);
    }
  };

  if (isExpiredError) {
    return <ExpiredGroupScreen code={code} />;
  }

  return (
    <div className="max-w-4xl mx-auto space-y-5">
      <QueryBoundary q={groupQ}>
        {(g) => {
          if (g.status === 'EXPIRED') {
            return <ExpiredGroupScreen code={g.code} />;
          }

          if (g.status === 'CHECKED_OUT') {
            return (
              <Card className="p-8 text-center space-y-4 max-w-lg mx-auto">
                <CheckCircle2 className="w-12 h-12 text-sage mx-auto" />
                <h1 className="font-heading text-2xl font-bold">Đơn nhóm đã được đặt</h1>
                <p className="text-sm text-roast">
                  Đơn nhóm <strong className="font-mono">{g.code}</strong> đã hoàn tất đặt hàng với tổng giá trị{' '}
                  <strong className="tabular-nums">{formatVND(g.subtotal)}</strong>.
                </p>
                <div className="flex justify-center gap-2 pt-2">
                  {g.orderId && (
                    <Link to={`/orders/${g.orderId}`}>
                      <Button>Xem chi tiết đơn hàng</Button>
                    </Link>
                  )}
                  <Link to="/menu">
                    <Button variant="secondary">Về thực đơn</Button>
                  </Link>
                </div>
              </Card>
            );
          }

          if (g.status === 'LOCKED') {
            return (
              <div className="space-y-5">
                <Card className="p-6 text-center space-y-3 border-caramel/30 bg-caramel/5">
                  <Lock className="w-10 h-10 text-caramel mx-auto" />
                  <h1 className="font-heading text-2xl font-bold">Đơn nhóm đã khoá</h1>
                  <p className="text-sm text-roast">
                    Chủ nhóm đã chốt danh sách món cho đơn <strong className="font-mono">{g.code}</strong>. Không thể thêm hoặc xoá món nữa.
                  </p>
                  <div className="pt-2">
                    {isHost ? (
                      <Button onClick={() => nav(`/cart?group=${encodeURIComponent(g.code)}`)}>
                        <ShoppingCart className="w-4 h-4" />Đặt hàng ngay
                      </Button>
                    ) : (
                      <Badge className="bg-roast/15 text-espresso">Chờ chủ nhóm đặt</Badge>
                    )}
                  </div>
                </Card>

                <Card className="p-5 space-y-3">
                  <h2 className="font-heading font-semibold text-lg">Tổng hợp thành viên</h2>
                  <div className="space-y-1.5">
                    {participantSummaries.map((p) => (
                      <div key={p.name} className="text-sm text-espresso">
                        {p.name} · {p.count} món · {formatDongShort(p.total)}
                      </div>
                    ))}
                  </div>
                  <div className="flex justify-between font-heading font-bold pt-3 border-t border-roast/10">
                    <span>Tổng cộng</span>
                    <span className="tabular-nums text-caramel">{formatVND(g.subtotal)}</span>
                  </div>
                </Card>
              </div>
            );
          }

          // OPEN state
          const needsJoin = !activeToken;

          return (
            <div className="space-y-5">
              {/* Header & Share */}
              <Card className="p-5 flex flex-col sm:flex-row gap-5 items-center justify-between">
                <div className="space-y-2 flex-1 min-w-0">
                  <div className="flex items-center gap-2 flex-wrap">
                    <Badge className="bg-sage/20 text-sage">Đang mở</Badge>
                    <span className="text-xs text-roast flex items-center gap-1">
                      <Clock className="w-3.5 h-3.5" />Hết hạn: {formatDateTime(g.expiresAt)}
                    </span>
                  </div>
                  <h1 className="text-2xl font-heading font-bold">
                    Đơn nhóm <span className="font-mono text-caramel">{g.code}</span>
                  </h1>
                  <p className="text-xs text-roast break-all bg-roast/5 rounded-lg px-3 py-1.5 font-mono">
                    {fullShareUrl}
                  </p>
                  <div className="flex flex-wrap gap-2 pt-1">
                    <Button variant="secondary" size="sm" onClick={handleShare}>
                      <Share2 className="w-4 h-4" />Chia sẻ liên kết
                    </Button>
                    {isHost ? (
                      <>
                        <Button
                          variant="secondary"
                          size="sm"
                          loading={lockMut.isPending}
                          onClick={() => lockMut.mutate()}
                        >
                          <Lock className="w-4 h-4" />Khoá nhóm
                        </Button>
                        <Button
                          size="sm"
                          disabled={g.items.length === 0}
                          onClick={() => nav(`/cart?group=${encodeURIComponent(g.code)}`)}
                        >
                          <ShoppingCart className="w-4 h-4" />Đặt hàng
                        </Button>
                      </>
                    ) : (
                      <Badge className="bg-caramel/15 text-caramel py-1.5 px-3">Chờ chủ nhóm đặt</Badge>
                    )}
                  </div>
                </div>
                <div className="shrink-0 bg-white p-2 rounded-2xl border border-roast/10">
                  <QrCode value={fullShareUrl || g.code} size={136} />
                </div>
              </Card>

              {/* Join form if no participant token */}
              {needsJoin ? (
                <Card className="p-6 max-w-md mx-auto space-y-4">
                  <div className="space-y-1">
                    <h2 className="font-heading text-xl font-semibold">Tham gia đơn nhóm</h2>
                    <p className="text-sm text-roast">Nhập tên hiển thị để cùng chọn món với mọi người.</p>
                  </div>
                  <form
                    className="space-y-3"
                    onSubmit={(e) => {
                      e.preventDefault();
                      const trimmed = joinName.trim();
                      if (!trimmed) return;
                      joinMut.mutate(trimmed);
                    }}
                  >
                    <Field label="Tên của bạn">
                      <Input
                        value={joinName}
                        onChange={(e) => setJoinName(e.target.value)}
                        placeholder="vd: Lan, Minh…"
                        required
                      />
                    </Field>
                    <Button type="submit" className="w-full" loading={joinMut.isPending}>
                      Tham gia nhóm
                    </Button>
                  </form>
                </Card>
              ) : (
                <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
                  {/* Left: Quick menu */}
                  <div className="lg:col-span-2 space-y-3">
                    <h2 className="font-heading font-semibold text-lg">Chọn nhanh món vào nhóm</h2>
                    <QueryBoundary q={productsQ}>
                      {(page) => (
                        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                          {page.content.map((p) => (
                            <Card key={p.id} className="p-3 flex items-center gap-3">
                              <ProductImage imageUrl={p.imageUrl} alt={p.name} className="w-16 h-16 rounded-xl shrink-0" />
                              <div className="flex-1 min-w-0">
                                <h3 className="font-heading font-semibold text-sm line-clamp-1">{p.name}</h3>
                                <p className="text-xs font-semibold text-caramel tabular-nums">{formatVND(p.basePrice)}</p>
                                <div className="flex gap-1.5 mt-2">
                                  <Button
                                    size="sm"
                                    disabled={!p.available || addItemMut.isPending}
                                    onClick={() =>
                                      addItemMut.mutate({
                                        productId: p.id,
                                        quantity: 1,
                                        selections: [],
                                        note: null,
                                      })
                                    }
                                  >
                                    <Plus className="w-3.5 h-3.5" />Thêm
                                  </Button>
                                  <Button
                                    size="sm"
                                    variant="secondary"
                                    disabled={!p.available}
                                    onClick={() => setPickedProductId(p.id)}
                                  >
                                    Tuỳ chọn
                                  </Button>
                                </div>
                              </div>
                            </Card>
                          ))}
                        </div>
                      )}
                    </QueryBoundary>
                  </div>

                  {/* Right: Participants & Items */}
                  <div className="space-y-4">
                    <Card className="p-4 space-y-3">
                      <h2 className="font-heading font-semibold text-base flex items-center gap-1.5">
                        <Users className="w-4 h-4 text-caramel" />
                        Thành viên ({participantSummaries.length})
                      </h2>
                      <ul className="space-y-2 text-sm">
                        {participantSummaries.map((p) => (
                          <li key={p.name} className="flex items-center justify-between gap-2">
                            <span className="text-espresso">
                              {p.name} · {p.count} món · {formatDongShort(p.total)}
                            </span>
                            {p.isHost && <Badge className="bg-caramel/15 text-caramel">Chủ nhóm</Badge>}
                          </li>
                        ))}
                      </ul>
                    </Card>

                    <Card className="p-4 space-y-3">
                      <h2 className="font-heading font-semibold text-base">
                        Danh sách món ({g.items.reduce((s, i) => s + i.quantity, 0)})
                      </h2>
                      {g.items.length === 0 ? (
                        <Empty title="Chưa có món nào" hint="Hãy chọn món từ thực đơn bên cạnh." />
                      ) : (
                        <div className="space-y-2.5">
                          {g.items.map((item) => {
                            const canDelete =
                              isHost ||
                              (myDisplayName && item.addedBy === myDisplayName);
                            return (
                              <div
                                key={item.itemKey}
                                className="flex items-start justify-between gap-2 text-sm pb-2.5 border-b border-roast/10 last:border-0 last:pb-0"
                              >
                                <div className="min-w-0">
                                  <div className="font-medium text-espresso">
                                    {item.quantity}× {item.productName}
                                  </div>
                                  <div className="text-xs text-roast/75">
                                    {item.addedBy} · {formatDongShort(item.lineTotal)}
                                  </div>
                                </div>
                                {canDelete && (
                                  <button
                                    type="button"
                                    aria-label={`Xoá ${item.productName}`}
                                    disabled={deleteItemMut.isPending}
                                    onClick={() => deleteItemMut.mutate(item.itemKey)}
                                    className="p-1 text-brick hover:bg-brick/10 rounded-lg"
                                  >
                                    <Trash2 className="w-4 h-4" />
                                  </button>
                                )}
                              </div>
                            );
                          })}
                          <div className="flex justify-between font-heading font-bold text-base pt-2 border-t border-roast/10">
                            <span>Tạm tính</span>
                            <span className="tabular-nums text-caramel">{formatVND(g.subtotal)}</span>
                          </div>
                        </div>
                      )}
                    </Card>
                  </div>
                </div>
              )}

              <ProductPickerModal
                productId={pickedProductId}
                onClose={() => setPickedProductId(null)}
                submitting={addItemMut.isPending}
                submitLabel="Thêm vào nhóm"
                onSubmit={(line) => addItemMut.mutate(line)}
              />
            </div>
          );
        }}
      </QueryBoundary>
    </div>
  );
}

function ExpiredGroupScreen({ code }: { code: string }) {
  return (
    <Card className="p-8 text-center space-y-4 max-w-lg mx-auto">
      <XCircle className="w-12 h-12 text-brick mx-auto" />
      <h1 className="font-heading text-2xl font-bold">Đơn nhóm đã hết hạn</h1>
      <p className="text-sm text-roast">
        Đơn nhóm <strong className="font-mono">{code}</strong> đã quá thời gian hiệu lực và không thể tiếp tục đặt món.
      </p>
      <div className="flex justify-center gap-2 pt-2">
        <Link to="/cart">
          <Button>Về giỏ hàng</Button>
        </Link>
        <Link to="/menu">
          <Button variant="secondary">Xem thực đơn</Button>
        </Link>
      </div>
    </Card>
  );
}
