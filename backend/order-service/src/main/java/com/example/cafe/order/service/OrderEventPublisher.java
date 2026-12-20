package com.example.cafe.order.service;

import com.cafe.events.EventEnvelope;
import com.cafe.events.Topics;
import com.example.cafe.order.entity.OutboxEventEntity;
import com.example.cafe.order.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * Lưu sự kiện dạng EventEnvelope vào bảng outbox_event trong CÙNG giao dịch DB (B5.6, B9).
 * Tuyệt đối không gọi kafkaTemplate.send trực tiếp trong transaction.
 */
@Component
public class OrderEventPublisher {
    private static final String PRODUCER = "order-service";

    private final OutboxEventRepository outboxRepo;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public OrderEventPublisher(OutboxEventRepository outboxRepo, ObjectMapper objectMapper, Clock clock) {
        this.outboxRepo = outboxRepo;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public <T> void enqueueOrderEvent(String partitionKey, String eventType, T payload) {
        enqueue(Topics.ORDER_EVENTS, partitionKey, eventType, payload);
    }

    public <T> void enqueue(String topic, String partitionKey, String eventType, T payload) {
        String traceId = MDC.get("traceId");
        EventEnvelope<T> envelope = EventEnvelope.of(eventType, PRODUCER, traceId, payload, clock);
        try {
            String json = objectMapper.writeValueAsString(envelope);
            OutboxEventEntity row = new OutboxEventEntity();
            row.setEventId(envelope.eventId());
            row.setTopic(topic);
            row.setPartitionKey(partitionKey);
            row.setEventType(eventType);
            row.setPayloadJson(json);
            row.setCreatedAt(clock.instant());
            outboxRepo.save(row);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize outbox event " + eventType, e);
        }
    }
}
