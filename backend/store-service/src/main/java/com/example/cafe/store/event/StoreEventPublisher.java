package com.example.cafe.store.event;

import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.store.dto.StoreDtos.DiningTableDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.util.Map;

/**
 * Phát sự kiện Kafka (table.events, audit.events) theo EventEnvelope sau khi DB commit (B9).
 */
@Component
public class StoreEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(StoreEventPublisher.class);
    private static final String PRODUCER = "store-service";

    public record OutboundKafkaEvent(String topic, String key, EventEnvelope<?> envelope) {}

    private final ApplicationEventPublisher appEvents;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public StoreEventPublisher(ApplicationEventPublisher appEvents,
                               KafkaTemplate<String, String> kafka,
                               ObjectMapper objectMapper,
                               Clock clock) {
        this.appEvents = appEvents;
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public void publishTableStatusChanged(DiningTableDto table) {
        EventEnvelope<DiningTableDto> envelope = EventEnvelope.of(
                EventPayloads.TABLE_STATUS_CHANGED, PRODUCER, currentTraceId(), table, clock);
        appEvents.publishEvent(new OutboundKafkaEvent(Topics.TABLE_EVENTS, String.valueOf(table.id()), envelope));
    }

    public void publishConfigAudit(AuthContext actor, String entityType, String entityId,
                                   Map<String, Object> before, Map<String, Object> after, String reason) {
        long actorId = (actor != null && actor.userId() != null) ? actor.userId() : 0L;
        String actorRole = (actor != null && actor.role() != null) ? actor.role() : "SYSTEM";
        String traceId = currentTraceId();
        EventPayloads.AuditEventPayload payload = new EventPayloads.AuditEventPayload(
                actorId, actorRole, actorRole, "CONFIG_CHANGE", entityType, entityId,
                before, after, reason, traceId, TimeUtil.nowVn(clock));
        EventEnvelope<EventPayloads.AuditEventPayload> envelope = EventEnvelope.of(
                EventPayloads.AUDIT_RECORDED, PRODUCER, traceId, payload, clock);
        appEvents.publishEvent(new OutboundKafkaEvent(Topics.AUDIT_EVENTS, entityId, envelope));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOutbound(OutboundKafkaEvent event) {
        try {
            String json = objectMapper.writeValueAsString(event.envelope());
            kafka.send(event.topic(), event.key(), json).whenComplete((res, ex) -> {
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
