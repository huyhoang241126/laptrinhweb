import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { catalogApi } from '@/api/endpoints';
import type { CartLineInput, OptionSelection, Product } from '@/types/api';
import { formatVND } from '@/lib/format';
import { Button, Field, Input, Modal } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { OptionGroups, QtyStepper, toSelections, useOptionState } from '@/components/ui/OptionPicker';
import { ProductImage } from '@/components/ui/ProductImage';
import { ProductReviewsSection } from './ProductReviewsSection';

interface Props {
  productId: number | null;
  onClose: () => void;
  onSubmit: (line: CartLineInput) => void;
  submitting?: boolean;
  submitLabel?: string;
  initialQty?: number;
  initialNote?: string;
  initialSelections?: OptionSelection[];
  showReviews?: boolean;
}

export function ProductPickerModal({
  productId,
  onClose,
  onSubmit,
  submitting,
  submitLabel = 'Thêm vào giỏ',
  initialQty,
  initialNote,
  showReviews,
}: Props) {
  const q = useQuery({
    queryKey: ['product', productId],
    queryFn: () => catalogApi.product(productId!),
    enabled: productId !== null,
  });

  return (
    <Modal open={productId !== null} onClose={onClose} title={q.data?.name ?? 'Tuỳ chọn món'} wide>
      <QueryBoundary q={q}>
        {(product) => (
          <PickerBody
            key={product.id}
            product={product}
            submitting={submitting}
            submitLabel={submitLabel}
            initialQty={initialQty}
            initialNote={initialNote}
            showReviews={showReviews}
            onSubmit={onSubmit}
          />
        )}
      </QueryBoundary>
    </Modal>
  );
}

function PickerBody({
  product,
  submitting,
  submitLabel,
  initialQty,
  initialNote,
  showReviews,
  onSubmit,
}: {
  product: Product;
  submitting?: boolean;
  submitLabel: string;
  initialQty?: number;
  initialNote?: string;
  showReviews?: boolean;
  onSubmit: (line: CartLineInput) => void;
}) {
  const st = useOptionState(product);
  const [note, setNote] = useState(initialNote ?? '');
  const [initialized, setInitialized] = useState(false);

  if (!initialized && initialQty && initialQty !== st.qty) {
    st.setQty(initialQty);
    setInitialized(true);
  }

  return (
    <div className="space-y-5">
      <div className="flex gap-4 items-start">
        <ProductImage
          imageUrl={product.imageUrl}
          alt={product.name}
          className="w-24 h-24 rounded-2xl shrink-0"
        />
        <div className="space-y-1">
          <p className="text-sm text-roast">{product.description || product.shortDescription}</p>
          <p className="font-semibold text-caramel tabular-nums">{formatVND(product.basePrice)}</p>
        </div>
      </div>

      <OptionGroups product={product} st={st} />

      <Field label="Ghi chú cho quầy pha chế">
        <Input
          value={note}
          onChange={(e) => setNote(e.target.value)}
          placeholder="vd: Ít đá riêng, không ống hút…"
          maxLength={120}
        />
      </Field>

      <div className="flex flex-wrap items-center justify-between gap-3 pt-3 border-t border-roast/10">
        <QtyStepper value={st.qty} onChange={st.setQty} />
        <Button
          size="lg"
          disabled={!st.valid || !product.available}
          loading={submitting}
          onClick={() =>
            onSubmit({
              productId: product.id,
              quantity: st.qty,
              selections: toSelections(st.sel),
              note: note.trim() || null,
            })
          }
        >
          {product.available ? `${submitLabel} · ${formatVND(st.total)}` : 'Món đã hết hàng'}
        </Button>
      </div>

      {showReviews && <ProductReviewsSection productId={product.id} />}
    </div>
  );
}

