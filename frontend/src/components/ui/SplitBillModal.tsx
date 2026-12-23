import { useEffect, useMemo, useRef, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Banknote, CheckCircle2, Plus, Split, Trash2 } from 'lucide-react';
import { toast } from 'sonner';
import { paymentApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { createIdempotencyStore } from '@/lib/idempotency';
import { formatVND, parseVND } from '@/lib/format';
import type { Bill, Order } from '@/types/api';
import { Badge, Button, Field, Input, Modal, Tabs } from './kit';
import { QueryBoundary } from './QueryBoundary';
import { QrCode } from './QrCanvas';

export interface SplitBillModalProps {
  order: Order | null;
  open: boolean;
  onClose: () => void;
  onUpdated?: () => void;
}

export function SplitBillModal({ order, open, onClose, onUpdated }: SplitBillModalProps) {
  const qc = useQueryClient();
  const [groupCount, setGroupCount] = useState(2);
  const [assignments, setAssignments] = useState<Record<number, number>>({});
  const [createdBills, setCreatedBills] = useState<Bill[] | null>(null);
  const [payingBill, setPayingBill] = useState<Bill | null>(null);

  const billsQ = useQuery({
    queryKey: ['order-bills', order?.id],
    queryFn: () => paymentApi.bills(order!.id),
    enabled: open && order !== null,
  });

  useEffect(() => {
    if (open && order) {
      const init: Record<number, number> = {};
      order.items.forEach((it, idx) => {
        init[it.id] = idx % 2;
      });
      setGroupCount(Math.max(2, Math.min(2, order.items.length || 2)));
      setAssignments(init);
      setCreatedBills(null);
      setPayingBill(null);
    }
  }, [open, order]);

  const splitMut = useMutation({
    mutationFn: () => {
      if (!order) throw new Error('Không có đơn hàng');
      const groups: { label: string; orderItemIds: number[] }[] = [];
      for (let g = 0; g < groupCount; g++) {
        const ids = order.items.filter((it) => (assignments[it.id] ?? 0) === g).map((it) => it.id);
        if (ids.length > 0) {
          groups.push({ label: `Bill ${groups.length + 1}`, orderItemIds: ids });
        }
      }
      return paymentApi.splitBills(order.id, groups);
    },
    onSuccess: (bills) => {
      setCreatedBills(bills);
      qc.setQueryData(['order-bills', order?.id], bills);
      toast.success(`Đã tách thành ${bills.length} bill`);
      onUpdated?.();
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const bills = createdBills ?? billsQ.data ?? [];
  const hasBills = bills.length > 0;

  const nonEmptyGroupCount = useMemo(() => {
    if (!order) return 0;
    const used = new Set<number>();
    order.items.forEach((it) => used.add(assignments[it.id] ?? 0));
    return used.size;
  }, [order, assignments]);

  const itemMap = useMemo(() => {
    const m = new Map<number, Order['items'][number]>();
    order?.items.forEach((it) => m.set(it.id, it));
    return m;
  }, [order]);

  if (!order) return null;

  const allPaid = hasBills && bills.every((b) => b.paid);

  return (
    <Modal open={open} onClose={onClose} title={`Tách bill — Đơn ${order.code}`} wide>
      <div className="space-y-4">
        <div className="flex items-center justify-between rounded-xl bg-roast/5 px-3 py-2 text-sm">
          <span className="text-roast">Tổng đơn hàng</span>
          <span className="font-heading font-bold text-espresso tabular-nums">{formatVND(order.total)}</span>
        </div>

        {hasBills ? (
          <div className="space-y-3">
            {allPaid && (
              <div className="flex items-center gap-2 rounded-xl bg-sage/15 text-espresso px-3 py-2.5 text-sm font-medium">
                <CheckCircle2 className="w-4 h-4 text-sage" />
                Tất cả các bill đã được thanh toán đủ.
              </div>
            )}

            <div className="space-y-2.5">
              {bills.map((bill) => (
                <div
                  key={bill.id}
                  data-testid={`split-bill-${bill.id}`}
                  className="rounded-xl border border-roast/15 bg-white p-3.5 space-y-2"
                >
                  <div className="flex items-center justify-between gap-2">
                    <div className="flex items-center gap-2">
                      <span className="font-heading font-semibold text-espresso">{bill.label}</span>
                      <Badge className={bill.paid ? 'bg-sage/20 text-sage' : 'bg-amber-100 text-amber-800'}>
                        {bill.paid ? 'Đã thu' : 'Chưa thu'}
                      </Badge>
                    </div>
                    <span
                      data-testid={`split-bill-amount-${bill.id}`}
                      className="font-heading font-bold text-lg text-caramel tabular-nums"
                    >
                      {formatVND(bill.amount)}
                    </span>
                  </div>

                  <ul className="text-xs text-roast space-y-0.5">
                    {bill.orderItemIds.map((itemId) => {
                      const it = itemMap.get(itemId);
                      return (
                        <li key={itemId}>
                          {it ? `${it.quantity}× ${it.productName}` : `Món #${itemId}`}
                        </li>
                      );
                    })}
                  </ul>

                  {!bill.paid && (
                    <div className="pt-1 flex justify-end">
                      <Button size="sm" onClick={() => setPayingBill(bill)}>
                        <Banknote className="w-4 h-4" />
                        Thu tiền bill này
                      </Button>
                    </div>
                  )}
                </div>
              ))}
            </div>

            {payingBill && (
              <PayBillPanel
                order={order}
                bill={payingBill}
                onClose={() => setPayingBill(null)}
                onPaid={() => {
                  setPayingBill(null);
                  setCreatedBills(null);
                  qc.invalidateQueries({ queryKey: ['order-bills', order.id] });
                  qc.invalidateQueries({ queryKey: ['order', String(order.id)] });
                  qc.invalidateQueries({ queryKey: ['staff-orders'] });
                  onUpdated?.();
                }}
              />
            )}
          </div>
        ) : (
          <div className="space-y-4">
            <div className="flex items-center justify-between gap-2">
              <p className="text-sm text-roast">
                Gán từng món vào một nhóm bill. Số tiền từng bill sẽ do máy chủ tính chính xác sau khi tách.
              </p>
              <Button
                type="button"
                variant="secondary"
                size="sm"
                onClick={() => setGroupCount((c) => c + 1)}
              >
                <Plus className="w-4 h-4" />
                Thêm nhóm
              </Button>
            </div>

            <div className="flex flex-wrap gap-1.5">
              {Array.from({ length: groupCount }, (_, g) => (
                <div key={g} className="inline-flex items-center gap-1 rounded-lg bg-roast/10 px-2.5 py-1 text-xs font-medium text-espresso">
                  <span>Bill {g + 1}</span>
                  {groupCount > 2 && (
                    <button
                      type="button"
                      aria-label={`Xoá Bill ${g + 1}`}
                      onClick={() => {
                        setAssignments((prev) => {
                          const next: Record<number, number> = {};
                          for (const [k, v] of Object.entries(prev)) {
                            const num = Number(k);
                            if (v === g) next[num] = 0;
                            else if (v > g) next[num] = v - 1;
                            else next[num] = v;
                          }
                          return next;
                        });
                        setGroupCount((c) => c - 1);
                      }}
                      className="text-brick hover:bg-brick/10 rounded p-0.5"
                    >
                      <Trash2 className="w-3 h-3" />
                    </button>
                  )}
                </div>
              ))}
            </div>

            <div className="divide-y divide-roast/10 border border-roast/10 rounded-xl bg-white">
              {order.items.map((it) => {
                const assigned = assignments[it.id] ?? 0;
                return (
                  <div key={it.id} className="p-3 flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <div className="font-medium text-sm text-espresso">
                        {it.quantity}× {it.productName}
                      </div>
                      {it.chosen.length > 0 && (
                        <div className="text-xs text-roast">
                          {it.chosen.map((c) => c.optionName).join(', ')}
                        </div>
                      )}
                    </div>
                    <div className="flex flex-wrap gap-1">
                      {Array.from({ length: groupCount }, (_, g) => (
                        <button
                          key={g}
                          type="button"
                          onClick={() => setAssignments((prev) => ({ ...prev, [it.id]: g }))}
                          className={`px-2.5 py-1 rounded-lg text-xs font-medium border transition-colors ${
                            assigned === g
                              ? 'bg-espresso text-foam border-espresso'
                              : 'bg-foam text-roast border-roast/20 hover:border-caramel'
                          }`}
                        >
                          Bill {g + 1}
                        </button>
                      ))}
                    </div>
                  </div>
                );
              })}
            </div>

            {nonEmptyGroupCount < 2 && (
              <p className="text-xs text-brick">Cần phân bổ món vào ít nhất 2 nhóm bill khác nhau.</p>
            )}

            <div className="flex justify-end gap-2">
              <Button type="button" variant="secondary" onClick={onClose}>
                Đóng
              </Button>
              <Button
                type="button"
                disabled={order.items.length < 2 || nonEmptyGroupCount < 2}
                loading={splitMut.isPending}
                onClick={() => splitMut.mutate()}
              >
                <Split className="w-4 h-4" />
                Xác nhận tách bill
              </Button>
            </div>
          </div>
        )}
      </div>
    </Modal>
  );
}

function PayBillPanel({
  order,
  bill,
  onClose,
  onPaid,
}: {
  order: Order;
  bill: Bill;
  onClose: () => void;
  onPaid: () => void;
}) {
  const [method, setMethod] = useState<'CASH' | 'VIETQR'>('CASH');
  const [tenderedStr, setTenderedStr] = useState(String(bill.amount));
  const [refCode, setRefCode] = useState('');
  const idem = useRef(createIdempotencyStore());

  useEffect(() => {
    setTenderedStr(String(bill.amount));
    setRefCode('');
    idem.current.reset();
  }, [bill.id, bill.amount]);

  const qrQ = useQuery({
    queryKey: ['vietqr', order.id, bill.id],
    queryFn: () => paymentApi.vietqr(order.id),
    enabled: method === 'VIETQR',
  });

  const payMut = useMutation({
    mutationFn: () => {
      if (method === 'CASH') {
        const tendered = parseVND(tenderedStr);
        if (tendered < bill.amount) {
          throw new Error('Tiền khách đưa chưa đủ số tiền của bill');
        }
        const body = { method: 'CASH' as const, billId: bill.id, tendered, reference: null };
        return paymentApi.pay(order.id, body, idem.current.keyFor(body));
      }
      const ref = refCode.trim() || `VQR-${order.code}-B${bill.id}`;
      const body = { method: 'VIETQR' as const, billId: bill.id, tendered: null, reference: ref };
      return paymentApi.pay(order.id, body, idem.current.keyFor(body));
    },
    onSuccess: () => {
      idem.current.reset();
      toast.success(`Đã thu ${formatVND(bill.amount)} cho ${bill.label}`);
      onPaid();
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const tendered = parseVND(tenderedStr);
  const change = tendered - bill.amount;

  return (
    <div className="rounded-2xl border-2 border-caramel/40 bg-foam p-4 space-y-3">
      <div className="flex items-center justify-between">
        <div>
          <div className="font-heading font-semibold text-espresso">Thu tiền {bill.label}</div>
          <div className="text-xs text-roast">Số tiền cần thu: <b className="text-caramel tabular-nums">{formatVND(bill.amount)}</b></div>
        </div>
        <Button type="button" variant="ghost" size="sm" onClick={onClose}>Huỷ</Button>
      </div>

      <Tabs
        value={method}
        onChange={setMethod}
        tabs={[
          { id: 'CASH', label: 'Tiền mặt' },
          { id: 'VIETQR', label: 'VietQR' },
        ]}
      />

      {method === 'CASH' ? (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (change < 0) return;
            payMut.mutate();
          }}
          className="space-y-3"
        >
          <Field label="Tiền khách đưa (VND)">
            <Input
              value={tenderedStr}
              onChange={(e) => setTenderedStr(e.target.value.replace(/[^\d]/g, ''))}
              inputMode="numeric"
              required
            />
          </Field>
          <div className="flex flex-wrap gap-1.5">
            {[bill.amount, 50000, 100000, 200000, 500000].map((v) => (
              <button
                key={v}
                type="button"
                onClick={() => setTenderedStr(String(v))}
                className="text-xs px-2.5 py-1 rounded-lg bg-roast/10 hover:bg-roast/20 tabular-nums"
              >
                {formatVND(v)}
              </button>
            ))}
          </div>
          <div className="flex justify-between text-sm pt-2 border-t border-roast/10">
            <span>Tiền thối lại</span>
            <span className={`font-bold tabular-nums ${change < 0 ? 'text-brick' : 'text-sage'}`}>
              {change < 0 ? `Thiếu ${formatVND(-change)}` : formatVND(change)}
            </span>
          </div>
          <Button type="submit" className="w-full" disabled={change < 0} loading={payMut.isPending}>
            Xác nhận thu tiền mặt ({formatVND(bill.amount)})
          </Button>
        </form>
      ) : (
        <QueryBoundary q={qrQ}>
          {(qr) => (
            <div className="space-y-3 text-center">
              <div className="inline-block bg-white p-3 rounded-2xl border border-roast/10">
                <QrCode value={qr.qrString} size={180} />
              </div>
              <div className="text-xs text-roast space-y-0.5">
                <div>{qr.bank.bankName} · {qr.bank.accountNo} · {qr.bank.accountName}</div>
                <div className="font-medium text-espresso">
                  Số tiền chuyển khoản cho {bill.label}: <b className="text-caramel tabular-nums">{formatVND(bill.amount)}</b>
                </div>
                <div className="font-mono">Nội dung: <b>{qr.transferContent}</b></div>
              </div>
              <Field label="Mã tham chiếu giao dịch (tuỳ chọn)">
                <Input
                  value={refCode}
                  onChange={(e) => setRefCode(e.target.value)}
                  placeholder="vd: FT261221..."
                />
              </Field>
              <Button className="w-full" loading={payMut.isPending} onClick={() => payMut.mutate()}>
                Xác nhận đã nhận VietQR ({formatVND(bill.amount)})
              </Button>
            </div>
          )}
        </QueryBoundary>
      )}
    </div>
  );
}
