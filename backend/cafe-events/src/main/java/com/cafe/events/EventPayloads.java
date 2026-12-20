package com.cafe.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Tập hợp các record payload sự kiện Kafka theo B9.
 */
public final class EventPayloads {

    private EventPayloads() {}

    // Event type constants
    public static final String ORDER_CREATED = "ORDER_CREATED";
    public static final String ORDER_STATUS_CHANGED = "ORDER_STATUS_CHANGED";
    public static final String ORDER_ITEM_STATUS_CHANGED = "ORDER_ITEM_STATUS_CHANGED";
    public static final String ORDER_ITEMS_ADDED = "ORDER_ITEMS_ADDED";
    public static final String ORDER_CANCEL_REQUESTED = "ORDER_CANCEL_REQUESTED";

    public static final String PAYMENT_COMPLETED = "PAYMENT_COMPLETED";
    public static final String REFUND_REQUESTED = "REFUND_REQUESTED";
    public static final String REFUND_PROCESSED = "REFUND_PROCESSED";
    public static final String REFUND_REJECTED = "REFUND_REJECTED";
    public static final String SHIFT_OPENED = "SHIFT_OPENED";
    public static final String SHIFT_CLOSED = "SHIFT_CLOSED";

    public static final String CONSUMED = "CONSUMED";
    public static final String AVAILABILITY_CHANGE = "AVAILABILITY_CHANGE";
    public static final String STOCK_ALERT = "STOCK_ALERT";

    public static final String TABLE_STATUS_CHANGED = "TABLE_STATUS_CHANGED";

    public static final String PRODUCT_CHANGED = "PRODUCT_CHANGED";
    public static final String PRODUCT_AVAILABILITY_CHANGED = "PRODUCT_AVAILABILITY_CHANGED";

    public static final String USER_REGISTERED = "USER_REGISTERED";
    public static final String USER_UPDATED = "USER_UPDATED";
    public static final String STAFF_CHANGED = "STAFF_CHANGED";

    public static final String REVIEW_CREATED = "REVIEW_CREATED";
    public static final String REVIEW_UPDATED = "REVIEW_UPDATED";
    public static final String LOW_RATING = "LOW_RATING";

    public static final String CAMPAIGN_DELIVERY = "CAMPAIGN_DELIVERY";

    public static final String SWAP_REQUESTED = "SWAP_REQUESTED";
    public static final String SWAP_DECIDED = "SWAP_DECIDED";

    public static final String AUDIT_RECORDED = "AUDIT_RECORDED";

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OrderStatusChangedPayload(
            long orderId,
            String code,
            String from,
            String to,
            String paymentStatus,
            Long customerId,
            String sessionId,
            Long tableId,
            Integer etaMinutes,
            String reason,
            OffsetDateTime at
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OrderItemStatusChangedPayload(
            long orderId,
            long orderItemId,
            String prepStatus,
            OffsetDateTime at
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OrderCancelRequestedPayload(
            long orderId,
            String code,
            Long customerId,
            String sessionId,
            String reason,
            OffsetDateTime at
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PaymentCompletedPayload(
            long paymentId,
            long orderId,
            long amount,
            String method,
            Long cashierId,
            Long shiftId,
            long version,
            OffsetDateTime at
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RefundEventPayload(
            long refundId,
            long orderId,
            String orderCode,
            long amount,
            String method,
            String status,
            boolean full,
            Long customerId,
            OffsetDateTime at
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ShiftEventPayload(
            long shiftId,
            long cashierId,
            String cashierName,
            String status,
            Long variance,
            OffsetDateTime at
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ItemCost(long productId, long cost) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record InventoryConsumedPayload(
            long orderId,
            long totalCost,
            List<ItemCost> items
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AvailabilityChangePayload(
            List<Long> productIds,
            List<Long> optionIds,
            boolean available
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockAlertPayload(
            long alertId,
            String type,
            long ingredientId,
            String ingredientName,
            String message,
            OffsetDateTime createdAt
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProductAvailabilityPayload(
            long productId,
            boolean available,
            String unavailableReason
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UserEventPayload(
            long userId,
            String fullName,
            String role,
            String phone,
            Long hourlyRate,
            boolean active
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReviewEventPayload(
            long reviewId,
            long orderId,
            Long productId,
            int rating,
            boolean hidden,
            String customerName,
            String orderCode,
            String comment
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CampaignDeliveryPayload(
            long campaignId,
            long userId,
            String title,
            String message,
            Long voucherId
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record HrSwapEventPayload(
            long swapRequestId,
            long slotId,
            long fromUserId,
            Long toUserId,
            String status,
            String reason
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AuditEventPayload(
            long actorId,
            String actorName,
            String actorRole,
            String action,
            String entityType,
            String entityId,
            Map<String, Object> before,
            Map<String, Object> after,
            String reason,
            String traceId,
            OffsetDateTime at
    ) {}
}

