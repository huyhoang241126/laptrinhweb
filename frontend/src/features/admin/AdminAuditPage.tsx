import { Fragment, useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { ChevronDown, ChevronRight, Copy, ShieldAlert, ShieldCheck } from 'lucide-react';
import { toast } from 'sonner';
import { clsx } from 'clsx';
import { auditApi } from '@/api/endpoints';
import type { AuditAction, AuditEntry, Role } from '@/types/api';
import { Badge, Button, Card, Empty, Input, Select, Spinner } from '@/components/ui/kit';
import { FeatureGate } from '@/components/ui/FeatureGate';
import { ROLE_LABEL } from '@/lib/labels';

export const AUDIT_ACTION_LABEL: Record<AuditAction, string> = {
  ORDER_CANCEL_PAID: 'Huỷ đơn đã thanh toán',
  ORDER_CANCEL_AFTER_BILL: 'Huỷ đơn sau khi in bill',
  ITEM_VOID: 'Huỷ món trong đơn',
  REFUND: 'Hoàn tiền',
  SHIFT_VARIANCE: 'Chênh lệch ca tiền mặt',
  CASH_DRAWER_OPEN: 'Mở két tiền không bán hàng',
  PRICE_CHANGE: 'Thay đổi giá bán',
  STOCK_ADJUST: 'Điều chỉnh tồn kho',
  STOCKTAKE_CONFIRM: 'Xác nhận kiểm kho',
  ROLE_CHANGE: 'Thay đổi vai trò',
  PERMISSION_CHANGE: 'Thay đổi phân quyền',
  CONFIG_CHANGE: 'Thay đổi cấu hình',
  PAYMENT_COMPLETED: 'Hoàn tất thanh toán',
  STAFF_CHANGED: 'Thay đổi nhân sự',
};

const SENSITIVE_ACTIONS = new Set<AuditAction>([
  'ORDER_CANCEL_AFTER_BILL',
  'REFUND',
  'CASH_DRAWER_OPEN',
  'PRICE_CHANGE',
]);

function formatVnTime(iso: string): string {
  try {
    const dt = new Date(iso);
    const str = dt.toLocaleString('vi-VN', {
      timeZone: 'Asia/Ho_Chi_Minh',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      second: '2-digit',
      hour12: false,
    });
    return `${str} (+07:00)`;
  } catch {
    return iso;
  }
}

export interface DiffField {
  key: string;
  before: unknown;
  after: unknown;
}

export function computeDiffFields(
  before: Record<string, unknown> | null,
  after: Record<string, unknown> | null,
): DiffField[] {
  const b = before ?? {};
  const a = after ?? {};
  const keys = Array.from(new Set([...Object.keys(b), ...Object.keys(a)]));
  const changed: DiffField[] = [];
  for (const key of keys) {
    const oldVal = b[key];
    const newVal = a[key];
    if (JSON.stringify(oldVal) !== JSON.stringify(newVal)) {
      changed.push({ key, before: oldVal, after: newVal });
    }
  }
  return changed;
}

function formatDiffVal(v: unknown): string {
  if (v === undefined) return '—';
  if (v === null) return 'null';
  if (typeof v === 'object') return JSON.stringify(v);
  return String(v);
}

export function AdminAuditPage() {
  const [action, setAction] = useState<string>('');
  const [actor, setActor] = useState<string>('');
  const [entityType, setEntityType] = useState<string>('');
  const [from, setFrom] = useState<string>('');
  const [to, setTo] = useState<string>('');
  const [expandedIds, setExpandedIds] = useState<Record<number, boolean>>({});

  const q = useQuery({
    queryKey: ['audit', 'list', action, actor, entityType, from, to],
    queryFn: () =>
      auditApi.list({
        action: action || undefined,
        actor: actor.trim() || undefined,
        entityType: entityType.trim() || undefined,
        from: from || undefined,
        to: to || undefined,
        page: 0,
        size: 50,
      }),
  });

  const rows = useMemo(() => {
    const content = q.data?.content ?? [];
    if (!actor.trim()) return content;
    const kw = actor.trim().toLowerCase();
    return content.filter(
      (e) => e.actorName.toLowerCase().includes(kw) || String(e.actorId) === kw,
    );
  }, [q.data, actor]);

  const toggleExpand = (id: number) => {
    setExpandedIds((prev) => ({ ...prev, [id]: !prev[id] }));
  };

  const copyTraceId = async (traceId: string) => {
    try {
      await navigator.clipboard.writeText(traceId);
      toast.success('Đã sao chép Trace ID');
    } catch {
      toast.info(`Trace ID: ${traceId}`);
    }
  };

  return (
    <FeatureGate feature="audit" tier={2} title="Nhật ký Audit">
      <div className="space-y-4 max-w-6xl mx-auto">
        <div>
          <h1 className="text-2xl font-heading font-bold flex items-center gap-2">
            <ShieldCheck className="w-6 h-6 text-caramel" />
            Nhật ký Audit
          </h1>
          <p className="text-sm text-roast mt-0.5">
            Nhật ký chỉ đọc ghi lại toàn bộ thao tác nhạy cảm và thay đổi dữ liệu trong hệ thống (+07:00).
          </p>
        </div>

        {/* Filters */}
        <Card className="p-4 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-3">
          <Select aria-label="Lọc hành động" value={action} onChange={(e) => setAction(e.target.value)}>
            <option value="">Tất cả hành động</option>
            {(Object.keys(AUDIT_ACTION_LABEL) as AuditAction[]).map((act) => (
              <option key={act} value={act}>{AUDIT_ACTION_LABEL[act]}</option>
            ))}
          </Select>
          <Input
            aria-label="Lọc người thực hiện"
            placeholder="Người thực hiện..."
            value={actor}
            onChange={(e) => setActor(e.target.value)}
          />
          <Input
            aria-label="Lọc loại đối tượng"
            placeholder="Loại đối tượng (VD: Product, Order)"
            value={entityType}
            onChange={(e) => setEntityType(e.target.value)}
          />
          <Input type="date" aria-label="Từ ngày" value={from} onChange={(e) => setFrom(e.target.value)} />
          <Input type="date" aria-label="Đến ngày" value={to} onChange={(e) => setTo(e.target.value)} />
        </Card>

        {q.isLoading ? (
          <div className="flex justify-center py-10"><Spinner /></div>
        ) : rows.length === 0 ? (
          <Empty title="Không có bản ghi nhật ký nào" hint="Thử điều chỉnh bộ lọc hoặc khoảng ngày." />
        ) : (
          <Card className="overflow-x-auto">
            <table className="w-full text-sm text-left">
              <thead className="bg-roast/5 text-roast text-xs uppercase">
                <tr>
                  <th className="p-3 w-8" />
                  <th className="p-3">Thời gian (+07:00)</th>
                  <th className="p-3">Người thực hiện</th>
                  <th className="p-3">Hành động</th>
                  <th className="p-3">Đối tượng</th>
                  <th className="p-3">Lý do</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-roast/10">
                {rows.map((entry: AuditEntry) => {
                  const sensitive = SENSITIVE_ACTIONS.has(entry.action);
                  const expanded = Boolean(expandedIds[entry.id]);
                  const diffs = expanded ? computeDiffFields(entry.before, entry.after) : [];

                  return (
                    <Fragment key={entry.id}>
                      <tr
                        onClick={() => toggleExpand(entry.id)}
                        data-sensitive={sensitive ? 'true' : 'false'}
                        className={clsx(
                          'cursor-pointer transition-colors',
                          sensitive ? 'bg-brick/10 hover:bg-brick/15' : 'hover:bg-cream/60',
                        )}
                      >
                        <td className="p-3 text-roast">
                          {expanded ? <ChevronDown className="w-4 h-4" /> : <ChevronRight className="w-4 h-4" />}
                        </td>
                        <td className="p-3 whitespace-nowrap font-mono text-xs text-roast">
                          {formatVnTime(entry.at)}
                        </td>
                        <td className="p-3">
                          <div className="font-medium text-espresso">{entry.actorName}</div>
                          <div className="text-xs text-roast">
                            {ROLE_LABEL[entry.actorRole as Role] ?? entry.actorRole}
                          </div>
                        </td>
                        <td className="p-3">
                          <Badge className={sensitive ? 'bg-brick text-white' : 'bg-roast/10 text-espresso'}>
                            {sensitive && <ShieldAlert className="w-3 h-3 mr-1" />}
                            {AUDIT_ACTION_LABEL[entry.action] ?? entry.action}
                          </Badge>
                        </td>
                        <td className="p-3 font-mono text-xs">
                          {entry.entityType} #{entry.entityId}
                        </td>
                        <td className="p-3 text-roast">{entry.reason ?? '—'}</td>
                      </tr>

                      {expanded && (
                        <tr className="bg-cream/70">
                          <td colSpan={6} className="p-4 space-y-3">
                            <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                              <span className="font-mono text-roast">
                                Trace ID: <strong className="text-espresso">{entry.traceId}</strong>
                              </span>
                              <Button
                                type="button"
                                size="sm"
                                variant="secondary"
                                onClick={(e) => {
                                  e.stopPropagation();
                                  void copyTraceId(entry.traceId);
                                }}
                              >
                                <Copy className="w-3.5 h-3.5" />
                                Sao chép traceId
                              </Button>
                            </div>

                            {diffs.length === 0 ? (
                              <p className="text-xs text-roast italic">Không có thay đổi trường dữ liệu.</p>
                            ) : (
                              <div className="rounded-xl border border-roast/15 bg-white overflow-hidden">
                                <table className="w-full text-xs text-left">
                                  <thead className="bg-roast/5 text-roast uppercase">
                                    <tr>
                                      <th className="p-2">Trường</th>
                                      <th className="p-2">Trước</th>
                                      <th className="p-2">Sau</th>
                                    </tr>
                                  </thead>
                                  <tbody className="divide-y divide-roast/10">
                                    {diffs.map((d) => (
                                      <tr key={d.key} data-testid={`diff-field-${d.key}`}>
                                        <td className="p-2 font-mono font-semibold text-espresso">{d.key}</td>
                                        <td className="p-2 font-mono text-brick line-through">
                                          {formatDiffVal(d.before)}
                                        </td>
                                        <td className="p-2 font-mono text-sage font-medium">
                                          {formatDiffVal(d.after)}
                                        </td>
                                      </tr>
                                    ))}
                                  </tbody>
                                </table>
                              </div>
                            )}
                          </td>
                        </tr>
                      )}
                    </Fragment>
                  );
                })}
              </tbody>
            </table>
          </Card>
        )}
      </div>
    </FeatureGate>
  );
}
