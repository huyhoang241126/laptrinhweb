import { useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link, useInRouterContext } from 'react-router-dom';
import {
  ArrowRight, BarChart3, Calendar, Clock, Download, Lock, RefreshCw, TrendingUp, Users, Wallet,
} from 'lucide-react';
import { toast } from 'sonner';
import { clsx } from 'clsx';
import { reportsApi, shiftsApi, systemApi } from '@/api/endpoints';
import { errMsg, isApiError } from '@/api/errors';
import type {
  DailyPoint, HourlyPoint, OrderChannel, PaymentMethod, ReportExportType, ReportProductSort,
} from '@/types/api';
import { Badge, Button, Card, Empty, Select, Spinner, Tabs } from '@/components/ui/kit';
import { formatDateTime, formatVND } from '@/lib/format';
import { CHANNEL_LABEL, METHOD_LABEL } from '@/lib/labels';
import { hasPerm, useAuthStore } from '@/store/authStore';

const VN_OFFSET_MS = 7 * 60 * 60 * 1000;

/** Ngày hôm nay theo múi giờ Việt Nam (+07:00), định dạng YYYY-MM-DD. */
export function todayVn(now: Date = new Date()): string {
  return new Date(now.getTime() + VN_OFFSET_MS).toISOString().slice(0, 10);
}

/** Cộng/trừ số ngày trên chuỗi ISO YYYY-MM-DD mà không bị lệch múi giờ. */
export function shiftIsoDate(iso: string, deltaDays: number): string {
  const [y, m, d] = iso.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + deltaDays));
  return dt.toISOString().slice(0, 10);
}

function shortDate(iso: string): string {
  const parts = iso.split('-');
  return parts.length === 3 ? `${parts[2]}/${parts[1]}` : iso;
}

function compactVnd(n: number): string {
  if (n >= 1_000_000) return `${(n / 1_000_000).toFixed(n % 1_000_000 === 0 ? 0 : 1).replace('.', ',')}tr`;
  if (n >= 1_000) return `${Math.round(n / 1_000)}k`;
  return String(n);
}

async function ensureUtf8BomBlob(blob: Blob): Promise<Blob> {
  const buf = await blob.arrayBuffer();
  const bytes = new Uint8Array(buf);
  const hasBom = bytes.length >= 3 && bytes[0] === 0xef && bytes[1] === 0xbb && bytes[2] === 0xbf;
  if (hasBom) return new Blob([bytes], { type: 'text/csv;charset=utf-8;' });
  return new Blob([new Uint8Array([0xef, 0xbb, 0xbf]), bytes], { type: 'text/csv;charset=utf-8;' });
}

function DailyRevenueChart({ data }: { data: DailyPoint[] }) {
  const [hovered, setHovered] = useState<DailyPoint | null>(null);

  if (data.length === 0) {
    return <Empty title="Chưa có dữ liệu theo ngày" hint="Thử chọn khoảng ngày khác." />;
  }

  const W = 720;
  const H = 250;
  const pad = { top: 20, right: 16, bottom: 38, left: 56 };
  const plotW = W - pad.left - pad.right;
  const plotH = H - pad.top - pad.bottom;
  const maxRev = Math.max(...data.map((d) => d.revenue), 1);
  const ticks = [0, 0.25, 0.5, 0.75, 1];
  const slotW = plotW / data.length;
  const barW = Math.max(6, Math.min(36, slotW * 0.65));
  const labelEvery = data.length > 20 ? 4 : data.length > 12 ? 2 : 1;

  return (
    <div className="space-y-2">
      <div className="min-h-5 text-xs text-roast flex items-center justify-between">
        {hovered ? (
          <span>
            <strong className="text-espresso">{shortDate(hovered.date)}</strong>:{' '}
            <strong className="text-espresso">{formatVND(hovered.revenue)}</strong> ({hovered.orderCount} đơn)
          </span>
        ) : (
          <span>Di chuột lên từng cột để xem chi tiết ngày.</span>
        )}
      </div>

      <svg
        viewBox={`0 0 ${W} ${H}`}
        className="w-full h-auto"
        role="img"
        aria-label="Biểu đồ cột doanh thu theo ngày"
      >
        {ticks.map((t) => {
          const y = pad.top + plotH * (1 - t);
          return (
            <g key={t}>
              <line
                x1={pad.left}
                x2={W - pad.right}
                y1={y}
                y2={y}
                stroke="currentColor"
                className="text-roast/15"
                strokeDasharray={t === 0 ? undefined : '4 4'}
              />
              <text
                x={pad.left - 8}
                y={y + 4}
                textAnchor="end"
                className="fill-roast/70 text-[11px]"
              >
                {compactVnd(maxRev * t)}
              </text>
            </g>
          );
        })}

        {data.map((d, i) => {
          const barH = d.revenue > 0 ? Math.max(3, (d.revenue / maxRev) * plotH) : 0;
          const x = pad.left + i * slotW + (slotW - barW) / 2;
          const y = pad.top + plotH - barH;
          const isActive = hovered?.date === d.date;
          return (
            <g
              key={d.date}
              onMouseEnter={() => setHovered(d)}
              onMouseLeave={() => setHovered(null)}
              className="cursor-pointer"
            >
              <rect
                x={x}
                y={y}
                width={barW}
                height={barH}
                rx={4}
                className={clsx(
                  'transition-colors',
                  isActive ? 'fill-caramel' : 'fill-espresso/85 hover:fill-caramel',
                )}
              >
                <title>{`${shortDate(d.date)}: ${formatVND(d.revenue)} (${d.orderCount} đơn)`}</title>
              </rect>
              {i % labelEvery === 0 && (
                <text
                  x={x + barW / 2}
                  y={H - 12}
                  textAnchor="middle"
                  className="fill-roast/80 text-[11px]"
                >
                  {shortDate(d.date)}
                </text>
              )}
            </g>
          );
        })}
      </svg>
    </div>
  );
}

