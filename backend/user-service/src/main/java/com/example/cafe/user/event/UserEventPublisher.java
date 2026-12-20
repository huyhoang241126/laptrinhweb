package com.example.cafe.user.event;

import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.user.entity.UserEntity;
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
 * Phát sự kiện Kafka (user.events, audit.events) sau khi giao dịch DB commit (B9).
 */
@Component
public class UserEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(UserEventPublisher.class);
    private static final String PRODUCER = "user-service";

    public record OutboundKafkaEvent(String topic, String key, EventEnvelope<?> envelope) {}

    private final ApplicationEventPublisher appEvents;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public UserEventPublisher(ApplicationEventPublisher appEvents,
                              KafkaTemplate<String, String> kafka,
                              ObjectMapper objectMapper,
                              Clock clock) {
        this.appEvents = appEvents;
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public void publishUserRegistered(UserEntity u) {
        publishUserEvent(EventPayloads.USER_REGISTERED, u);
    }

    public void publishUserUpdated(UserEntity u) {
        publishUserEvent(EventPayloads.USER_UPDATED, u);
    }

    public void publishStaffChanged(UserEntity u) {
        publishUserEvent(EventPayloads.STAFF_CHANGED, u);
    }

    private void publishUserEvent(String eventType, UserEntity u) {
        EventPayloads.UserEventPayload payload = new EventPayloads.UserEventPayload(
                u.getId(), u.getFullName(), u.getRole(), u.getPhone(), u.getHourlyRate(), u.isActive());
        EventEnvelope<EventPayloads.UserEventPayload> envelope = EventEnvelope.of(
                eventType, PRODUCER, currentTraceId(), payload, clock);
        appEvents.publishEvent(new OutboundKafkaEvent(Topics.USER_EVENTS, String.valueOf(u.getId()), envelope));
    }

    public void publishAudit(AuthContext actor, String actorName, String action, String entityType,
                             String entityId, Map<String, Object> before, Map<String, Object> after, String reason) {
        long actorId = (actor != null && actor.userId() != null) ? actor.userId() : 0L;
        String actorRole = (actor != null && actor.role() != null) ? actor.role() : "SYSTEM";
        String name = (actorName != null && !actorName.isBlank()) ? actorName : actorRole;
        String traceId = currentTraceId();
        EventPayloads.AuditEventPayload payload = new EventPayloads.AuditEventPayload(
                actorId, name, actorRole, action, entityType, entityId,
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
