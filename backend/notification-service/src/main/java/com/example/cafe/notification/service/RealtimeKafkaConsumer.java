package com.example.cafe.notification.service;

import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.notification.client.OrderClient;
import com.example.cafe.notification.dto.NotificationDtos.NotificationType;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Consumer lắng nghe `order.events`, `table.events`, `menu.events`, `payment.events`,
 * `inventory.events`, `review.events`, `hr.events`, `campaign.events`:
 * - Đọc EventEnvelope JSON; đặt traceId vào MDC khi xử lý.
 * - Idempotent cho thông báo nhờ partial unique index MongoDB `{eventId, userId, type}`
 *   (khi trùng sự kiện, NotificationService bắt DuplicateKeyException và bỏ qua an toàn không cần transaction).
 * - Lỗi parse JSON / IllegalArgumentException ném thẳng ra DefaultErrorHandler để đẩy sang `.DLT`.
 */
@Component
public class RealtimeKafkaConsumer {
    private static final Logger log = LoggerFactory.getLogger(RealtimeKafkaConsumer.class);

    public static final String ORDER_CONSUMER_ID = "notification-order-consumer";
    public static final String TABLE_CONSUMER_ID = "notification-table-consumer";
    public static final String MENU_CONSUMER_ID = "notification-menu-consumer";
    public static final String PAYMENT_CONSUMER_ID = "notification-payment-consumer";
    public static final String INVENTORY_CONSUMER_ID = "notification-inventory-consumer";
    public static final String REVIEW_CONSUMER_ID = "notification-review-consumer";
    public static final String HR_CONSUMER_ID = "notification-hr-consumer";
    public static final String CAMPAIGN_CONSUMER_ID = "notification-campaign-consumer";

    public static final long SHIFT_VARIANCE_ALERT_THRESHOLD = 50_000L;

    private static final Set<String> NOTIFY_ORDER_STATUSES = Set.of(
            "CONFIRMED", "READY", "DELIVERING", "COMPLETED", "REJECTED", "CANCELLED"
    );

    private final ObjectMapper objectMapper;
    private final SseHub sseHub;
    private final NotificationService notificationService;
    private final OrderClient orderClient;

    public RealtimeKafkaConsumer(ObjectMapper objectMapper,
                                 SseHub sseHub,
                                 NotificationService notificationService,
                                 OrderClient orderClient) {
        this.objectMapper = objectMapper;
        this.sseHub = sseHub;
        this.notificationService = notificationService;
        this.orderClient = orderClient;
    }

