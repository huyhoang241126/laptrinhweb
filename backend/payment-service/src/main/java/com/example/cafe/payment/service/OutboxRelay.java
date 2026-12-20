package com.example.cafe.payment.service;

import com.cafe.events.EventEnvelope;
import com.example.cafe.payment.entity.OutboxEventEntity;
import com.example.cafe.payment.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final String PRODUCER = "payment-service";
    private static final int BATCH_SIZE = 50;
    private static final Duration RETENTION = Duration.ofDays(3);

    private final OutboxEventRepository outboxRepo;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public OutboxRelay(OutboxEventRepository outboxRepo,
                       KafkaTemplate<String, String> kafkaTemplate,
                       ObjectMapper objectMapper,
                       Clock clock) {
        this.outboxRepo = outboxRepo;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public <T> OutboxEventEntity enqueue(String topic, String partitionKey, String eventType, T payload) {
        String traceId = MDC.get("traceId");
        EventEnvelope<T> envelope = EventEnvelope.of(eventType, PRODUCER, traceId, payload, clock);
        String json;
        try {
            json = objectMapper.writeValueAsString(envelope);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot serialize outbox event " + eventType, e);
        }
        OutboxEventEntity entity = new OutboxEventEntity();
        entity.setEventId(envelope.eventId());
        entity.setTopic(topic);
        entity.setPartitionKey(partitionKey);
        entity.setEventType(eventType);
        entity.setPayloadJson(json);
        entity.setCreatedAt(clock.instant());
        return outboxRepo.save(entity);
    }

    @Scheduled(fixedDelay = 500)
    @Transactional
    public void relayPending() {
        List<OutboxEventEntity> pending = outboxRepo.findPendingForUpdateSkipLocked(BATCH_SIZE);
        for (OutboxEventEntity event : pending) {
            try {
                kafkaTemplate.send(event.getTopic(), event.getPartitionKey(), event.getPayloadJson())
                        .get(5, TimeUnit.SECONDS);
                event.setSentAt(clock.instant());
                outboxRepo.save(event);
            } catch (Exception e) {
                log.warn("Failed to relay outbox event {} (topic={}): {}",
                        event.getEventId(), event.getTopic(), e.getMessage());
                break;
            }
        }
    }

    @Scheduled(fixedDelay = 3600000)
    @Transactional
    public void cleanupSentEvents() {
        Instant cutoff = clock.instant().minus(RETENTION);
        int deleted = outboxRepo.deleteSentBefore(cutoff);
        if (deleted > 0) {
            log.info("Cleaned up {} sent outbox events older than {}", deleted, cutoff);
        }
    }
}
