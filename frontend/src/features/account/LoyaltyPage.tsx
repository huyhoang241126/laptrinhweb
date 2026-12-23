import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Award, Copy, Gift, History, Sparkles, Ticket } from 'lucide-react';
import { toast } from 'sonner';
import { loyaltyApi, vouchersApi } from '@/api/endpoints';
import { errMsg, isApiError } from '@/api/errors';
import { ERROR_MESSAGES } from '@/lib/errorMessages';
import { formatDateTime, formatVND } from '@/lib/format';
import { describeVoucher } from '@/lib/voucher';
import type { MemberTier, PointsEntry, Reward, Voucher } from '@/types/api';
import { Badge, Button, Card, Empty, Modal, Tabs } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { FeatureGate } from '@/components/ui/FeatureGate';

const TIER_META: Record<MemberTier, { label: string; color: string; bg: string }> = {
  MEMBER: { label: 'Thành viên', color: 'text-roast', bg: 'from-roast/85 to-espresso' },
  SILVER: { label: 'Hạng Bạc', color: 'text-slate-700', bg: 'from-slate-500 to-slate-700' },
  GOLD: { label: 'Hạng Vàng', color: 'text-amber-800', bg: 'from-amber-500 to-amber-700' },
  DIAMOND: { label: 'Kim Cương', color: 'text-sky-900', bg: 'from-sky-600 to-indigo-800' },
};

const REASON_LABEL: Record<PointsEntry['reason'], string> = {
  EARN: 'Tích điểm đơn hàng',
  REDEEM: 'Đổi quà / dùng điểm',
  REFUND: 'Hoàn điểm',
  ADJUST: 'Điều chỉnh',
  RELEASE: 'Hoàn trả điểm giữ chỗ',
};

function isVoucherUsable(v: Voucher): boolean {
  const notExpired = new Date(v.endAt).getTime() > Date.now();
  const hasQuota = v.usageLimit === null || v.usedCount < v.usageLimit;
  return v.active && notExpired && hasQuota;
}

export function LoyaltyPage() {
  return (
    <FeatureGate feature="loyalty" tier={2} title="Khách hàng thân thiết">
      <LoyaltyContent />
    </FeatureGate>
  );
}

