import type { Invoice as Inv } from '@/types/api';
import { formatVND, formatDateTime } from '@/lib/format';
import { METHOD_LABEL } from '@/lib/labels';
import { Button } from './kit';
import { Printer } from 'lucide-react';

export function InvoiceView({ inv }: { inv: Inv }) {
  return (
    <div>
      <div id="print-area" className="font-mono text-xs bg-white p-4 rounded-lg border border-roast/10 max-w-xs mx-auto">
        <div className="text-center mb-2"><b className="text-sm">{inv.branchName}</b><br />{inv.branchAddress}<br />ĐT {inv.branchPhone}</div>
        <div className="text-center font-bold my-2">HOÁ ĐƠN {inv.number}</div>
        <div>Đơn {inv.orderCode} · {formatDateTime(inv.issuedAt)}</div>
        {inv.cashierName && <div>Thu ngân: {inv.cashierName}</div>}
        <hr className="my-2 border-dashed" />
        {inv.lines.map((l, i) => (
          <div key={i} className="mb-1">
            <div className="flex justify-between"><span>{l.quantity}× {l.name}</span><span>{formatVND(l.lineTotal)}</span></div>
            {l.options.length > 0 && <div className="pl-3 text-roast/70">{l.options.join(', ')}</div>}
          </div>
        ))}
        <hr className="my-2 border-dashed" />
        <Row l="Tạm tính" v={inv.subtotal} />
        {inv.voucherDiscount > 0 && <Row l="Voucher" v={-inv.voucherDiscount} />}
        {inv.pointsDiscount > 0 && <Row l="Điểm" v={-inv.pointsDiscount} />}
        {inv.deliveryFee > 0 && <Row l="Phí giao" v={inv.deliveryFee} />}
        <div className="flex justify-between font-bold text-sm mt-1"><span>TỔNG</span><span>{formatVND(inv.total)}</span></div>
        <div className="mt-1">Thanh toán: {METHOD_LABEL[inv.paymentMethod]}</div>
        {inv.tendered !== null && <Row l="Khách đưa" v={inv.tendered} />}
        {inv.change !== null && <Row l="Tiền thừa" v={inv.change} />}
        <div className="text-center mt-3">{inv.footer}</div>
      </div>
      <div className="text-center mt-3 print:hidden"><Button variant="secondary" onClick={() => window.print()}><Printer className="w-4 h-4" />In hoá đơn</Button></div>
    </div>
  );
}
const Row = ({ l, v }: { l: string; v: number }) => <div className="flex justify-between"><span>{l}</span><span>{formatVND(v)}</span></div>;
