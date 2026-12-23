import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, ArrowRight, Coffee, Plus, RotateCcw, Sparkles } from 'lucide-react';
import { toast } from 'sonner';
import { cartApi, quizApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { formatVND } from '@/lib/format';
import { FLAVOR_LABEL } from '@/lib/labels';
import type { QuizResult, TasteProfile } from '@/types/api';
import { Badge, Button, Card, Empty } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';
import { FeatureGate } from '@/components/ui/FeatureGate';
import { ProductImage } from '@/components/ui/ProductImage';

const CAFFEINE_LABEL: Record<TasteProfile['caffeine'], string> = {
  NONE: 'Không caffeine',
  LOW: 'Caffeine nhẹ',
  HIGH: 'Đậm caffeine',
};

const SWEETNESS_LABEL: Record<TasteProfile['sweetness'], string> = {
  LOW: 'Ít ngọt',
  MEDIUM: 'Ngọt vừa',
  HIGH: 'Ngọt đậm',
};

function describeProfileHeadline(p: TasteProfile): string {
  const flavors = p.flavors.map((f) => FLAVOR_LABEL[f]).join(' & ');
  return flavors ? `${flavors} · ${CAFFEINE_LABEL[p.caffeine]}` : CAFFEINE_LABEL[p.caffeine];
}

export function QuizPage() {
  return (
    <FeatureGate feature="quiz" tier={3} title="Quiz tìm gu cà phê">
      <QuizContent />
    </FeatureGate>
  );
}

function QuizContent() {
  const qc = useQueryClient();
  const [step, setStep] = useState(0);
  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [result, setResult] = useState<QuizResult | null>(null);

  const quizQ = useQuery({
    queryKey: ['quiz', 'questions'],
    queryFn: quizApi.questions,
  });

  const submitMut = useMutation({
    mutationFn: () => quizApi.submit(answers),
    onSuccess: (res) => {
      setResult(res);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const addCartMut = useMutation({
    mutationFn: (productId: number) =>
      cartApi.add({ productId, quantity: 1, selections: [], note: null }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['cart'] });
      toast.success('Đã thêm vào giỏ hàng');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const resetQuiz = () => {
    setStep(0);
    setAnswers({});
    setResult(null);
  };

  if (result) {
    return (
      <div className="max-w-3xl mx-auto space-y-6">
        <Card className="p-6 bg-gradient-to-br from-espresso to-roast text-foam space-y-3">
          <div className="inline-flex items-center gap-1.5 text-xs uppercase tracking-wider text-foam/80">
            <Sparkles className="w-4 h-4 text-caramel" />Kết quả tìm gu
          </div>
          <h1 className="text-2xl sm:text-3xl font-heading font-bold">
            Gu của bạn: {describeProfileHeadline(result.profile)}
          </h1>
          <div className="flex flex-wrap gap-2 pt-1">
            {result.profile.flavors.map((f) => (
              <Badge key={f} className="bg-caramel text-white">{FLAVOR_LABEL[f]}</Badge>
            ))}
            <Badge className="bg-white/15 text-foam">{CAFFEINE_LABEL[result.profile.caffeine]}</Badge>
            <Badge className="bg-white/15 text-foam">{SWEETNESS_LABEL[result.profile.sweetness]}</Badge>
            <Badge className="bg-white/15 text-foam">{result.profile.milk ? 'Thích có sữa' : 'Không sữa'}</Badge>
          </div>
          <div className="pt-2">
            <Button variant="secondary" size="sm" onClick={resetQuiz}>
              <RotateCcw className="w-4 h-4" />Làm lại quiz
            </Button>
          </div>
        </Card>

        <section className="space-y-3">
          <h2 className="font-heading font-semibold text-xl">Món gợi ý dành riêng cho bạn</h2>
          {result.products.length === 0 ? (
            <Empty title="Chưa có món gợi ý phù hợp" hint="Hãy thử làm lại quiz với lựa chọn khác." />
          ) : (
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              {result.products.map((p) => (
                <Card key={p.id} className="p-4 flex gap-3 items-center">
                  <ProductImage imageUrl={p.imageUrl} alt={p.name} className="w-20 h-20 rounded-xl shrink-0" />
                  <div className="flex-1 min-w-0 space-y-1">
                    <h3 className="font-heading font-semibold text-base line-clamp-1">{p.name}</h3>
                    <p className="text-xs text-roast/80 line-clamp-2">{p.shortDescription}</p>
                    <div className="flex items-center justify-between pt-1">
                      <span className="font-semibold text-caramel tabular-nums text-sm">{formatVND(p.basePrice)}</span>
                      <Button
                        size="sm"
                        disabled={!p.available || addCartMut.isPending}
                        onClick={() => addCartMut.mutate(p.id)}
                      >
                        <Plus className="w-4 h-4" />Thêm vào giỏ
                      </Button>
                    </div>
                  </div>
                </Card>
              ))}
            </div>
          )}
        </section>
      </div>
    );
  }

  return (
    <div className="max-w-2xl mx-auto space-y-5">
      <div className="space-y-1">
        <h1 className="text-2xl sm:text-3xl font-heading font-bold flex items-center gap-2">
          <Coffee className="w-7 h-7 text-caramel" />Quiz tìm gu cà phê
        </h1>
        <p className="text-sm text-roast">Trả lời vài câu hỏi nhanh để Mộc Coffee gợi ý thức uống chuẩn gu của bạn.</p>
      </div>

      <QueryBoundary q={quizQ}>
        {({ questions }) => {
          if (questions.length === 0) {
            return <Empty title="Chưa có câu hỏi quiz" hint="Vui lòng quay lại sau." />;
          }

          const current = questions[Math.min(step, questions.length - 1)];
          const selectedOpt = answers[String(current.id)];
          const isLast = step >= questions.length - 1;
          const progressPct = Math.round(((step + 1) / questions.length) * 100);

          return (
            <Card className="p-6 space-y-5">
              {/* Progress */}
              <div className="space-y-2">
                <div className="flex justify-between text-xs text-roast font-medium">
                  <span>Câu {step + 1} / {questions.length}</span>
                  <span className="tabular-nums">{progressPct}%</span>
                </div>
                <div className="h-2 rounded-full bg-roast/10 overflow-hidden">
                  <div
                    className="h-full bg-caramel rounded-full transition-all"
                    style={{ width: `${progressPct}%` }}
                  />
                </div>
              </div>

              {/* Question */}
              <div className="space-y-3">
                <h2 className="font-heading text-xl font-semibold text-espresso">{current.text}</h2>
                <div className="space-y-2">
                  {current.options.map((opt) => {
                    const active = selectedOpt === String(opt.id);
                    return (
                      <button
                        key={opt.id}
                        type="button"
                        onClick={() =>
                          setAnswers((cur) => ({ ...cur, [String(current.id)]: String(opt.id) }))
                        }
                        className={`w-full text-left p-4 rounded-xl border text-sm font-medium transition-colors ${
                          active
                            ? 'border-caramel bg-caramel/10 text-espresso'
                            : 'border-roast/15 bg-white text-roast hover:border-caramel/60'
                        }`}
                      >
                        {opt.label}
                      </button>
                    );
                  })}
                </div>
              </div>

              {/* Actions */}
              <div className="flex items-center justify-between pt-3 border-t border-roast/10">
                <Button
                  type="button"
                  variant="secondary"
                  disabled={step === 0}
                  onClick={() => setStep((s) => Math.max(0, s - 1))}
                >
                  <ArrowLeft className="w-4 h-4" />Quay lại
                </Button>
                {isLast ? (
                  <Button
                    type="button"
                    disabled={!selectedOpt}
                    loading={submitMut.isPending}
                    onClick={() => submitMut.mutate()}
                  >
                    <Sparkles className="w-4 h-4" />Xem kết quả
                  </Button>
                ) : (
                  <Button
                    type="button"
                    disabled={!selectedOpt}
                    onClick={() => setStep((s) => Math.min(questions.length - 1, s + 1))}
                  >
                    Tiếp theo<ArrowRight className="w-4 h-4" />
                  </Button>
                )}
              </div>
            </Card>
          );
        }}
      </QueryBoundary>
    </div>
  );
}
