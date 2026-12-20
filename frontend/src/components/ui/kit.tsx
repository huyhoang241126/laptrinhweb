import * as Dialog from '@radix-ui/react-dialog';
import { X, Loader2 } from 'lucide-react';
import { clsx } from 'clsx';
import type { ButtonHTMLAttributes, InputHTMLAttributes, ReactNode, SelectHTMLAttributes, TextareaHTMLAttributes } from 'react';
import { forwardRef } from 'react';

type Variant = 'primary' | 'secondary' | 'danger' | 'ghost';
const variants: Record<Variant, string> = {
  primary: 'bg-espresso text-foam hover:bg-roast',
  secondary: 'bg-foam text-espresso border border-roast/20 hover:bg-roast/5',
  danger: 'bg-brick text-white hover:bg-brick/90',
  ghost: 'text-roast hover:bg-roast/10',
};
export function Button({ variant = 'primary', loading, className, children, disabled, size = 'md', ...p }: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: Variant; loading?: boolean; size?: 'sm' | 'md' | 'lg' }) {
  return (
    <button {...p} disabled={disabled || loading}
      className={clsx('inline-flex items-center justify-center gap-2 rounded-xl font-medium transition-colors disabled:opacity-50 disabled:cursor-not-allowed',
        size === 'sm' ? 'px-3 py-1.5 text-sm' : size === 'lg' ? 'px-6 py-3.5 text-base' : 'px-4 py-2.5 text-sm', variants[variant], className)}>
      {loading && <Loader2 className="w-4 h-4 animate-spin" />}{children}
    </button>
  );
}

export const Card = ({ className, children }: { className?: string; children: ReactNode }) =>
  <div className={clsx('bg-foam rounded-2xl border border-roast/10 shadow-sm', className)}>{children}</div>;

export const Badge = ({ className, children }: { className?: string; children: ReactNode }) =>
  <span className={clsx('inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-medium', className ?? 'bg-roast/10 text-roast')}>{children}</span>;

const inputCls = 'w-full rounded-xl border border-roast/20 bg-white px-3 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-caramel/50';
export const Input = forwardRef<HTMLInputElement, InputHTMLAttributes<HTMLInputElement>>(({ className, ...p }, ref) => <input ref={ref} {...p} className={clsx(inputCls, className)} />);
Input.displayName = 'Input';
export const Select = forwardRef<HTMLSelectElement, SelectHTMLAttributes<HTMLSelectElement>>(({ className, ...p }, ref) => <select ref={ref} {...p} className={clsx(inputCls, className)} />);
Select.displayName = 'Select';
export const Textarea = forwardRef<HTMLTextAreaElement, TextareaHTMLAttributes<HTMLTextAreaElement>>(({ className, ...p }, ref) => <textarea ref={ref} {...p} className={clsx(inputCls, className)} />);
Textarea.displayName = 'Textarea';

export function Field({ label, error, children, hint }: { label: string; error?: string; hint?: string; children: ReactNode }) {
  return (
    <label className="block space-y-1">
      <span className="text-sm font-medium text-roast">{label}</span>
      {children}
      {hint && !error && <span className="block text-xs text-roast/70">{hint}</span>}
      {error && <span className="block text-xs text-brick">{error}</span>}
    </label>
  );
}

export function Spinner({ className }: { className?: string }) {
  return <Loader2 className={clsx('animate-spin text-caramel', className ?? 'w-6 h-6')} aria-label="Đang tải" />;
}

export function Empty({ title, hint, children }: { title: string; hint?: string; children?: ReactNode }) {
  return <div className="text-center py-12 text-roast"><p className="font-heading text-lg text-espresso">{title}</p>{hint && <p className="text-sm mt-1">{hint}</p>}{children}</div>;
}

export function Modal({ open, onClose, title, children, wide }: { open: boolean; onClose: () => void; title: string; children: ReactNode; wide?: boolean }) {
  return (
    <Dialog.Root open={open} onOpenChange={(o) => !o && onClose()}>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 bg-espresso/50 z-[60]" />
        <Dialog.Content aria-describedby={undefined}
          className={clsx('fixed z-[70] bg-foam shadow-xl p-5 overflow-y-auto max-h-[92vh] inset-x-0 bottom-0 rounded-t-3xl sm:inset-auto sm:left-1/2 sm:top-1/2 sm:-translate-x-1/2 sm:-translate-y-1/2 sm:rounded-2xl w-full', wide ? 'sm:max-w-2xl' : 'sm:max-w-md')}>
          <div className="flex items-start justify-between mb-4">
            <Dialog.Title className="font-heading text-xl font-semibold">{title}</Dialog.Title>
            <Dialog.Close className="p-1 rounded-lg hover:bg-roast/10" aria-label="Đóng"><X className="w-5 h-5" /></Dialog.Close>
          </div>
          {children}
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}

export function Tabs<T extends string>({ tabs, value, onChange }: { tabs: { id: T; label: string }[]; value: T; onChange: (t: T) => void }) {
  return (
    <div className="flex gap-1 overflow-x-auto border-b border-roast/10 mb-4">
      {tabs.map((t) => (
        <button key={t.id} onClick={() => onChange(t.id)}
          className={clsx('px-4 py-2 text-sm font-medium whitespace-nowrap border-b-2 -mb-px', value === t.id ? 'border-caramel text-espresso' : 'border-transparent text-roast hover:text-espresso')}>{t.label}</button>
      ))}
    </div>
  );
}