    @KafkaListener(
            id = ORDER_CONSUMER_ID,
            topics = Topics.ORDER_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:notification-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onOrderEvent(String message) throws Exception {
        processEnvelope(message, this::handleOrderEvent);
    }

    @KafkaListener(
            id = TABLE_CONSUMER_ID,
            topics = Topics.TABLE_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:notification-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onTableEvent(String message) throws Exception {
        processEnvelope(message, this::handleTableEvent);
    }

    @KafkaListener(
            id = MENU_CONSUMER_ID,
            topics = Topics.MENU_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:notification-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onMenuEvent(String message) throws Exception {
        processEnvelope(message, this::handleMenuEvent);
    }

    @KafkaListener(
            id = PAYMENT_CONSUMER_ID,
            topics = Topics.PAYMENT_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:notification-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onPaymentEvent(String message) throws Exception {
        processEnvelope(message, this::handlePaymentEvent);
    }

    @KafkaListener(
            id = INVENTORY_CONSUMER_ID,
            topics = Topics.INVENTORY_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:notification-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onInventoryEvent(String message) throws Exception {
        processEnvelope(message, this::handleInventoryEvent);
    }

    @KafkaListener(
            id = REVIEW_CONSUMER_ID,
            topics = Topics.REVIEW_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:notification-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onReviewEvent(String message) throws Exception {
        processEnvelope(message, this::handleReviewEvent);
    }

    @KafkaListener(
            id = HR_CONSUMER_ID,
            topics = Topics.HR_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:notification-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onHrEvent(String message) throws Exception {
        processEnvelope(message, this::handleHrEvent);
    }

    @KafkaListener(
            id = CAMPAIGN_CONSUMER_ID,
            topics = Topics.CAMPAIGN_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:notification-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onCampaignEvent(String message) throws Exception {
        processEnvelope(message, this::handleCampaignEvent);
    }

    @FunctionalInterface
    private interface EnvelopeHandler {
        void handle(EventEnvelope<JsonNode> envelope) throws Exception;
    }

    private void processEnvelope(String message, EnvelopeHandler handler) throws Exception {
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Empty Kafka message");
        }
        EventEnvelope<JsonNode> envelope = objectMapper.readValue(
                message, new TypeReference<EventEnvelope<JsonNode>>() {}
        );
        if (envelope == null || envelope.eventId() == null || envelope.eventId().isBlank()) {
            throw new IllegalArgumentException("Missing eventId in EventEnvelope");
        }
        if (envelope.eventType() == null || envelope.eventType().isBlank()) {
            throw new IllegalArgumentException("Missing eventType in EventEnvelope");
        }

        String previousTraceId = MDC.get("traceId");
        try {
            if (envelope.traceId() != null && !envelope.traceId().isBlank()) {
                MDC.put("traceId", envelope.traceId());
            }
            handler.handle(envelope);
        } finally {
            if (previousTraceId != null) {
                MDC.put("traceId", previousTraceId);
            } else {
                MDC.remove("traceId");
            }
        }
    }

    private void handleOrderEvent(EventEnvelope<JsonNode> envelope) throws Exception {
        JsonNode payload = envelope.payload();
        if (payload == null || payload.isNull()) return;
        String eventId = envelope.eventId();

        switch (envelope.eventType()) {
            case EventPayloads.ORDER_CREATED -> {
                String status = text(payload, "status");
                Long orderId = longVal(payload, "id");
                if (orderId == null) {
                    orderId = longVal(payload, "orderId");
                }
                String code = text(payload, "code");
                if (code == null) {
                    code = text(payload, "orderCode");
                }
                String customerName = text(payload, "customerName");

                // H7: order.new gửi ORDER_CONFIRM khi có đơn PENDING mới (đơn POS bắt đầu từ CONFIRMED không gửi order.new)
                if ("PENDING".equals(status)) {
                    sseHub.publishOrderNew(payload);
                    Map<String, Object> data = new LinkedHashMap<>();
                    if (orderId != null) data.put("orderId", orderId);
                    if (code != null) data.put("orderCode", code);
                    if (customerName != null) data.put("customerName", customerName);
                    data.put("status", status);

                    notificationService.notifyPermissionHolders(
                            "ORDER_CONFIRM",
                            NotificationType.ORDER_NEW,
                            "Đơn hàng mới " + nonNull(code),
                            "Khách " + nonNull(customerName) + " vừa đặt đơn mới",
                            orderId != null ? "/staff/orders/" + orderId : "/staff/orders",
                            eventId,
                            data
                    );
                } else if ("CONFIRMED".equals(status) && orderId != null) {
                    pushKdsTicket("ADD", orderId, code);
                }
            }
            case EventPayloads.ORDER_STATUS_CHANGED -> {
                EventPayloads.OrderStatusChangedPayload p = objectMapper.treeToValue(
                        payload, EventPayloads.OrderStatusChangedPayload.class);

                Map<String, Object> statusEvent = new LinkedHashMap<>();
                statusEvent.put("orderId", p.orderId());
                statusEvent.put("code", p.code());
                statusEvent.put("status", p.to());
                statusEvent.put("paymentStatus", p.paymentStatus());
                statusEvent.put("etaMinutes", p.etaMinutes());
                statusEvent.put("reason", p.reason());
                statusEvent.put("updatedAt", p.at());

                sseHub.publishOrderStatus(statusEvent, p.customerId(), p.sessionId());

                // H7: kds.ticket ADD khi CONFIRMED, REMOVE khi READY/CANCELLED
                if ("CONFIRMED".equals(p.to())) {
                    pushKdsTicket("ADD", p.orderId(), p.code());
                } else if ("READY".equals(p.to()) || "CANCELLED".equals(p.to())) {
                    pushKdsTicket("REMOVE", p.orderId(), p.code());
                }

                // H7: AppNotification ORDER_STATUS chỉ tạo cho khách đăng nhập (không gửi GUEST -> customerId == null)
                if (p.customerId() != null && p.customerId() > 0 && p.to() != null && NOTIFY_ORDER_STATUSES.contains(p.to())) {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("orderId", p.orderId());
                    if (p.code() != null) data.put("orderCode", p.code());
                    data.put("status", p.to());
                    if (p.paymentStatus() != null) data.put("paymentStatus", p.paymentStatus());

                    notificationService.createAndPush(
                            p.customerId(),
                            NotificationType.ORDER_STATUS,
                            "Cập nhật đơn " + nonNull(p.code()),
                            orderStatusBody(p.to(), p.code()),
                            "/orders/" + p.orderId(),
                            eventId,
                            data
                    );
                }
            }
            case EventPayloads.ORDER_ITEM_STATUS_CHANGED -> {
                EventPayloads.OrderItemStatusChangedPayload p = objectMapper.treeToValue(
                        payload, EventPayloads.OrderItemStatusChangedPayload.class);
                pushKdsTicket("UPDATE", p.orderId(), null);
            }
            case EventPayloads.ORDER_ITEMS_ADDED -> {
                Long orderId = longVal(payload, "id");
                String code = text(payload, "code");
                if (orderId != null) {
                    pushKdsTicket("UPDATE", orderId, code);
                }
            }
            case EventPayloads.ORDER_CANCEL_REQUESTED -> {
                EventPayloads.OrderCancelRequestedPayload p = objectMapper.treeToValue(
                        payload, EventPayloads.OrderCancelRequestedPayload.class);
                String body = (p.reason() != null && !p.reason().isBlank())
                        ? "Lý do: " + p.reason()
                        : "Khách yêu cầu huỷ đơn";
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("orderId", p.orderId());
                if (p.code() != null) data.put("orderCode", p.code());
                if (p.reason() != null) data.put("reason", p.reason());

                notificationService.notifyPermissionHolders(
                        "ORDER_CONFIRM",
                        NotificationType.CANCEL_REQUEST,
                        "Yêu cầu huỷ đơn " + nonNull(p.code()),
                        body,
                        "/staff/orders/" + p.orderId(),
                        eventId,
                        data
                );
            }
            default -> log.debug("Ignored order.events eventType={}", envelope.eventType());
        }
    }

    private void handleTableEvent(EventEnvelope<JsonNode> envelope) {
        JsonNode payload = envelope.payload();
        if (payload == null || payload.isNull()) return;

        if (EventPayloads.TABLE_STATUS_CHANGED.equals(envelope.eventType())) {
            Long tableId = longVal(payload, "id");
            String sessionId = text(payload, "sessionId");
            String status = text(payload, "status");
            String tableName = text(payload, "name");

            sseHub.publishTableStatus(payload, tableId, sessionId);

            if ("AWAITING_PAYMENT".equals(status)) {
                String label = tableName != null ? tableName : (tableId != null ? String.valueOf(tableId) : "");
                Map<String, Object> data = new LinkedHashMap<>();
                if (tableId != null) data.put("tableId", tableId);
                if (tableName != null) data.put("tableName", tableName);
                data.put("status", status);

                notificationService.notifyPermissionHolders(
                        "PAYMENT_TAKE",
                        NotificationType.SYSTEM,
                        "Yêu cầu thanh toán " + label,
                        "Bàn " + label + " yêu cầu tính tiền",
                        "/staff/tables",
                        envelope.eventId(),
                        data
                );
            }
        } else {
            log.debug("Ignored table.events eventType={}", envelope.eventType());
        }
    }

    private void handleMenuEvent(EventEnvelope<JsonNode> envelope) {
        JsonNode payload = envelope.payload();
        if (payload == null || payload.isNull()) return;

        if (EventPayloads.PRODUCT_AVAILABILITY_CHANGED.equals(envelope.eventType())) {
            sseHub.publishMenuAvailability(payload);
        } else {
            log.debug("Ignored menu.events eventType={}", envelope.eventType());
        }
    }

    private void handlePaymentEvent(EventEnvelope<JsonNode> envelope) throws Exception {
        JsonNode payload = envelope.payload();
        if (payload == null || payload.isNull()) return;
        String eventId = envelope.eventId();

        switch (envelope.eventType()) {
            case EventPayloads.PAYMENT_COMPLETED -> {
                Long customerId = longVal(payload, "customerId");
                Long orderId = longVal(payload, "orderId");
                String orderCode = text(payload, "orderCode");
                if (customerId != null && customerId > 0) {
                    Map<String, Object> data = new LinkedHashMap<>();
                    if (orderId != null) data.put("orderId", orderId);
                    if (orderCode != null) data.put("orderCode", orderCode);

                    notificationService.createAndPush(
                            customerId,
                            NotificationType.ORDER_STATUS,
                            "Thanh toán thành công " + nonNull(orderCode),
                            "Đơn hàng " + nonNull(orderCode) + " đã được thanh toán",
                            orderId != null ? "/orders/" + orderId : "/orders",
                            eventId,
                            data
                    );
                }
            }
            case EventPayloads.REFUND_REQUESTED -> {
                EventPayloads.RefundEventPayload p = objectMapper.treeToValue(
                        payload, EventPayloads.RefundEventPayload.class);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("refundId", p.refundId());
                data.put("orderId", p.orderId());
                if (p.orderCode() != null) data.put("orderCode", p.orderCode());
                data.put("amount", p.amount());

                notificationService.notifyPermissionHolders(
                        "REFUND_EXECUTE",
                        NotificationType.REFUND,
                        "Yêu cầu hoàn tiền " + nonNull(p.orderCode()),
                        "Yêu cầu hoàn " + p.amount() + "đ cho đơn " + nonNull(p.orderCode()),
                        "/staff/refunds",
                        eventId,
                        data
                );
            }
            case EventPayloads.REFUND_PROCESSED -> {
                EventPayloads.RefundEventPayload p = objectMapper.treeToValue(
                        payload, EventPayloads.RefundEventPayload.class);
                if (p.customerId() != null && p.customerId() > 0) {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("refundId", p.refundId());
                    data.put("orderId", p.orderId());
                    if (p.orderCode() != null) data.put("orderCode", p.orderCode());
                    data.put("amount", p.amount());

                    notificationService.createAndPush(
                            p.customerId(),
                            NotificationType.REFUND,
                            "Hoàn tiền thành công " + nonNull(p.orderCode()),
                            "Đã hoàn " + p.amount() + "đ cho đơn " + nonNull(p.orderCode()),
                            "/orders/" + p.orderId(),
                            eventId,
                            data
                    );
                }
            }
            case EventPayloads.REFUND_REJECTED -> {
                EventPayloads.RefundEventPayload p = objectMapper.treeToValue(
                        payload, EventPayloads.RefundEventPayload.class);
                if (p.customerId() != null && p.customerId() > 0) {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("refundId", p.refundId());
                    data.put("orderId", p.orderId());
                    if (p.orderCode() != null) data.put("orderCode", p.orderCode());
                    data.put("amount", p.amount());

                    notificationService.createAndPush(
                            p.customerId(),
                            NotificationType.REFUND,
                            "Từ chối hoàn tiền " + nonNull(p.orderCode()),
                            "Yêu cầu hoàn tiền cho đơn " + nonNull(p.orderCode()) + " đã bị từ chối",
                            "/orders/" + p.orderId(),
                            eventId,
                            data
                    );
                }
            }
            case EventPayloads.SHIFT_CLOSED -> {
                EventPayloads.ShiftEventPayload p = objectMapper.treeToValue(
                        payload, EventPayloads.ShiftEventPayload.class);
                if (p.variance() != null && Math.abs(p.variance()) > SHIFT_VARIANCE_ALERT_THRESHOLD) {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("shiftId", p.shiftId());
                    data.put("variance", p.variance());
                    if (p.cashierName() != null) data.put("cashierName", p.cashierName());

                    notificationService.notifyPermissionHolders(
                            "SHIFT_VIEW_ALL",
                            NotificationType.SHIFT,
                            "Lệch tiền ca thu ngân #" + p.shiftId(),
                            "Ca của " + nonNull(p.cashierName()) + " lệch " + p.variance() + "đ",
                            "/staff/shifts/" + p.shiftId(),
                            eventId,
                            data
                    );
                }
            }
            default -> log.debug("Ignored payment.events eventType={}", envelope.eventType());
        }
    }

    private void handleInventoryEvent(EventEnvelope<JsonNode> envelope) throws Exception {
        JsonNode payload = envelope.payload();
        if (payload == null || payload.isNull()) return;

        if (EventPayloads.STOCK_ALERT.equals(envelope.eventType())) {
            EventPayloads.StockAlertPayload p = objectMapper.treeToValue(
                    payload, EventPayloads.StockAlertPayload.class);
            String title = "Cảnh báo kho: " + nonNull(p.ingredientName());
            String body = (p.message() != null && !p.message().isBlank())
                    ? p.message()
                    : "Nguyên liệu " + nonNull(p.ingredientName()) + " (" + nonNull(p.type()) + ")";
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("alertId", p.alertId());
            data.put("ingredientId", p.ingredientId());
            if (p.ingredientName() != null) data.put("ingredientName", p.ingredientName());
            if (p.type() != null) data.put("alertType", p.type());

            notificationService.notifyPermissionHolders(
                    "INVENTORY_MANAGE",
                    NotificationType.LOW_STOCK,
                    title,
                    body,
                    "/staff/inventory/alerts",
                    envelope.eventId(),
                    data
            );
            sseHub.publishInventoryAlert(payload);
        } else {
            log.debug("Ignored inventory.events eventType={}", envelope.eventType());
        }
    }

    private void handleReviewEvent(EventEnvelope<JsonNode> envelope) throws Exception {
        JsonNode payload = envelope.payload();
        if (payload == null || payload.isNull()) return;

        if (EventPayloads.LOW_RATING.equals(envelope.eventType())) {
            EventPayloads.ReviewEventPayload p = objectMapper.treeToValue(
                    payload, EventPayloads.ReviewEventPayload.class);
            String title = "Đánh giá thấp (" + p.rating() + "★) đơn " + nonNull(p.orderCode());
            String body = (p.comment() != null && !p.comment().isBlank())
                    ? p.comment()
                    : "Khách " + nonNull(p.customerName()) + " đánh giá " + p.rating() + " sao";
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("reviewId", p.reviewId());
            data.put("orderId", p.orderId());
            data.put("productId", p.productId());
            data.put("rating", p.rating());

            notificationService.notifyPermissionHolders(
                    "REVIEW_MODERATE",
                    NotificationType.SYSTEM,
                    title,
                    body,
                    "/staff/reviews",
                    envelope.eventId(),
                    data
            );
        } else {
            log.debug("Ignored review.events eventType={}", envelope.eventType());
        }
    }

    private void handleHrEvent(EventEnvelope<JsonNode> envelope) throws Exception {
        JsonNode payload = envelope.payload();
        if (payload == null || payload.isNull()) return;
        String eventId = envelope.eventId();

        switch (envelope.eventType()) {
            case EventPayloads.SWAP_REQUESTED -> {
                EventPayloads.HrSwapEventPayload p = objectMapper.treeToValue(
                        payload, EventPayloads.HrSwapEventPayload.class);
                String title = "Yêu cầu đổi ca #" + p.swapRequestId();
                String body = (p.reason() != null && !p.reason().isBlank())
                        ? "Lý do: " + p.reason()
                        : "Có yêu cầu đổi ca mới cần phản hồi";
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("swapRequestId", p.swapRequestId());
                data.put("slotId", p.slotId());
                data.put("fromUserId", p.fromUserId());
                if (p.toUserId() != null) data.put("toUserId", p.toUserId());

                if (p.toUserId() != null && p.toUserId() > 0) {
                    notificationService.createAndPush(
                            p.toUserId(),
                            NotificationType.SWAP,
                            title,
                            body,
                            "/staff/schedule",
                            eventId,
                            data
                    );
                } else {
                    notificationService.notifyPermissionHolders(
                            "SCHEDULE_MANAGE",
                            NotificationType.SWAP,
                            title,
                            body,
                            "/staff/schedule",
                            eventId,
                            data
                    );
                }
            }
            case EventPayloads.SWAP_DECIDED -> {
                EventPayloads.HrSwapEventPayload p = objectMapper.treeToValue(
                        payload, EventPayloads.HrSwapEventPayload.class);
                String title = "Kết quả đổi ca #" + p.swapRequestId();
                String body = "Yêu cầu đổi ca đã được cập nhật: " + nonNull(p.status());
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("swapRequestId", p.swapRequestId());
                data.put("status", p.status());

                if (p.fromUserId() > 0) {
                    notificationService.createAndPush(
                            p.fromUserId(),
                            NotificationType.SWAP,
                            title,
                            body,
                            "/staff/schedule",
                            eventId,
                            data
                    );
                }
                if (p.toUserId() != null && p.toUserId() > 0 && !p.toUserId().equals(p.fromUserId())) {
                    notificationService.createAndPush(
                            p.toUserId(),
                            NotificationType.SWAP,
                            title,
                            body,
                            "/staff/schedule",
                            eventId,
                            data
                    );
                }
            }
            default -> log.debug("Ignored hr.events eventType={}", envelope.eventType());
        }
    }

    private void handleCampaignEvent(EventEnvelope<JsonNode> envelope) throws Exception {
        JsonNode payload = envelope.payload();
        if (payload == null || payload.isNull()) return;

        if (EventPayloads.CAMPAIGN_DELIVERY.equals(envelope.eventType())) {
            EventPayloads.CampaignDeliveryPayload p = objectMapper.treeToValue(
                    payload, EventPayloads.CampaignDeliveryPayload.class);
            if (p.userId() > 0) {
                String title = (p.title() != null && !p.title().isBlank()) ? p.title() : "Ưu đãi mới dành cho bạn";
                String body = nonNull(p.message());
                String link = p.voucherId() != null ? "/vouchers" : "/notifications";
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("campaignId", p.campaignId());
                if (p.voucherId() != null) data.put("voucherId", p.voucherId());

                notificationService.createAndPush(
                        p.userId(),
                        NotificationType.PROMO,
                        title,
                        body,
                        link,
                        envelope.eventId(),
                        data
                );
            }
        } else {
            log.debug("Ignored campaign.events eventType={}", envelope.eventType());
        }
    }

    private void pushKdsTicket(String action, long orderId, String orderCode) {
        Map<String, Object> ticket = null;
        try {
            ticket = orderClient.getKdsTicket(orderId);
        } catch (Exception e) {
            log.warn("Could not fetch KDS ticket for orderId={} (action={}): {}", orderId, action, e.getMessage());
            if ("REMOVE".equals(action)) {
                ticket = new LinkedHashMap<>();
                ticket.put("orderId", orderId);
                ticket.put("orderCode", orderCode);
            }
        }
        if (ticket != null) {
            Map<String, Object> kdsEvent = new LinkedHashMap<>();
            kdsEvent.put("action", action);
            kdsEvent.put("ticket", ticket);
            sseHub.publishKdsTicket(kdsEvent);
        }
    }

    private static String orderStatusBody(String status, String code) {
        String label = nonNull(code);
        return switch (status) {
            case "CONFIRMED" -> "Đơn " + label + " đã được xác nhận";
            case "READY" -> "Đơn " + label + " đã sẵn sàng";
            case "DELIVERING" -> "Đơn " + label + " đang được giao";
            case "COMPLETED" -> "Đơn " + label + " đã hoàn tất";
            case "REJECTED" -> "Đơn " + label + " đã bị từ chối";
            case "CANCELLED" -> "Đơn " + label + " đã bị huỷ";
            default -> "Đơn " + label + " chuyển sang " + status;
        };
    }

    private static String nonNull(String s) {
        return s != null ? s : "";
    }

    private static String text(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) return null;
        return node.get(field).asText();
    }

    private static Long longVal(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) return null;
        return node.get(field).asLong();
    }
}
