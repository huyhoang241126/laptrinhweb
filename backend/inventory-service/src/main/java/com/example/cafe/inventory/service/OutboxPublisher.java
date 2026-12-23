package com.example.cafe.inventory.service;

import com.cafe.events.EventEnvelope;
import com.example.cafe.inventory.entity.OutboxEventEntity;
import com.example.cafe.inventory.repository.OutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.time.Clock;

@Component
public class OutboxPublisher {
    private static final String PRODUCER = "inventory-service";

    private final OutboxEventRepository outboxRepo;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public OutboxPublisher(OutboxEventRepository outboxRepo,
                           ObjectMapper objectMapper,
                           Clock clock) {
        this.outboxRepo = outboxRepo;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public <T> void enqueue(String topic, String partitionKey, String eventType, T payload) {
        enqueue(topic, partitionKey, eventType, payload, MDC.get("traceId"));
    }

    public <T> void enqueue(String topic, String partitionKey, String eventType, T payload, String traceId) {
        EventEnvelope<T> envelope = EventEnvelope.of(eventType, PRODUCER, traceId, payload, clock);
        String json;
        try {
            json = objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize outbox payload for " + eventType, e);
        }

        OutboxEventEntity entity = new OutboxEventEntity();
        entity.setEventId(envelope.eventId());
        entity.setTopic(topic);
        entity.setPartitionKey(partitionKey);
        entity.setEventType(eventType);
        entity.setPayloadJson(json);
        entity.setCreatedAt(clock.instant());
        outboxRepo.save(entity);
    }
}
