import type { OrderStatus, PaymentStatus } from '@/types/api';
import { Badge } from './kit';
import { ORDER_STATUS_COLOR, ORDER_STATUS_LABEL, PAYMENT_STATUS_LABEL } from '@/lib/labels';
export const OrderStatusBadge = ({ s }: { s: OrderStatus }) => <Badge className={ORDER_STATUS_COLOR[s]}>{ORDER_STATUS_LABEL[s]}</Badge>;
export const PaymentBadge = ({ s }: { s: PaymentStatus }) => <Badge className={s === 'PAID' ? 'bg-sage/25 text-sage' : 'bg-amber-100 text-amber-800'}>{PAYMENT_STATUS_LABEL[s]}</Badge>;
