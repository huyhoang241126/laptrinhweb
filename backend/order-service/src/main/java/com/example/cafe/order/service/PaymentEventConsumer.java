package com.example.cafe.order.service;

import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.order.entity.ProcessedEventEntity;
import com.example.cafe.order.entity.ProcessedEventId;
import com.example.cafe.order.repository.ProcessedEventRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * Consumer lắng nghe topic payment.events (B9):
 * idempotent qua bảng processed_event, xử lý PAYMENT_COMPLETED theo payment_version.
 */
@Component
public class PaymentEventConsumer {
    private static final Logger log = LoggerFactory.getLogger(PaymentEventConsumer.class);
    public static final String CONSUMER_NAME = "order-service";

    private final ProcessedEventRepository processedRepo;
    private final OrderService orderService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public PaymentEventConsumer(ProcessedEventRepository processedRepo,
                                OrderService orderService,
                                ObjectMapper objectMapper,
                                Clock clock) {
        this.processedRepo = processedRepo;
        this.orderService = orderService;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @KafkaListener(
            topics = Topics.PAYMENT_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:order-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    @Transactional
    public void onPaymentEvent(String message) throws Exception {
        EventEnvelope<JsonNode> envelope = objectMapper.readValue(
                message, new TypeReference<EventEnvelope<JsonNode>>() {}
        );
        if (envelope == null || envelope.eventId() == null || envelope.eventId().isBlank()) {
            log.warn("Skipping payment event without eventId");
            return;
        }
        ProcessedEventId id = new ProcessedEventId(envelope.eventId(), CONSUMER_NAME);
        if (processedRepo.existsById(id)) {
            log.debug("Duplicate payment event {} ignored", envelope.eventId());
            return;
        }

        if (EventPayloads.PAYMENT_COMPLETED.equals(envelope.eventType()) && envelope.payload() != null) {
            EventPayloads.PaymentCompletedPayload payload = objectMapper.treeToValue(
                    envelope.payload(), EventPayloads.PaymentCompletedPayload.class
            );
            orderService.applyPaymentCompleted(payload);
        } else if (EventPayloads.REFUND_PROCESSED.equals(envelope.eventType()) && envelope.payload() != null) {
            EventPayloads.RefundEventPayload payload = objectMapper.treeToValue(
                    envelope.payload(), EventPayloads.RefundEventPayload.class
            );
            orderService.applyRefundProcessed(payload);
        }

        processedRepo.save(new ProcessedEventEntity(envelope.eventId(), CONSUMER_NAME, clock.instant()));
    }
}
