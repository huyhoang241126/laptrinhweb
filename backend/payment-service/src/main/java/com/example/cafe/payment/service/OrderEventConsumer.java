package com.example.cafe.payment.service;

import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.payment.entity.ProcessedEventEntity;
import com.example.cafe.payment.repository.ProcessedEventRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Component
public class OrderEventConsumer {
    private static final Logger log = LoggerFactory.getLogger(OrderEventConsumer.class);
    public static final String CONSUMER_NAME = "payment-service";

    private final ProcessedEventRepository processedRepo;
    private final RefundService refundService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final int appTier;

    public OrderEventConsumer(ProcessedEventRepository processedRepo,
                              RefundService refundService,
                              ObjectMapper objectMapper,
                              Clock clock,
                              @Value("${app.tier:1}") int appTier) {
        this.processedRepo = processedRepo;
        this.refundService = refundService;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.appTier = appTier;
    }

    @KafkaListener(
            topics = Topics.ORDER_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:payment-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    @Transactional
    public void onOrderEvent(String message) throws Exception {
        EventEnvelope<JsonNode> envelope = objectMapper.readValue(
                message, new TypeReference<EventEnvelope<JsonNode>>() {}
        );
        if (envelope == null || envelope.eventId() == null || envelope.eventId().isBlank()) {
            log.warn("Skipping order event without eventId");
            return;
        }
        if (processedRepo.existsByEventIdAndConsumer(envelope.eventId(), CONSUMER_NAME)) {
            log.debug("Duplicate order event {} ignored", envelope.eventId());
            return;
        }

        if (appTier >= 2
                && EventPayloads.ORDER_STATUS_CHANGED.equals(envelope.eventType())
                && envelope.payload() != null) {
            EventPayloads.OrderStatusChangedPayload payload = objectMapper.treeToValue(
                    envelope.payload(), EventPayloads.OrderStatusChangedPayload.class
            );
            if ("CANCELLED".equals(payload.to())
                    && ("PAID".equals(payload.paymentStatus()) || "PARTIALLY_REFUNDED".equals(payload.paymentStatus()))) {
                refundService.autoRefundCancelledOrder(payload.orderId(), payload.reason());
            }
        }

        processedRepo.save(new ProcessedEventEntity(envelope.eventId(), CONSUMER_NAME, clock.instant()));
    }
}
