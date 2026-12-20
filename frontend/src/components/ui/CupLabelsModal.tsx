import { useQuery } from '@tanstack/react-query';
import { Printer } from 'lucide-react';
import { staffApi } from '@/api/endpoints';
import { Button, Modal } from './kit';
import { QueryBoundary } from './QueryBoundary';
import { formatTime } from '@/lib/format';

export function CupLabelsModal({ orderId, onClose }: { orderId: number | null; onClose: () => void }) {
  const q = useQuery({
    queryKey: ['labels', orderId],
    queryFn: () => staffApi.labels(orderId!),
    enabled: orderId !== null,
  });

  return (
    <Modal open={orderId !== null} onClose={onClose} title="In tem ly" wide>
      <QueryBoundary q={q}>
        {(labels) => (
          <div>
            <div id="print-area" className="grid gap-3 sm:grid-cols-2">
              {labels.map((l, idx) => (
                <div key={idx} className="bg-white border border-dashed border-roast/30 rounded-xl p-3 font-mono text-xs">
                  <div className="flex justify-between font-bold text-espresso">
                    <span>{l.orderCode}</span>
                    <span>{l.sequence}</span>
                  </div>
                  <div className="text-roast/80 mt-0.5">{l.label} · {formatTime(l.printedAt)}</div>
                  <div className="font-bold text-sm mt-1.5 text-espresso">{l.productName}</div>
                  {l.options.length > 0 && <div className="text-roast mt-0.5">{l.options.join(' / ')}</div>}
                  {l.note && <div className="mt-1 bg-amber-100 text-amber-900 px-1.5 py-0.5 rounded font-semibold">Ghi chú: {l.note}</div>}
                </div>
              ))}
            </div>
            <div className="flex justify-end gap-2 mt-4 print:hidden">
              <Button variant="secondary" onClick={onClose}>Đóng</Button>
              <Button onClick={() => window.print()}><Printer className="w-4 h-4" />In {labels.length} tem</Button>
            </div>
          </div>
        )}
      </QueryBoundary>
    </Modal>
  );
}

