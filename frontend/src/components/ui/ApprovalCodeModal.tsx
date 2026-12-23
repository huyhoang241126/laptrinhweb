import { useEffect, useRef, useState } from 'react';
import { KeyRound, ShieldAlert } from 'lucide-react';
import { Button, Field, Input, Modal } from './kit';

export interface ApprovalCodeModalProps {
  open: boolean;
  onClose: () => void;
  onSubmit: (code: string) => void | Promise<void>;
  title?: string;
  description?: string;
  error?: string | null;
  loading?: boolean;
}

export function ApprovalCodeModal({
  open,
  onClose,
  onSubmit,
  title = 'Nhập mã xác nhận quản lý',
  description = 'Thao tác này yêu cầu mã xác nhận 6 số do quản lý ca hoặc chủ quán cấp.',
  error,
  loading = false,
}: ApprovalCodeModalProps) {
  const [code, setCode] = useState('');
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (open) {
      setCode('');
      const t = setTimeout(() => inputRef.current?.focus(), 20);
      return () => clearTimeout(t);
    }
  }, [open]);

  useEffect(() => {
    if (open && error) {
      inputRef.current?.focus();
      inputRef.current?.select();
    }
  }, [open, error]);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (code.length !== 6 || loading) return;
    void onSubmit(code);
  };

  return (
    <Modal open={open} onClose={onClose} title={title}>
      <form onSubmit={handleSubmit} className="space-y-4">
        <div className="flex items-start gap-3 rounded-xl bg-caramel/10 p-3 text-sm text-roast">
          <KeyRound className="w-5 h-5 text-caramel shrink-0 mt-0.5" />
          <p>{description}</p>
        </div>

        <Field label="Mã xác nhận (6 chữ số)">
          <Input
            ref={inputRef}
            aria-label="Mã xác nhận 6 số"
            inputMode="numeric"
            autoComplete="one-time-code"
            maxLength={6}
            placeholder="000000"
            value={code}
            onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
            className="text-center font-mono text-2xl tracking-[0.5em] py-3"
          />
        </Field>

        {error && (
          <div
            role="alert"
            className="flex items-start gap-2 rounded-xl bg-brick/10 border border-brick/20 px-3 py-2.5 text-sm text-brick"
          >
            <ShieldAlert className="w-4 h-4 shrink-0 mt-0.5" />
            <span>{error}</span>
          </div>
        )}

        <div className="flex justify-end gap-2 pt-1">
          <Button type="button" variant="secondary" onClick={onClose} disabled={loading}>
            Đóng
          </Button>
          <Button type="submit" disabled={code.length !== 6} loading={loading}>
            Xác nhận mã
          </Button>
        </div>
      </form>
    </Modal>
  );
}
