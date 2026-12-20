package com.example.cafe.product.service;

import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.product.entity.Product;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Phát sự kiện Kafka (menu.events, audit.events) dưới dạng EventEnvelope sau khi DB commit (B9).
 */
@Service
public class MenuEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(MenuEventPublisher.class);
    private static final String PRODUCER = "product-service";

    public record OutboundKafkaEvent(String topic, String key, EventEnvelope<?> envelope) {}

    private final ApplicationEventPublisher appEvents;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public MenuEventPublisher(ApplicationEventPublisher appEvents,
                              KafkaTemplate<String, String> kafkaTemplate,
                              ObjectMapper objectMapper,
                              Clock clock) {
        this.appEvents = appEvents;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public void publishProductChanged(Product product, String action) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("productId", product.getId());
        payload.put("action", action);
        payload.put("name", product.getName());
        payload.put("categoryId", product.getCategoryId());
        payload.put("basePrice", product.getBasePrice());
        payload.put("active", product.isActive());

        EventEnvelope<Map<String, Object>> envelope = EventEnvelope.of(
                EventPayloads.PRODUCT_CHANGED, PRODUCER, currentTraceId(), payload, clock);
        appEvents.publishEvent(new OutboundKafkaEvent(Topics.MENU_EVENTS, String.valueOf(product.getId()), envelope));
    }

    public void publishAvailability(Long productId, boolean available, String unavailableReason) {
        EventPayloads.ProductAvailabilityPayload payload = new EventPayloads.ProductAvailabilityPayload(
                productId, available, unavailableReason);
        EventEnvelope<EventPayloads.ProductAvailabilityPayload> envelope = EventEnvelope.of(
                EventPayloads.PRODUCT_AVAILABILITY_CHANGED, PRODUCER, currentTraceId(), payload, clock);
        appEvents.publishEvent(new OutboundKafkaEvent(Topics.MENU_EVENTS, String.valueOf(productId), envelope));
    }

    public void publishAudit(AuthContext actor, String action, String entityType, String entityId,
                             Map<String, Object> before, Map<String, Object> after, String reason) {
        long actorId = (actor != null && actor.userId() != null) ? actor.userId() : 0L;
        String actorRole = (actor != null && actor.role() != null) ? actor.role() : "SYSTEM";
        String traceId = currentTraceId();
        EventPayloads.AuditEventPayload payload = new EventPayloads.AuditEventPayload(
                actorId, actorRole, actorRole, action, entityType, entityId,
                before, after, reason, traceId, TimeUtil.nowVn(clock));
        EventEnvelope<EventPayloads.AuditEventPayload> envelope = EventEnvelope.of(
                EventPayloads.AUDIT_RECORDED, PRODUCER, traceId, payload, clock);
        appEvents.publishEvent(new OutboundKafkaEvent(Topics.AUDIT_EVENTS, entityId, envelope));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOutbound(OutboundKafkaEvent event) {
        try {
            String json = objectMapper.writeValueAsString(event.envelope());
            kafkaTemplate.send(event.topic(), event.key(), json).whenComplete((res, ex) -> {
                if (ex != null) {
                    log.warn("Kafka send failed for {} on {}: {}",
                            event.envelope().eventType(), event.topic(), ex.getMessage());
                }
            });
        } catch (Exception e) {
            log.warn("Kafka serialize/send failed for {} on {}: {}",
                    event.envelope().eventType(), event.topic(), e.getMessage());
        }
    }

    private String currentTraceId() {
        String traceId = MDC.get("traceId");
        return traceId == null ? "" : traceId;
    }
}