function HourlyRevenueChart({ data }: { data: HourlyPoint[] }) {
  const [hovered, setHovered] = useState<HourlyPoint | null>(null);

  const normalized = useMemo(() => {
    const map = new Map<number, HourlyPoint>();
    for (const p of data) map.set(p.hour, p);
    return Array.from({ length: 24 }, (_, hour) => map.get(hour) ?? { hour, revenue: 0, orderCount: 0 });
  }, [data]);

  const maxRev = Math.max(...normalized.map((p) => p.revenue), 0);
  const peakHours = maxRev > 0 ? normalized.filter((p) => p.revenue === maxRev).map((p) => p.hour) : [];

  const W = 720;
  const H = 240;
  const pad = { top: 20, right: 16, bottom: 36, left: 56 };
  const plotW = W - pad.left - pad.right;
  const plotH = H - pad.top - pad.bottom;
  const scaleMax = Math.max(maxRev, 1);
  const slotW = plotW / 24;
  const barW = Math.max(8, slotW * 0.68);
  const ticks = [0, 0.5, 1];

  return (
    <div className="space-y-2">
      <div className="min-h-5 text-xs text-roast flex flex-wrap items-center justify-between gap-2">
        {hovered ? (
          <span>
            <strong className="text-espresso">{hovered.hour}h–{hovered.hour + 1}h</strong>:{' '}
            <strong className="text-espresso">{formatVND(hovered.revenue)}</strong> ({hovered.orderCount} đơn)
          </span>
        ) : (
          <span>Khung giờ 0h–23h (múi giờ +07:00).</span>
        )}
        {peakHours.length > 0 && (
          <Badge className="bg-caramel/20 text-espresso">
            Giờ cao điểm: {peakHours.map((h) => `${h}h`).join(', ')} ({formatVND(maxRev)})
          </Badge>
        )}
      </div>

      <svg
        viewBox={`0 0 ${W} ${H}`}
        className="w-full h-auto"
        role="img"
        aria-label="Biểu đồ cột doanh thu theo giờ từ 0h đến 23h"
      >
        {ticks.map((t) => {
          const y = pad.top + plotH * (1 - t);
          return (
            <g key={t}>
              <line
                x1={pad.left}
                x2={W - pad.right}
                y1={y}
                y2={y}
                stroke="currentColor"
                className="text-roast/15"
                strokeDasharray={t === 0 ? undefined : '4 4'}
              />
              <text
                x={pad.left - 8}
                y={y + 4}
                textAnchor="end"
                className="fill-roast/70 text-[11px]"
              >
                {compactVnd(scaleMax * t)}
              </text>
            </g>
          );
        })}

        {normalized.map((p) => {
          const barH = p.revenue > 0 ? Math.max(3, (p.revenue / scaleMax) * plotH) : 0;
          const x = pad.left + p.hour * slotW + (slotW - barW) / 2;
          const y = pad.top + plotH - barH;
          const isPeak = maxRev > 0 && p.revenue === maxRev;
          const isActive = hovered?.hour === p.hour;
          return (
            <g
              key={p.hour}
              onMouseEnter={() => setHovered(p)}
              onMouseLeave={() => setHovered(null)}
              className="cursor-pointer"
            >
              <rect
                x={x}
                y={y}
                width={barW}
                height={barH}
                rx={3}
                data-hour={p.hour}
                data-peak={isPeak ? 'true' : 'false'}
                className={clsx(
                  'transition-colors',
                  isPeak
                    ? 'fill-caramel'
                    : isActive
                      ? 'fill-espresso'
                      : 'fill-espresso/75 hover:fill-espresso',
                )}
              >
                <title>{`${p.hour}h–${p.hour + 1}h: ${formatVND(p.revenue)} (${p.orderCount} đơn)`}</title>
              </rect>
              {p.hour % 2 === 0 && (
                <text
                  x={x + barW / 2}
                  y={H - 12}
                  textAnchor="middle"
                  className={clsx(
                    'text-[11px]',
                    isPeak ? 'fill-caramel font-semibold' : 'fill-roast/80',
                  )}
                >
                  {p.hour}h
                </text>
              )}
            </g>
          );
        })}
      </svg>
    </div>
  );
}

