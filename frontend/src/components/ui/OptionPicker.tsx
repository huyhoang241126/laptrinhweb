import { useMemo, useState } from 'react';
import type { OptionGroup, OptionSelection, Product } from '@/types/api';
import { formatVND } from '@/lib/format';
import { Minus, Plus } from 'lucide-react';

/** Logic thuần: mặc định, kiểm tra, giá live. */
export function defaultSelections(groups: OptionGroup[]): Record<number, number[]> {
  const r: Record<number, number[]> = {};
  for (const g of groups) {
    const d = g.options.filter((o) => o.isDefault && o.available).map((o) => o.id);
    r[g.id] = g.selectionType === 'SINGLE' ? d.slice(0, 1) : d.slice(0, g.maxSelect || d.length);
  }
  return r;
}
export function validateSelections(groups: OptionGroup[], sel: Record<number, number[]>): Record<number, string> {
  const errs: Record<number, string> = {};
  for (const g of groups) {
    const n = (sel[g.id] ?? []).length;
    const min = g.required ? Math.max(1, g.minSelect) : g.minSelect;
    if (n < min) errs[g.id] = min === 1 ? 'Vui lòng chọn 1 mục' : `Chọn tối thiểu ${min}`;
    else if (g.maxSelect > 0 && n > g.maxSelect) errs[g.id] = `Chọn tối đa ${g.maxSelect}`;
  }
  return errs;
}
export function unitPriceOf(p: Product, sel: Record<number, number[]>): number {
  let t = p.basePrice;
  for (const g of p.optionGroups) for (const o of g.options) if ((sel[g.id] ?? []).includes(o.id)) t += o.extraPrice;
  return t;
}
export const toSelections = (sel: Record<number, number[]>): OptionSelection[] =>
  Object.entries(sel).filter(([, ids]) => ids.length).map(([g, ids]) => ({ groupId: Number(g), optionIds: ids }));

export function useOptionState(p: Product) {
  const [sel, setSel] = useState<Record<number, number[]>>(() => defaultSelections(p.optionGroups));
  const [qty, setQty] = useState(1);
  const errors = useMemo(() => validateSelections(p.optionGroups, sel), [p, sel]);
  const unit = useMemo(() => unitPriceOf(p, sel), [p, sel]);
  const toggle = (g: OptionGroup, id: number) => setSel((s) => {
    const cur = s[g.id] ?? [];
    if (g.selectionType === 'SINGLE') return { ...s, [g.id]: g.required || !cur.includes(id) ? [id] : [] };
    if (cur.includes(id)) return { ...s, [g.id]: cur.filter((x) => x !== id) };
    if (g.maxSelect > 0 && cur.length >= g.maxSelect) return s;
    return { ...s, [g.id]: [...cur, id] };
  });
  return { sel, qty, setQty, errors, unit, total: unit * qty, valid: Object.keys(errors).length === 0, toggle };
}
type State = ReturnType<typeof useOptionState>;

export function OptionGroups({ product, st }: { product: Product; st: State }) {
  return (
    <div className="space-y-5">
      {product.optionGroups.map((g) => (
        <fieldset key={g.id}>
          <legend className="flex items-center gap-2 font-medium mb-2">
            {g.name}
            <span className="text-xs font-normal text-roast/70">
              {g.required ? 'Bắt buộc' : 'Tuỳ chọn'}{g.selectionType === 'MULTI' && g.maxSelect > 0 ? ` · tối đa ${g.maxSelect}` : ''}
            </span>
          </legend>
          <div className="grid gap-2">
            {g.options.map((o) => {
              const checked = (st.sel[g.id] ?? []).includes(o.id);
              return (
                <label key={o.id} className={`flex items-center justify-between rounded-xl border px-3 py-2.5 text-sm cursor-pointer ${checked ? 'border-caramel bg-caramel/10' : 'border-roast/15 bg-white'} ${!o.available ? 'opacity-40 cursor-not-allowed' : ''}`}>
                  <span className="flex items-center gap-2">
                    <input type={g.selectionType === 'SINGLE' ? 'radio' : 'checkbox'} name={`g${g.id}`} checked={checked} disabled={!o.available}
                      onChange={() => st.toggle(g, o.id)} className="accent-caramel" />
                    {o.name}{!o.available && <span className="text-xs text-brick">(hết)</span>}
                  </span>
                  {o.extraPrice > 0 && <span className="text-roast tabular-nums">+{formatVND(o.extraPrice)}</span>}
                </label>
              );
            })}
          </div>
          {st.errors[g.id] && <p className="text-xs text-brick mt-1">{st.errors[g.id]}</p>}
        </fieldset>
      ))}
    </div>
  );
}

export function QtyStepper({ value, onChange, min = 1 }: { value: number; onChange: (n: number) => void; min?: number }) {
  return (
    <div className="inline-flex items-center gap-3 bg-white border border-roast/20 rounded-xl px-2 py-1">
      <button type="button" aria-label="Giảm" className="p-1.5 disabled:opacity-30" disabled={value <= min} onClick={() => onChange(value - 1)}><Minus className="w-4 h-4" /></button>
      <span className="w-6 text-center tabular-nums">{value}</span>
      <button type="button" aria-label="Tăng" className="p-1.5" onClick={() => onChange(value + 1)}><Plus className="w-4 h-4" /></button>
    </div>
  );
}
