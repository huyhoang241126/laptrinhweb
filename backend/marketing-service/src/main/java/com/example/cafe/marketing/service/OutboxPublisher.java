package com.example.cafe.marketing.service;

import com.cafe.events.EventEnvelope;
import com.example.cafe.marketing.entity.OutboxEventEntity;
import com.example.cafe.marketing.repository.OutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.time.Clock;

@Component
public class OutboxPublisher {
    private static final String PRODUCER = "marketing-service";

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
        String traceId = MDC.get("traceId");
        EventEnvelope<T> envelope = EventEnvelope.of(eventType, PRODUCER, traceId, payload, clock);
        String json;
        try {
            json = objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize outbox event " + eventType, e);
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