function LoyaltyContent() {
  const qc = useQueryClient();
  const [historyPage, setHistoryPage] = useState(0);
  const [voucherTab, setVoucherTab] = useState<'usable' | 'expired'>('usable');
  const [confirmReward, setConfirmReward] = useState<Reward | null>(null);
  const [redeemError, setRedeemError] = useState<string | null>(null);

  const accountQ = useQuery({
    queryKey: ['loyalty', 'me'],
    queryFn: loyaltyApi.me,
  });

  const historyQ = useQuery({
    queryKey: ['loyalty', 'history', historyPage],
    queryFn: () => loyaltyApi.history({ page: historyPage, size: 10 }),
  });

  const rewardsQ = useQuery({
    queryKey: ['loyalty', 'rewards'],
    queryFn: loyaltyApi.rewards,
  });

  const vouchersQ = useQuery({
    queryKey: ['vouchers', 'mine'],
    queryFn: vouchersApi.mine,
  });

  const redeemMut = useMutation({
    mutationFn: (rewardId: number) => loyaltyApi.redeem(rewardId),
    onSuccess: (voucher) => {
      setRedeemError(null);
      setConfirmReward(null);
      qc.invalidateQueries({ queryKey: ['loyalty'] });
      qc.invalidateQueries({ queryKey: ['vouchers', 'mine'] });
      toast.success(`Đổi thành công! Mã voucher của bạn: ${voucher.code}`);
    },
    onError: (e) => {
      const msg = isApiError(e) && e.code === 'POINTS_INSUFFICIENT'
        ? ERROR_MESSAGES.POINTS_INSUFFICIENT
        : errMsg(e);
      setRedeemError(msg);
      toast.error(msg);
    },
  });

  const { usableVouchers, expiredVouchers } = useMemo(() => {
    const all = vouchersQ.data ?? [];
    return {
      usableVouchers: all.filter(isVoucherUsable),
      expiredVouchers: all.filter((v) => !isVoucherUsable(v)),
    };
  }, [vouchersQ.data]);

  const copyCode = async (code: string) => {
    try {
      await navigator.clipboard.writeText(code);
      toast.success(`Đã sao chép mã ${code}`);
    } catch {
      toast.info(`Mã voucher: ${code}`);
    }
  };

  return (
    <div className="space-y-6 max-w-4xl mx-auto">
      <h1 className="text-2xl sm:text-3xl font-heading font-bold">Khách hàng thân thiết</h1>

      {/* Tier card */}
      <QueryBoundary q={accountQ}>
        {(acc) => {
          const meta = TIER_META[acc.tier];
          const targetSpend =
            acc.amountToNextTier !== null ? acc.spend12m + acc.amountToNextTier : acc.spend12m;
          const pct =
            acc.amountToNextTier === null
              ? 100
              : targetSpend > 0
              ? Math.min(100, Math.round((acc.spend12m / targetSpend) * 100))
              : 0;

          return (
            <div className={`rounded-2xl bg-gradient-to-br ${meta.bg} text-foam p-6 shadow-md space-y-4`}>
              <div className="flex flex-wrap items-start justify-between gap-4">
                <div>
                  <div className="inline-flex items-center gap-1.5 text-xs uppercase tracking-wider text-foam/80">
                    <Award className="w-4 h-4" />
                    Thẻ thành viên Mộc Coffee
                  </div>
                  <h2 className="text-2xl font-heading font-bold mt-1">{meta.label}</h2>
                  <p className="text-xs text-foam/80 mt-0.5">
                    Hệ số tích điểm: <strong>×{acc.multiplier}</strong> · Chi tiêu 12 tháng:{' '}
                    <strong className="tabular-nums">{formatVND(acc.spend12m)}</strong>
                  </p>
                </div>
                <div className="text-right">
                  <div className="text-xs text-foam/80">Điểm hiện có</div>
                  <div className="text-3xl font-heading font-bold tabular-nums">{acc.points}</div>
                </div>
              </div>

              <div className="space-y-1.5">
                <div className="h-2.5 rounded-full bg-white/20 overflow-hidden">
                  <div
                    className="h-full bg-caramel rounded-full transition-all"
                    style={{ width: `${pct}%` }}
                  />
                </div>
                <div className="flex justify-between text-xs text-foam/85">
                  {acc.nextTier && acc.amountToNextTier !== null ? (
                    <span>
                      Cần chi tiêu thêm <strong className="tabular-nums">{formatVND(acc.amountToNextTier)}</strong> để lên{' '}
                      <strong>{TIER_META[acc.nextTier].label}</strong>
                    </span>
                  ) : (
                    <span className="inline-flex items-center gap-1">
                      <Sparkles className="w-3.5 h-3.5" />Bạn đang ở hạng cao nhất (Kim Cương)
                    </span>
                  )}
                  <span className="tabular-nums">{pct}%</span>
                </div>
              </div>
            </div>
          );
        }}
      </QueryBoundary>

      {/* Rewards */}
      <section className="space-y-3">
        <h2 className="font-heading font-semibold text-xl flex items-center gap-2">
          <Gift className="w-5 h-5 text-caramel" />Đổi điểm lấy ưu đãi
        </h2>
        <QueryBoundary q={rewardsQ}>
          {(rewards) =>
            rewards.length === 0 ? (
              <Empty title="Chưa có phần thưởng nào" hint="Hãy quay lại sau nhé!" />
            ) : (
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                {rewards.map((r) => (
                  <Card key={r.id} className="p-4 flex items-center justify-between gap-3">
                    <div className="space-y-1 min-w-0">
                      <h3 className="font-heading font-semibold text-base">{r.name}</h3>
                      <p className="text-xs text-roast">
                        {describeVoucher({
                          type: r.voucherType,
                          value: r.voucherValue,
                          maxDiscount: r.maxDiscount,
                          minOrder: r.minOrder,
                        })}
                        {' · '}Hiệu lực {r.validDays} ngày
                      </p>
                      <Badge className="bg-caramel/15 text-caramel tabular-nums">
                        {r.pointsCost} điểm
                      </Badge>
                    </div>
                    <Button
                      size="sm"
                      onClick={() => {
                        setRedeemError(null);
                        setConfirmReward(r);
                      }}
                    >
                      Đổi
                    </Button>
                  </Card>
                ))}
              </div>
            )
          }
        </QueryBoundary>
      </section>

      {/* My Vouchers */}
      <section className="space-y-3">
        <h2 className="font-heading font-semibold text-xl flex items-center gap-2">
          <Ticket className="w-5 h-5 text-caramel" />Voucher của tôi
        </h2>
        <Card className="p-5">
          <Tabs
            tabs={[
              { id: 'usable', label: `Khả dụng (${usableVouchers.length})` },
              { id: 'expired', label: `Đã dùng hoặc hết hạn (${expiredVouchers.length})` },
            ]}
            value={voucherTab}
            onChange={setVoucherTab}
          />
          <QueryBoundary q={vouchersQ}>
            {() => {
              const list = voucherTab === 'usable' ? usableVouchers : expiredVouchers;
              if (list.length === 0) {
                return (
                  <Empty
                    title={voucherTab === 'usable' ? 'Bạn chưa có voucher khả dụng' : 'Không có voucher đã dùng hoặc hết hạn'}
                    hint={voucherTab === 'usable' ? 'Hãy đổi điểm tích luỹ để nhận ưu đãi mới.' : undefined}
                  />
                );
              }
              return (
                <div className="space-y-3">
                  {list.map((v) => (
                    <div
                      key={v.id}
                      className={`p-4 rounded-xl border flex flex-wrap items-center justify-between gap-3 ${
                        voucherTab === 'usable'
                          ? 'bg-white border-roast/15'
                          : 'bg-roast/5 border-roast/10 opacity-70'
                      }`}
                    >
                      <div className="space-y-1 min-w-0">
                        <div className="flex items-center gap-2 flex-wrap">
                          <span className="font-mono font-bold text-sm text-caramel">{v.code}</span>
                          <span className="font-heading font-semibold text-sm">{v.name}</span>
                        </div>
                        <p className="text-xs text-roast">{describeVoucher(v)}</p>
                        <p className="text-[11px] text-roast/70">HSD: {formatDateTime(v.endAt)}</p>
                      </div>
                      {voucherTab === 'usable' && (
                        <Button variant="secondary" size="sm" onClick={() => copyCode(v.code)}>
                          <Copy className="w-3.5 h-3.5" />Sao chép
                        </Button>
                      )}
                    </div>
                  ))}
                </div>
              );
            }}
          </QueryBoundary>
        </Card>
      </section>

      {/* Points history */}
      <section className="space-y-3">
        <h2 className="font-heading font-semibold text-xl flex items-center gap-2">
          <History className="w-5 h-5 text-caramel" />Lịch sử điểm
        </h2>
        <Card className="p-5">
          <QueryBoundary q={historyQ}>
            {(page) =>
              page.content.length === 0 ? (
                <Empty title="Chưa có lịch sử điểm" hint="Đặt đơn để bắt đầu tích điểm cùng Mộc Coffee." />
              ) : (
                <div className="space-y-3">
                  <div className="divide-y divide-roast/10">
                    {page.content.map((entry) => (
                      <div key={entry.id} className="py-3 flex items-center justify-between gap-3 text-sm">
                        <div>
                          <div className="font-medium text-espresso">{REASON_LABEL[entry.reason]}</div>
                          <div className="text-xs text-roast/70">
                            {formatDateTime(entry.createdAt)}
                            {entry.orderId ? ` · Đơn #${entry.orderId}` : ''}
                          </div>
                        </div>
                        <div className="text-right tabular-nums">
                          <div className={`font-semibold ${entry.delta >= 0 ? 'text-sage' : 'text-brick'}`}>
                            {entry.delta >= 0 ? `+${entry.delta}` : entry.delta} điểm
                          </div>
                          <div className="text-xs text-roast/70">Còn {entry.balanceAfter}</div>
                        </div>
                      </div>
                    ))}
                  </div>
                  {page.totalPages > 1 && (
                    <div className="flex items-center justify-center gap-3 pt-3 border-t border-roast/10">
                      <Button
                        variant="secondary"
                        size="sm"
                        disabled={historyPage <= 0}
                        onClick={() => setHistoryPage((p) => Math.max(0, p - 1))}
                      >
                        Trang trước
                      </Button>
                      <span className="text-xs text-roast tabular-nums">
                        Trang {page.page + 1} / {page.totalPages}
                      </span>
                      <Button
                        variant="secondary"
                        size="sm"
                        disabled={historyPage + 1 >= page.totalPages}
                        onClick={() => setHistoryPage((p) => p + 1)}
                      >
                        Trang sau
                      </Button>
                    </div>
                  )}
                </div>
              )
            }
          </QueryBoundary>
        </Card>
      </section>

      {/* Confirm redeem modal */}
      <Modal
        open={confirmReward !== null}
        onClose={() => {
          setConfirmReward(null);
          setRedeemError(null);
        }}
        title="Xác nhận đổi điểm"
      >
        {confirmReward && (
          <div className="space-y-4">
            <p className="text-sm text-roast">
              Bạn muốn dùng <strong className="text-espresso">{confirmReward.pointsCost} điểm</strong> để đổi lấy{' '}
              <strong className="text-espresso">{confirmReward.name}</strong>?
            </p>
            <p className="text-xs text-roast/80 bg-roast/5 rounded-xl p-3">
              {describeVoucher({
                type: confirmReward.voucherType,
                value: confirmReward.voucherValue,
                maxDiscount: confirmReward.maxDiscount,
                minOrder: confirmReward.minOrder,
              })}
            </p>
            {redeemError && (
              <div role="alert" className="rounded-xl bg-brick/10 border border-brick/20 p-3 text-xs text-brick">
                {redeemError}
              </div>
            )}
            <div className="flex justify-end gap-2">
              <Button
                variant="secondary"
                onClick={() => {
                  setConfirmReward(null);
                  setRedeemError(null);
                }}
              >
                Huỷ
              </Button>
              <Button
                loading={redeemMut.isPending}
                onClick={() => redeemMut.mutate(confirmReward.id)}
              >
                Xác nhận đổi
              </Button>
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
}