export function AdminReportsPage() {
  const user = useAuthStore((s) => s.user);
  const canViewShifts = hasPerm(user, 'SHIFT_VIEW_ALL');
  const inRouter = useInRouterContext();
  const today = useMemo(() => todayVn(), []);
  const [activeTab, setActiveTab] = useState<'overview' | 'retention' | 'shifts'>('overview');
  const [from, setFrom] = useState<string>(() => shiftIsoDate(today, -6));
  const [to, setTo] = useState<string>(() => today);
  const [productSort, setProductSort] = useState<ReportProductSort>('top');
  const [exportType, setExportType] = useState<ReportExportType>('daily');
  const [exporting, setExporting] = useState(false);

  const rangeValid = Boolean(from && to && from <= to);

  const featuresQ = useQuery({
    queryKey: ['system-features'],
    queryFn: systemApi.features,
  });

  const overviewQ = useQuery({
    queryKey: ['reports', 'overview', from, to],
    queryFn: () => reportsApi.overview(from, to),
    enabled: rangeValid,
  });

  const dailyQ = useQuery({
    queryKey: ['reports', 'daily', from, to],
    queryFn: () => reportsApi.dailyRevenue(from, to),
    enabled: rangeValid,
  });

  const hourlyQ = useQuery({
    queryKey: ['reports', 'hourly', from, to],
    queryFn: () => reportsApi.hourlyRevenue(from, to),
    enabled: rangeValid,
  });

  const productsQ = useQuery({
    queryKey: ['reports', 'products', from, to, productSort],
    queryFn: () => reportsApi.products(from, to, productSort, 10),
    enabled: rangeValid,
  });

  const retentionQ = useQuery({
    queryKey: ['reports', 'retention', from, to],
    queryFn: () => reportsApi.retention(from, to),
    enabled: rangeValid,
    retry: false,
  });

  const shiftsQ = useQuery({
    queryKey: ['reports', 'shifts', from, to],
    queryFn: () => shiftsApi.list({ from, to, page: 0, size: 20 }),
    enabled: rangeValid && activeTab === 'shifts' && canViewShifts,
    retry: false,
  });

  const applyPreset = (days: number) => {
    const end = todayVn();
    setTo(end);
    setFrom(shiftIsoDate(end, -(days - 1)));
  };

  const activePreset = useMemo(() => {
    if (to !== today) return null;
    if (from === today) return 1;
    if (from === shiftIsoDate(today, -6)) return 7;
    if (from === shiftIsoDate(today, -29)) return 30;
    return null;
  }, [from, to, today]);

  const handleExport = async () => {
    if (!rangeValid) return;
    setExporting(true);
    try {
      const rawBlob = await reportsApi.exportCsv(exportType, from, to);
      const csvBlob = await ensureUtf8BomBlob(rawBlob);
      const url = URL.createObjectURL(csvBlob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `report-${exportType}-${from}-${to}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      toast.success('Đã tải xuống báo cáo CSV.');
    } catch (e) {
      toast.error(errMsg(e));
    } finally {
      setExporting(false);
    }
  };

  const refetchAll = () => {
    void overviewQ.refetch();
    void dailyQ.refetch();
    void hourlyQ.refetch();
    void productsQ.refetch();
    void retentionQ.refetch();
  };

  const financeEnabled = featuresQ.data?.features.finance === true;
  const overview = overviewQ.data;
  const hasFinanceData = Boolean(overview && overview.grossProfit !== null);
  const showFinanceTier2Note = !financeEnabled;
  const hasProductCogs = (productsQ.data ?? []).some((p) => p.cogs !== null && p.cogs !== undefined);

  const reportTabs = useMemo(() => {
    const base: { id: 'overview' | 'retention' | 'shifts'; label: string }[] = [
      { id: 'overview', label: 'Tổng quan' },
      { id: 'retention', label: 'Khách quay lại' },
    ];
    if (canViewShifts) {
      base.push({ id: 'shifts', label: 'Ca tiền mặt' });
    }
    return base;
  }, [canViewShifts]);

  return (
    <div className="space-y-6 max-w-6xl mx-auto">
      {/* Header & Controls */}
      <div className="flex flex-col lg:flex-row lg:items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-heading font-bold flex items-center gap-2">
            <BarChart3 className="w-6 h-6 text-caramel" />
            Báo cáo doanh thu
          </h1>
          <p className="text-sm text-roast mt-0.5">
            Tổng quan doanh thu, giờ cao điểm và hiệu quả món ăn theo khoảng ngày (+07:00).
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Select
            aria-label="Loại báo cáo xuất CSV"
            value={exportType}
            onChange={(e) => setExportType(e.target.value as ReportExportType)}
            className="w-auto min-w-[140px]"
          >
            <option value="daily">CSV: Theo ngày</option>
            <option value="hourly">CSV: Theo giờ</option>
            <option value="products">CSV: Theo món</option>
          </Select>
          <Button
            variant="secondary"
            onClick={handleExport}
            loading={exporting}
            disabled={!rangeValid}
          >
            <Download className="w-4 h-4" />
            Xuất CSV
          </Button>
          <Button variant="ghost" onClick={refetchAll} aria-label="Làm mới dữ liệu">
            <RefreshCw className="w-4 h-4" />
          </Button>
        </div>
      </div>

      {/* Tabs */}
      <Tabs value={activeTab} onChange={setActiveTab} tabs={reportTabs} />

      {/* Date Range Filter */}
      <Card className="p-4">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-3">
          <div className="flex flex-wrap items-center gap-2">
            <Calendar className="w-4 h-4 text-caramel hidden sm:block" />
            <Button
              size="sm"
              variant={activePreset === 1 ? 'primary' : 'secondary'}
              onClick={() => applyPreset(1)}
            >
              Hôm nay
            </Button>
            <Button
              size="sm"
              variant={activePreset === 7 ? 'primary' : 'secondary'}
              onClick={() => applyPreset(7)}
            >
              7 ngày
            </Button>
            <Button
              size="sm"
              variant={activePreset === 30 ? 'primary' : 'secondary'}
              onClick={() => applyPreset(30)}
            >
              30 ngày
            </Button>
          </div>

          <div className="flex flex-wrap items-center gap-2 text-sm">
            <label className="flex items-center gap-1.5">
              <span className="text-roast whitespace-nowrap">Từ ngày</span>
              <input
                type="date"
                aria-label="Từ ngày"
                value={from}
                max={to}
                onChange={(e) => setFrom(e.target.value)}
                className="rounded-xl border border-roast/20 bg-white px-2.5 py-1.5 text-sm focus:outline-none focus:ring-2 focus:ring-caramel/50"
              />
            </label>
            <label className="flex items-center gap-1.5">
              <span className="text-roast whitespace-nowrap">Đến ngày</span>
              <input
                type="date"
                aria-label="Đến ngày"
                value={to}
                min={from}
                onChange={(e) => setTo(e.target.value)}
                className="rounded-xl border border-roast/20 bg-white px-2.5 py-1.5 text-sm focus:outline-none focus:ring-2 focus:ring-caramel/50"
              />
            </label>
          </div>
        </div>
        {!rangeValid && (
          <p className="text-xs text-brick mt-2" role="alert">
            Ngày bắt đầu không được lớn hơn ngày kết thúc.
          </p>
        )}
      </Card>

      {activeTab === 'retention' ? (
        <Card className="p-6 space-y-4">
          <div className="flex items-center justify-between gap-2">
            <h2 className="font-heading font-semibold text-lg flex items-center gap-2">
              <Users className="w-5 h-5 text-caramel" />
              Phân tích khách quay lại ({shortDate(from)} – {shortDate(to)})
            </h2>
          </div>
          {retentionQ.isLoading ? (
            <div className="flex justify-center py-8"><Spinner /></div>
          ) : retentionQ.isError ? (
            isApiError(retentionQ.error) && retentionQ.error.isFeatureUnavailable ? (
              <div
                className="rounded-xl border border-dashed border-roast/25 bg-cream/70 p-4 space-y-1.5 text-sm"
                data-testid="retention-tier2-note"
              >
                <Badge className="bg-amber-100 text-amber-800">Cần bật tầng 2</Badge>
                <p className="text-roast text-xs">
                  Thống kê khách mới và khách quay lại cần bật tầng 2 (CRM / khách hàng thành viên).
                </p>
              </div>
            ) : (
              <p className="text-sm text-brick" role="alert">{errMsg(retentionQ.error)}</p>
            )
          ) : retentionQ.data ? (
            <div className="space-y-4">
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                <div className="rounded-xl bg-cream/70 p-4">
                  <p className="text-xs uppercase text-roast">Tỷ lệ khách quay lại</p>
                  <p className="text-3xl font-heading font-bold text-espresso mt-1" data-testid="retention-rate">
                    {retentionQ.data.returningRate.toFixed(1)}%
                  </p>
                </div>
                <div className="rounded-xl bg-cream/70 p-4">
                  <p className="text-xs uppercase text-roast">Khách mới</p>
                  <p className="text-3xl font-heading font-bold text-espresso mt-1">
                    {retentionQ.data.newCustomers.toLocaleString('vi-VN')}
                  </p>
                </div>
                <div className="rounded-xl bg-cream/70 p-4">
                  <p className="text-xs uppercase text-roast">Khách quay lại</p>
                  <p className="text-3xl font-heading font-bold text-sage mt-1">
                    {retentionQ.data.returningCustomers.toLocaleString('vi-VN')}
                  </p>
                </div>
              </div>
              <div className="h-3 rounded-full bg-roast/10 overflow-hidden">
                <div
                  className="h-full bg-sage rounded-full transition-all"
                  style={{ width: `${Math.min(100, Math.max(0, retentionQ.data.returningRate))}%` }}
                />
              </div>
            </div>
          ) : null}
        </Card>
      ) : activeTab === 'shifts' ? (
        <Card className="p-6 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 className="font-heading font-semibold text-lg flex items-center gap-2">
                <Wallet className="w-5 h-5 text-caramel" />
                Ca tiền mặt
              </h2>
              <p className="text-xs text-roast mt-0.5">
                Theo dõi đóng/mở ca, tiền mặt dự kiến và chênh lệch cuối ca.
              </p>
            </div>
            {inRouter ? (
              <Link
                to="/staff/shifts"
                className="inline-flex items-center gap-2 rounded-xl bg-espresso text-foam px-4 py-2 text-sm font-medium hover:bg-roast"
              >
                Mở trang quản lý ca <ArrowRight className="w-4 h-4" />
              </Link>
            ) : (
              <a
                href="/staff/shifts"
                className="inline-flex items-center gap-2 rounded-xl bg-espresso text-foam px-4 py-2 text-sm font-medium hover:bg-roast"
              >
                Mở trang quản lý ca <ArrowRight className="w-4 h-4" />
              </a>
            )}
          </div>
          {shiftsQ.isLoading ? (
            <div className="flex justify-center py-8"><Spinner /></div>
          ) : shiftsQ.isError ? (
            <p className="text-sm text-brick" role="alert">{errMsg(shiftsQ.error)}</p>
          ) : !shiftsQ.data || shiftsQ.data.content.length === 0 ? (
            <Empty title="Chưa có ca tiền mặt nào" hint="Mở trang Ca tiền mặt để xem hoặc mở ca mới." />
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-sm">
                <thead>
                  <tr className="border-b border-roast/15 text-left text-xs uppercase text-roast">
                    <th className="py-2 pr-3">Thu ngân</th>
                    <th className="py-2 px-3">Mở ca</th>
                    <th className="py-2 px-3">Trạng thái</th>
                    <th className="py-2 px-3 text-right">Dự kiến</th>
                    <th className="py-2 pl-3 text-right">Chênh lệch</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-roast/10">
                  {shiftsQ.data.content.map((s) => (
                    <tr key={s.id} className="hover:bg-cream/60">
                      <td className="py-2.5 pr-3 font-medium text-espresso">{s.cashierName}</td>
                      <td className="py-2.5 px-3 text-roast">{formatDateTime(s.openedAt)}</td>
                      <td className="py-2.5 px-3">
                        <Badge className={s.status === 'OPEN' ? 'bg-sage/20 text-sage' : 'bg-roast/10 text-roast'}>
                          {s.status === 'OPEN' ? 'Đang mở' : 'Đã chốt'}
                        </Badge>
                      </td>
                      <td className="py-2.5 px-3 text-right tabular-nums">{formatVND(s.expectedCash)}</td>
                      <td className={clsx('py-2.5 pl-3 text-right tabular-nums font-medium', s.variance && s.variance !== 0 ? 'text-brick' : 'text-sage')}>
                        {s.variance !== null ? formatVND(s.variance) : '—'}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      ) : (
      <>
      {/* Overview KPI Cards */}
      {overviewQ.isLoading ? (
        <div className="flex justify-center py-12">
          <Spinner />
        </div>
      ) : overviewQ.isError ? (
        <Card className="p-6 text-center space-y-3" >
          <p className="text-brick font-medium" role="alert">
            {errMsg(overviewQ.error)}
          </p>
          <Button variant="secondary" size="sm" onClick={() => overviewQ.refetch()}>
            Thử lại
          </Button>
        </Card>
      ) : overview ? (
        <>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            <Card className="p-4 space-y-1">
              <p className="text-xs uppercase tracking-wide text-roast font-medium">Doanh thu</p>
              <p className="text-2xl font-heading font-bold text-espresso" data-testid="kpi-revenue">
                {formatVND(overview.revenue)}
              </p>
              <p className="text-xs text-roast/70">
                {shortDate(overview.from)} – {shortDate(overview.to)}
              </p>
            </Card>

            <Card className="p-4 space-y-1">
              <p className="text-xs uppercase tracking-wide text-roast font-medium">Số đơn</p>
              <p className="text-2xl font-heading font-bold text-espresso" data-testid="kpi-orders">
                {overview.orderCount.toLocaleString('vi-VN')}
              </p>
              <p className="text-xs text-roast/70">Đơn hoàn tất</p>
            </Card>

            <Card className="p-4 space-y-1">
              <p className="text-xs uppercase tracking-wide text-roast font-medium">Giá trị đơn trung bình</p>
              <p className="text-2xl font-heading font-bold text-espresso" data-testid="kpi-aov">
                {formatVND(overview.avgOrderValue)}
              </p>
              <p className="text-xs text-roast/70">Doanh thu / số đơn</p>
            </Card>

            <Card className="p-4 space-y-1">
              <p className="text-xs uppercase tracking-wide text-roast font-medium">Tổng giảm giá &amp; hoàn tiền</p>
              <p className="text-2xl font-heading font-bold text-brick" data-testid="kpi-discount-refund">
                {formatVND(overview.discountTotal + overview.refundTotal)}
              </p>
              <p className="text-xs text-roast/70">
                Giảm giá: {formatVND(overview.discountTotal)} · Hoàn: {formatVND(overview.refundTotal)}
              </p>
            </Card>
          </div>

          {/* Profit after COGS & Channel/Payment Summary */}
          <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
            <Card className="p-5 space-y-3 lg:col-span-2">
              {(hasFinanceData || showFinanceTier2Note) && (
                <>
                  <div className="flex items-center justify-between gap-2">
                    <h2 className="font-heading font-semibold text-lg flex items-center gap-2">
                      <TrendingUp className="w-5 h-5 text-caramel" />
                      Lợi nhuận sau giá vốn
                    </h2>
                    {showFinanceTier2Note && (
                      <Badge className="bg-amber-100 text-amber-800">Tầng 2</Badge>
                    )}
                  </div>

                  {showFinanceTier2Note ? (
                    <div
                      className="rounded-xl border border-dashed border-roast/25 bg-cream/70 p-4 flex items-start gap-3"
                      data-testid="finance-tier2-note"
                    >
                      <Lock className="w-5 h-5 text-caramel shrink-0 mt-0.5" />
                      <div className="space-y-1 text-sm">
                        <p className="font-semibold text-espresso">
                          Cần bật tầng 2 (inventory-service &amp; REPORT_FINANCE)
                        </p>
                        <p className="text-roast text-xs">
                          Giá vốn nguyên liệu (COGS) và lợi nhuận gộp chỉ được tính khi hệ thống kết nối kho nguyên liệu ở tầng 2 và tài khoản có quyền REPORT_FINANCE.
                        </p>
                      </div>
                    </div>
                  ) : hasFinanceData ? (
                    <div className="grid grid-cols-1 sm:grid-cols-3 gap-3" data-testid="finance-profit-cards">
                      <div className="rounded-xl bg-cream/70 p-3">
                        <p className="text-xs text-roast">Giá vốn (COGS)</p>
                        <p className="text-lg font-bold text-espresso" data-testid="kpi-cogs">{formatVND(overview.cogs)}</p>
                      </div>
                      <div className="rounded-xl bg-cream/70 p-3">
                        <p className="text-xs text-roast">Lợi nhuận gộp</p>
                        <p className="text-lg font-bold text-sage" data-testid="kpi-gross-profit">{formatVND(overview.grossProfit)}</p>
                      </div>
                      <div className="rounded-xl bg-cream/70 p-3">
                        <p className="text-xs text-roast">Biên lợi nhuận</p>
                        <p className="text-lg font-bold text-espresso" data-testid="kpi-gross-margin">
                          {overview.grossMarginPct !== null ? `${overview.grossMarginPct.toFixed(1)}%` : '—'}
                        </p>
                      </div>
                    </div>
                  ) : null}
                </>
              )}

              {(Object.keys(overview.byChannel).length > 0 || Object.keys(overview.byPaymentMethod).length > 0) && (
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 pt-2 border-t border-roast/10 text-sm">
                  <div>
                    <p className="text-xs font-semibold uppercase tracking-wide text-roast mb-1.5">Theo kênh bán</p>
                    <div className="space-y-1">
                      {Object.entries(overview.byChannel).map(([ch, val]) => (
                        <div key={ch} className="flex justify-between">
                          <span className="text-roast">{CHANNEL_LABEL[ch as OrderChannel] ?? ch}</span>
                          <span className="font-medium text-espresso">{formatVND(val)}</span>
                        </div>
                      ))}
                    </div>
                  </div>
                  <div>
                    <p className="text-xs font-semibold uppercase tracking-wide text-roast mb-1.5">Theo thanh toán</p>
                    <div className="space-y-1">
                      {Object.entries(overview.byPaymentMethod).map(([pm, val]) => (
                        <div key={pm} className="flex justify-between">
                          <span className="text-roast">{METHOD_LABEL[pm as PaymentMethod] ?? pm}</span>
                          <span className="font-medium text-espresso">{formatVND(val)}</span>
                        </div>
                      ))}
                    </div>
                  </div>
                </div>
              )}
            </Card>

            {/* Retention Card */}
            <Card className="p-5 space-y-3">
              <div className="flex items-center justify-between gap-2">
                <h2 className="font-heading font-semibold text-lg flex items-center gap-2">
                  <Users className="w-5 h-5 text-caramel" />
                  Khách quay lại
                </h2>
              </div>

              {retentionQ.isLoading ? (
                <div className="flex justify-center py-6">
                  <Spinner />
                </div>
              ) : retentionQ.isError ? (
                isApiError(retentionQ.error) && retentionQ.error.isFeatureUnavailable ? (
                  <div
                    className="rounded-xl border border-dashed border-roast/25 bg-cream/70 p-4 space-y-1.5 text-sm"
                    data-testid="retention-tier2-note"
                  >
                    <Badge className="bg-amber-100 text-amber-800">Cần bật tầng 2</Badge>
                    <p className="text-roast text-xs">
                      Thống kê khách mới và khách quay lại cần bật tầng 2 (CRM / khách hàng thành viên).
                    </p>
                  </div>
                ) : (
                  <p className="text-sm text-brick" role="alert">
                    {errMsg(retentionQ.error)}
                  </p>
                )
              ) : retentionQ.data ? (
                retentionQ.data.newCustomers === 0 && retentionQ.data.returningCustomers === 0 ? (
                  <Empty title="Chưa có dữ liệu khách" hint="Chưa ghi nhận đơn có tài khoản khách hàng." />
                ) : (
                  <div className="space-y-3">
                    <div className="rounded-xl bg-cream/70 p-3 text-center">
                      <p className="text-xs text-roast">Tỷ lệ khách quay lại</p>
                      <p className="text-2xl font-heading font-bold text-espresso">
                        {retentionQ.data.returningRate.toFixed(1)}%
                      </p>
                    </div>
                    <div className="grid grid-cols-2 gap-2 text-sm">
                      <div className="rounded-xl bg-cream/50 p-3">
                        <p className="text-xs text-roast">Khách mới</p>
                        <p className="font-bold text-espresso">
                          {retentionQ.data.newCustomers.toLocaleString('vi-VN')}
                        </p>
                      </div>
                      <div className="rounded-xl bg-cream/50 p-3">
                        <p className="text-xs text-roast">Quay lại</p>
                        <p className="font-bold text-sage">
                          {retentionQ.data.returningCustomers.toLocaleString('vi-VN')}
                        </p>
                      </div>
                    </div>
                  </div>
                )
              ) : null}
            </Card>
          </div>
        </>
      ) : null}

      {/* Daily Revenue Chart */}
      <Card className="p-5 space-y-3">
        <h2 className="font-heading font-semibold text-lg flex items-center gap-2">
          <BarChart3 className="w-5 h-5 text-caramel" />
          Doanh thu theo ngày
        </h2>
        {dailyQ.isLoading ? (
          <div className="flex justify-center py-10">
            <Spinner />
          </div>
        ) : dailyQ.isError ? (
          <p className="text-sm text-brick text-center py-6" role="alert">
            {errMsg(dailyQ.error)}
          </p>
        ) : (
          <DailyRevenueChart data={dailyQ.data ?? []} />
        )}
      </Card>

      {/* Hourly Revenue Chart */}
      <Card className="p-5 space-y-3">
        <h2 className="font-heading font-semibold text-lg flex items-center gap-2">
          <Clock className="w-5 h-5 text-caramel" />
          Doanh thu theo giờ (0h–23h)
        </h2>
        {hourlyQ.isLoading ? (
          <div className="flex justify-center py-10">
            <Spinner />
          </div>
        ) : hourlyQ.isError ? (
          <p className="text-sm text-brick text-center py-6" role="alert">
            {errMsg(hourlyQ.error)}
          </p>
        ) : (
          <HourlyRevenueChart data={hourlyQ.data ?? []} />
        )}
      </Card>

      {/* Top / Slow Products Table */}
      <Card className="p-5 space-y-4">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <h2 className="font-heading font-semibold text-lg">Top món bán chạy</h2>
          <div className="flex items-center gap-1.5">
            <Button
              size="sm"
              variant={productSort === 'top' ? 'primary' : 'secondary'}
              onClick={() => setProductSort('top')}
            >
              Bán chạy nhất
            </Button>
            <Button
              size="sm"
              variant={productSort === 'slow' ? 'primary' : 'secondary'}
              onClick={() => setProductSort('slow')}
            >
              Bán chậm nhất
            </Button>
          </div>
        </div>

        {productsQ.isLoading ? (
          <div className="flex justify-center py-8">
            <Spinner />
          </div>
        ) : productsQ.isError ? (
          <p className="text-sm text-brick text-center py-6" role="alert">
            {errMsg(productsQ.error)}
          </p>
        ) : !productsQ.data || productsQ.data.length === 0 ? (
          <Empty title="Chưa có dữ liệu món" hint="Chưa có món nào được bán trong khoảng ngày này." />
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr className="border-b border-roast/15 text-left text-xs uppercase text-roast">
                  <th className="py-2 pr-3 w-10">#</th>
                  <th className="py-2 pr-3">Tên món</th>
                  <th className="py-2 px-3 text-right">Số lượng</th>
                  <th className="py-2 px-3 text-right">Doanh thu</th>
                  {hasProductCogs && (
                    <>
                      <th className="py-2 px-3 text-right">Giá vốn</th>
                      <th className="py-2 pl-3 text-right">Biên</th>
                    </>
                  )}
                </tr>
              </thead>
              <tbody className="divide-y divide-roast/10">
                {productsQ.data.map((item, idx) => {
                  const marginPct =
                    item.grossMarginPct !== null && item.grossMarginPct !== undefined
                      ? item.grossMarginPct
                      : item.cogs !== null && item.cogs !== undefined && item.revenue > 0
                        ? ((item.revenue - item.cogs) / item.revenue) * 100
                        : null;
                  return (
                    <tr key={item.productId} className="hover:bg-cream/60">
                      <td className="py-2.5 pr-3 text-roast font-medium">{idx + 1}</td>
                      <td className="py-2.5 pr-3 font-medium text-espresso">{item.productName}</td>
                      <td className="py-2.5 px-3 text-right tabular-nums">
                        {item.quantity.toLocaleString('vi-VN')}
                      </td>
                      <td className="py-2.5 px-3 text-right font-semibold tabular-nums text-espresso">
                        {formatVND(item.revenue)}
                      </td>
                      {hasProductCogs && (
                        <>
                          <td className="py-2.5 px-3 text-right tabular-nums text-roast">
                            {item.cogs !== null && item.cogs !== undefined ? formatVND(item.cogs) : '—'}
                          </td>
                          <td className="py-2.5 pl-3 text-right tabular-nums font-medium text-sage">
                            {marginPct !== null ? `${marginPct.toFixed(1)}%` : '—'}
                          </td>
                        </>
                      )}
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </Card>
      </>
      )}
    </div>
  );
}
