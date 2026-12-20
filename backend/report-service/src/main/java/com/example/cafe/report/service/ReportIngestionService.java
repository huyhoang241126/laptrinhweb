package com.example.cafe.report.service;

import com.cafe.common.util.TimeUtil;
import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.example.cafe.report.config.CacheConfig;
import com.example.cafe.report.entity.AuditLogEntity;
import com.example.cafe.report.entity.FactCogsEntity;
import com.example.cafe.report.entity.FactOrderEntity;
import com.example.cafe.report.entity.FactOrderItemEntity;
import com.example.cafe.report.entity.FactPaymentEntity;
import com.example.cafe.report.entity.ProcessedEventEntity;
import com.example.cafe.report.entity.ProcessedEventId;
import com.example.cafe.report.repository.AuditLogRepository;
import com.example.cafe.report.repository.FactCogsRepository;
import com.example.cafe.report.repository.FactOrderItemRepository;
import com.example.cafe.report.repository.FactOrderRepository;
import com.example.cafe.report.repository.FactPaymentRepository;
import com.example.cafe.report.repository.ProcessedEventRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class ReportIngestionService {

    private static final Logger log = LoggerFactory.getLogger(ReportIngestionService.class);
    public static final String CONSUMER_NAME = "report-service";

    private final FactOrderRepository factOrderRepo;
    private final FactOrderItemRepository factOrderItemRepo;
    private final FactPaymentRepository factPaymentRepo;
    private final FactCogsRepository factCogsRepo;
    private final AuditLogRepository auditLogRepo;
    private final ProcessedEventRepository processedEventRepo;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ReportIngestionService(FactOrderRepository factOrderRepo,
                                  FactOrderItemRepository factOrderItemRepo,
                                  FactPaymentRepository factPaymentRepo,
                                  FactCogsRepository factCogsRepo,
                                  AuditLogRepository auditLogRepo,
                                  ProcessedEventRepository processedEventRepo,
                                  ObjectMapper objectMapper,
                                  Clock clock) {
        this.factOrderRepo = factOrderRepo;
        this.factOrderItemRepo = factOrderItemRepo;
        this.factPaymentRepo = factPaymentRepo;
        this.factCogsRepo = factCogsRepo;
        this.auditLogRepo = auditLogRepo;
        this.processedEventRepo = processedEventRepo;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public void handleOrderEventMessage(String message) throws Exception {
        EventEnvelope<JsonNode> envelope = parseEnvelope(message);
        if (envelope == null || isDuplicate(envelope.eventId())) {
            return;
        }
        String type = envelope.eventType();
        JsonNode payload = envelope.payload();
        if (payload != null) {
            if (EventPayloads.ORDER_CREATED.equals(type) || EventPayloads.ORDER_ITEMS_ADDED.equals(type)) {
                applyOrderSnapshot(payload, resolveEventTime(envelope, null));
            } else if (EventPayloads.ORDER_STATUS_CHANGED.equals(type)) {
                EventPayloads.OrderStatusChangedPayload statusPayload =
                        objectMapper.treeToValue(payload, EventPayloads.OrderStatusChangedPayload.class);
                applyOrderStatusChanged(statusPayload, resolveEventTime(envelope, statusPayload.at()));
            }
        }
        markProcessed(envelope.eventId());
    }

    @Transactional
    public void handlePaymentEventMessage(String message) throws Exception {
        EventEnvelope<JsonNode> envelope = parseEnvelope(message);
        if (envelope == null || isDuplicate(envelope.eventId())) {
            return;
        }
        String type = envelope.eventType();
        JsonNode payload = envelope.payload();
        if (payload != null) {
            if (EventPayloads.PAYMENT_COMPLETED.equals(type)) {
                EventPayloads.PaymentCompletedPayload p =
                        objectMapper.treeToValue(payload, EventPayloads.PaymentCompletedPayload.class);
                applyPaymentCompleted(p, resolveEventTime(envelope, p.at()));
            } else if (EventPayloads.REFUND_PROCESSED.equals(type)) {
                EventPayloads.RefundEventPayload r =
                        objectMapper.treeToValue(payload, EventPayloads.RefundEventPayload.class);
                applyRefundProcessed(r, resolveEventTime(envelope, r.at()));
            }
        }
        markProcessed(envelope.eventId());
    }

    @Transactional
    public void handleInventoryEventMessage(String message) throws Exception {
        EventEnvelope<JsonNode> envelope = parseEnvelope(message);
        if (envelope == null || isDuplicate(envelope.eventId())) {
            return;
        }
        if (EventPayloads.CONSUMED.equals(envelope.eventType()) && envelope.payload() != null) {
            EventPayloads.InventoryConsumedPayload payload =
                    objectMapper.treeToValue(envelope.payload(), EventPayloads.InventoryConsumedPayload.class);
            applyInventoryConsumed(payload, resolveEventTime(envelope, null));
        }
        markProcessed(envelope.eventId());
    }

    @Transactional
    public void handleAuditEventMessage(String message) throws Exception {
        EventEnvelope<JsonNode> envelope = parseEnvelope(message);
        if (envelope == null || isDuplicate(envelope.eventId())) {
            return;
        }
        if (EventPayloads.AUDIT_RECORDED.equals(envelope.eventType()) && envelope.payload() != null) {
            EventPayloads.AuditEventPayload payload =
                    objectMapper.treeToValue(envelope.payload(), EventPayloads.AuditEventPayload.class);
            applyAuditRecorded(payload, envelope);
        }
        markProcessed(envelope.eventId());
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.REPORT_OVERVIEW_CACHE, allEntries = true)
    public void rebuildFacts() {
        factOrderItemRepo.deleteAllInBatch();
        factPaymentRepo.deleteAllInBatch();
        factCogsRepo.deleteAllInBatch();
        factOrderRepo.deleteAllInBatch();
        processedEventRepo.deleteAllInBatch();
        log.info("Rebuilt report fact tables and processed_event (audit_log preserved)");
    }

    private void applyOrderSnapshot(JsonNode payload, Instant fallbackTime) {
        Long orderId = nullableLong(payload, "id");
        if (orderId == null) {
            orderId = nullableLong(payload, "orderId");
        }
        if (orderId == null) {
            log.warn("Order snapshot event missing id/orderId");
            return;
        }

        Instant eventAt = parseInstant(payload.get("updatedAt"));
        if (eventAt == null) {
            eventAt = parseInstant(payload.get("createdAt"));
        }
        if (eventAt == null) {
            eventAt = fallbackTime;
        }

        FactOrderEntity order = factOrderRepo.findById(orderId).orElse(null);
        boolean isPlaceholder = (order == null || order.getStatus() == null);
        if (order == null) {
            order = new FactOrderEntity(orderId, eventAt);
        }

        String code = nullableText(payload, "code");
        if (code != null) {
            order.setOrderCode(code);
        }
        Long branchId = nullableLong(payload, "branchId");
        if (branchId != null) {
            order.setBranchId(branchId);
        } else if (order.getBranchId() == null) {
            order.setBranchId(1L);
        }
        String channel = nullableText(payload, "channel");
        if (channel != null) {
            order.setChannel(channel);
        }
        Long customerId = nullableLong(payload, "customerId");
        if (customerId != null) {
            order.setCustomerId(customerId);
        }

        String paymentMethod = nullableText(payload, "paymentMethod");
        if (paymentMethod != null && !paymentMethod.isBlank()) {
            order.setPaymentMethod(paymentMethod);
        }

        String incomingPaymentStatus = nullableText(payload, "paymentStatus");
        if (incomingPaymentStatus != null && paymentStatusRank(incomingPaymentStatus) >= paymentStatusRank(order.getPaymentStatus())) {
            order.setPaymentStatus(incomingPaymentStatus);
        }

        order.setSubtotal(longOrZero(payload, "subtotal"));
        order.setVoucherDiscount(longOrZero(payload, "voucherDiscount"));
        order.setPointsDiscount(longOrZero(payload, "pointsDiscount"));
        order.setDeliveryFee(longOrZero(payload, "deliveryFee"));
        order.setTotal(longOrZero(payload, "total"));
        long incomingRefunded = longOrZero(payload, "refundedTotal");
        if (incomingRefunded > order.getRefundedTotal()) {
            order.setRefundedTotal(incomingRefunded);
        }

        String incomingStatus = nullableText(payload, "status");
        if (incomingStatus != null && (isPlaceholder || !eventAt.isBefore(order.getLastEventAt()))) {
            order.setStatus(incomingStatus);
            order.setLastEventAt(eventAt);
            if ("COMPLETED".equals(incomingStatus)) {
                Instant completedAt = parseInstant(payload.get("completedAt"));
                applyCompletionTimestamp(order, completedAt != null ? completedAt : eventAt);
            }
        }

        factOrderRepo.save(order);

        JsonNode itemsNode = payload.get("items");
        if (itemsNode != null && itemsNode.isArray()) {
            factOrderItemRepo.deleteByOrderId(orderId);
            List<FactOrderItemEntity> items = new ArrayList<>();
            for (JsonNode item : itemsNode) {
                Long productId = nullableLong(item, "productId");
                if (productId == null) {
                    continue;
                }
                String productName = nullableText(item, "productName");
                int quantity = item.path("quantity").asInt(0);
                long lineTotal = item.path("lineTotal").asLong(0L);
                items.add(new FactOrderItemEntity(orderId, productId, productName, quantity, lineTotal));
            }
            if (!items.isEmpty()) {
                factOrderItemRepo.saveAll(items);
            }
        }
    }

    private void applyOrderStatusChanged(EventPayloads.OrderStatusChangedPayload payload, Instant eventAt) {
        FactOrderEntity order = factOrderRepo.findById(payload.orderId())
                .orElseGet(() -> new FactOrderEntity(payload.orderId(), eventAt));

        if (payload.code() != null && order.getOrderCode() == null) {
            order.setOrderCode(payload.code());
        }
        if (payload.customerId() != null && order.getCustomerId() == null) {
            order.setCustomerId(payload.customerId());
        }
        if (payload.paymentStatus() != null
                && paymentStatusRank(payload.paymentStatus()) >= paymentStatusRank(order.getPaymentStatus())) {
            order.setPaymentStatus(payload.paymentStatus());
        }

        if (order.getStatus() == null || !eventAt.isBefore(order.getLastEventAt())) {
            order.setStatus(payload.to());
            order.setLastEventAt(eventAt);
            if ("COMPLETED".equals(payload.to())) {
                applyCompletionTimestamp(order, eventAt);
            }
        }
        factOrderRepo.save(order);
    }

    private void applyPaymentCompleted(EventPayloads.PaymentCompletedPayload payload, Instant paidAt) {
        FactPaymentEntity payment = factPaymentRepo.findById(payload.paymentId())
                .orElseGet(() -> new FactPaymentEntity(
                        payload.paymentId(), payload.orderId(), payload.method(), payload.amount(), paidAt));
        payment.setOrderId(payload.orderId());
        payment.setMethod(payload.method());
        payment.setAmount(payload.amount());
        payment.setPaidAt(paidAt);
        factPaymentRepo.save(payment);

        FactOrderEntity order = factOrderRepo.findById(payload.orderId())
                .orElseGet(() -> new FactOrderEntity(payload.orderId(), paidAt));
        if (payload.method() != null && !payload.method().isBlank()) {
            order.setPaymentMethod(payload.method());
        }
        if (paymentStatusRank("PAID") >= paymentStatusRank(order.getPaymentStatus())) {
            order.setPaymentStatus("PAID");
        }
        factOrderRepo.save(order);
    }

    private void applyRefundProcessed(EventPayloads.RefundEventPayload payload, Instant refundedAt) {
        FactOrderEntity order = factOrderRepo.findById(payload.orderId())
                .orElseGet(() -> new FactOrderEntity(payload.orderId(), refundedAt));
        if (payload.orderCode() != null && order.getOrderCode() == null) {
            order.setOrderCode(payload.orderCode());
        }
        if (payload.customerId() != null && order.getCustomerId() == null) {
            order.setCustomerId(payload.customerId());
        }
        order.setRefundedTotal(order.getRefundedTotal() + payload.amount());
        String newPaymentStatus = payload.full() ? "REFUNDED" : "PARTIALLY_REFUNDED";
        if (paymentStatusRank(newPaymentStatus) >= paymentStatusRank(order.getPaymentStatus())) {
            order.setPaymentStatus(newPaymentStatus);
        }
        factOrderRepo.save(order);
    }

    private void applyInventoryConsumed(EventPayloads.InventoryConsumedPayload payload, Instant consumedAt) {
        List<FactCogsEntity> rows = new ArrayList<>();
        if (payload.items() != null && !payload.items().isEmpty()) {
            for (EventPayloads.ItemCost item : payload.items()) {
                rows.add(new FactCogsEntity(payload.orderId(), item.productId(), item.cost(), consumedAt));
            }
        } else if (payload.totalCost() > 0) {
            rows.add(new FactCogsEntity(payload.orderId(), 0L, payload.totalCost(), consumedAt));
        }
        if (!rows.isEmpty()) {
            factCogsRepo.saveAll(rows);
        }
    }

    private void applyAuditRecorded(EventPayloads.AuditEventPayload payload, EventEnvelope<JsonNode> envelope) throws Exception {
        AuditLogEntity entity = new AuditLogEntity();
        entity.setAt(resolveEventTime(envelope, payload.at()));
        entity.setActorId(payload.actorId());
        entity.setActorName(payload.actorName());
        entity.setActorRole(payload.actorRole());
        entity.setAction(payload.action());
        entity.setEntityType(payload.entityType());
        entity.setEntityId(payload.entityId());
        entity.setBeforeJson(payload.before() == null ? null : objectMapper.writeValueAsString(payload.before()));
        entity.setAfterJson(payload.after() == null ? null : objectMapper.writeValueAsString(payload.after()));
        entity.setReason(payload.reason());
        String traceId = (payload.traceId() != null && !payload.traceId().isBlank())
                ? payload.traceId()
                : envelope.traceId();
        entity.setTraceId(traceId);
        auditLogRepo.save(entity);
    }

    private void applyCompletionTimestamp(FactOrderEntity order, Instant completedAt) {
        order.setCompletedAt(completedAt);
        ZonedDateTime vn = completedAt.atZone(TimeUtil.VN_ZONE);
        order.setOrderDate(vn.toLocalDate());
        order.setOrderHour(vn.getHour());
    }

    private EventEnvelope<JsonNode> parseEnvelope(String message) throws Exception {
        EventEnvelope<JsonNode> envelope = objectMapper.readValue(
                message, new TypeReference<EventEnvelope<JsonNode>>() {}
        );
        if (envelope == null || envelope.eventId() == null || envelope.eventId().isBlank()) {
            log.warn("Skipping Kafka event without eventId");
            return null;
        }
        return envelope;
    }

    private boolean isDuplicate(String eventId) {
        if (processedEventRepo.existsById(new ProcessedEventId(eventId, CONSUMER_NAME))) {
            log.debug("Duplicate event {} ignored", eventId);
            return true;
        }
        return false;
    }

    private void markProcessed(String eventId) {
        processedEventRepo.save(new ProcessedEventEntity(eventId, CONSUMER_NAME, clock.instant()));
    }

    private Instant resolveEventTime(EventEnvelope<?> envelope, OffsetDateTime payloadAt) {
        if (payloadAt != null) {
            return payloadAt.toInstant();
        }
        if (envelope.occurredAt() != null) {
            return envelope.occurredAt().toInstant();
        }
        return clock.instant();
    }

    private static int paymentStatusRank(String status) {
        if (status == null) return 0;
        return switch (status) {
            case "UNPAID" -> 1;
            case "PAID" -> 2;
            case "PARTIALLY_REFUNDED" -> 3;
            case "REFUNDED" -> 4;
            default -> 1;
        };
    }

    private static String nullableText(JsonNode node, String field) {
        JsonNode child = node.get(field);
        return (child == null || child.isNull()) ? null : child.asText();
    }

    private static Long nullableLong(JsonNode node, String field) {
        JsonNode child = node.get(field);
        return (child == null || child.isNull() || !child.isNumber()) ? null : child.asLong();
    }

    private static long longOrZero(JsonNode node, String field) {
        JsonNode child = node.get(field);
        return (child == null || child.isNull()) ? 0L : child.asLong(0L);
    }

    private static Instant parseInstant(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String text = node.asText();
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (Exception ignored) {
            try {
                return Instant.parse(text);
            } catch (Exception ignored2) {
                return null;
            }
        }
    }
}
