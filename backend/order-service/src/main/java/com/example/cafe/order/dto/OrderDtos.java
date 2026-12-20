package com.example.cafe.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;

public final class OrderDtos {
    private OrderDtos() {}

    public enum OrderChannel { QR_TABLE, PICKUP, DELIVERY, POS }
    public enum ServiceType { DINE_IN, TAKE_AWAY, DELIVERY }
    public enum OrderStatus { PENDING, CONFIRMED, PREPARING, READY, DELIVERING, COMPLETED, CANCELLED, REJECTED }
    public enum PrepStatus { QUEUED, MAKING, DONE }
    public enum PaymentStatus { UNPAID, PAID, PARTIALLY_REFUNDED, REFUNDED }
    public enum PaymentMethod { CASH, VIETQR, E_WALLET }

    public record DeliveryInput(
            Long addressId,
            String recipient,
            String phone,
            String address,
            Double lat,
            Double lng
    ) {}

    public record DeliveryInfo(
            String recipient,
            String phone,
            String address,
            double lat,
            double lng,
            double distanceKm,
            long fee
    ) {}

    public record CreatedBy(Long id, String name) {}

    public record OrderItemDto(
            Long id,
            Long productId,
            String productName,
            int quantity,
            long unitPrice,
            long lineTotal,
            List<CartDtos.ChosenOption> chosen,
            String note,
            PrepStatus prepStatus
    ) {}

    public record OrderDto(
            Long id,
            String code,
            Long branchId,
            OrderChannel channel,
            ServiceType serviceType,
            OrderStatus status,
            PaymentStatus paymentStatus,
            PaymentMethod paymentMethod,
            Long customerId,
            String customerName,
            String customerPhone,
            Long tableId,
            String tableName,
            OffsetDateTime pickupAt,
            DeliveryInfo delivery,
            List<OrderItemDto> items,
            long subtotal,
            String voucherCode,
            long voucherDiscount,
            int pointsUsed,
            long pointsDiscount,
            long deliveryFee,
            long total,
            long refundedTotal,
            String note,
            Integer etaMinutes,
            String reason,
            CreatedBy createdBy,
            OffsetDateTime createdAt,
            OffsetDateTime confirmedAt,
            OffsetDateTime readyAt,
            OffsetDateTime completedAt,
            OffsetDateTime updatedAt
    ) {}

    public record OrderSummaryDto(
            Long id,
            String code,
            OrderChannel channel,
            ServiceType serviceType,
            OrderStatus status,
            PaymentStatus paymentStatus,
            String tableName,
            String customerName,
            long total,
            int itemCount,
            String firstItemName,
            OffsetDateTime createdAt,
            OffsetDateTime pickupAt
    ) {}

    public record CreateOrderRequest(
            @NotNull OrderChannel channel,
            ServiceType serviceType,
            String tableToken,
            Long tableId,
            OffsetDateTime pickupSlotStart,
            DeliveryInput delivery,
            List<CartDtos.CartLineInput> items,
            String voucherCode,
            int usePoints,
            PaymentMethod paymentMethod,
            String customerPhone,
            String customerName,
            String note
    ) {}

    public record QuoteProblem(String code, String message) {}

    public record PriceQuote(
            long subtotal,
            long voucherDiscount,
            long pointsDiscount,
            long deliveryFee,
            long total,
            long pointsToEarn,
            Object voucher,
            List<QuoteProblem> problems
    ) {}

    public record CancelRequest(String reason) {}

    public record StaffConfirmRequest(Integer etaMinutes) {}

    public record StaffRejectRequest(
            @NotBlank @Size(min = 3, max = 200) String reason
    ) {}

    public record StaffCancelRequest(
            @NotBlank @Size(min = 3, max = 200) String reason,
            String approvalCode
    ) {}

    public record StaffStatusRequest(@NotNull OrderStatus to) {}

    public record AddOrderItemsRequest(@NotEmpty List<CartDtos.CartLineInput> items) {}

    public record VoidItemRequest(String reason) {}

    public record SkippedReorderItem(Long productId, String productName, String reason) {}

    public record ReorderResult(CartDtos.Cart cart, List<SkippedReorderItem> skipped) {}

    public record KdsItemDto(
            Long orderItemId,
            String productName,
            int quantity,
            List<String> options,
            String note,
            PrepStatus prepStatus
    ) {}

    public record KdsTicketDto(
            Long orderId,
            String orderCode,
            OrderChannel channel,
            ServiceType serviceType,
            String label,
            OffsetDateTime createdAt,
            OffsetDateTime dueAt,
            String priority,
            String orderNote,
            List<KdsItemDto> items
    ) {}

    public record KdsItemStatusRequest(@NotNull PrepStatus to) {}

    public record CupLabelDto(
            String orderCode,
            String sequence,
            String productName,
            List<String> options,
            String note,
            String label,
            OffsetDateTime printedAt
    ) {}

    // Internal DTOs (B5.11)
    public record SessionOrderSummary(Long id, OrderStatus status, PaymentStatus paymentStatus, long total) {}

    public record MoveSessionRequest(@NotBlank String sessionId, @NotNull Long toTableId, @NotBlank String toTableName) {}

    public record ReassignTableRequest(
            @NotNull Long fromTableId,
            @NotNull Long toTableId,
            @NotBlank String toTableName
    ) {}

    public record TableOrderSummary(
            Long tableId,
            List<Long> openOrderIds,
            int openOrders,
            int unpaidOrders,
            long amountDue
    ) {}

    public record PickupSlotLoad(
            OffsetDateTime slotStart,
            int count,
            int bookedCount
    ) {}

    public record UpdatePaymentStatusRequest(
            @NotNull PaymentStatus paymentStatus,
            Long paidTotal,
            Long refundedTotal,
            PaymentMethod paymentMethod,
            Long version
    ) {}
}
