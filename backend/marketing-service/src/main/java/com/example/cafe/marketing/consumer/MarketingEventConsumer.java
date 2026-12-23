package com.example.cafe.marketing.consumer;

import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.marketing.client.OrderClient;
import com.example.cafe.marketing.entity.ProcessedEventEntity;
import com.example.cafe.marketing.entity.ProcessedEventId;
import com.example.cafe.marketing.repository.ProcessedEventRepository;
import com.example.cafe.marketing.service.LoyaltyService;
import com.example.cafe.marketing.service.PromotionService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Component
public class MarketingEventConsumer {
    private static final Logger log = LoggerFactory.getLogger(MarketingEventConsumer.class);
    private static final String CONSUMER = "marketing-service";

    private final ObjectMapper objectMapper;
    private final ProcessedEventRepository processedRepo;
    private final OrderClient orderClient;
    private final LoyaltyService loyaltyService;
    private final PromotionService promotionService;
    private final Clock clock;

    public MarketingEventConsumer(ObjectMapper objectMapper,
                                  ProcessedEventRepository processedRepo,
                                  OrderClient orderClient,
                                  LoyaltyService loyaltyService,
                                  PromotionService promotionService,
                                  Clock clock) {
        this.objectMapper = objectMapper;
        this.processedRepo = processedRepo;
        this.orderClient = orderClient;
        this.loyaltyService = loyaltyService;
        this.promotionService = promotionService;
        this.clock = clock;
    }

    @KafkaListener(topics = Topics.ORDER_EVENTS, groupId = "${spring.kafka.consumer.group-id:marketing-service}")
    @Transactional
    public void onOrderEvent(String message) throws Exception {
        EventEnvelope<JsonNode> env = objectMapper.readValue(message, new TypeReference<>() {});
        if (env.eventId() == null || alreadyProcessed(env.eventId())) {
            return;
        }

        if (EventPayloads.ORDER_STATUS_CHANGED.equals(env.eventType())) {
            EventPayloads.OrderStatusChangedPayload payload =
                    objectMapper.treeToValue(env.payload(), EventPayloads.OrderStatusChangedPayload.class);
            if ("COMPLETED".equals(payload.to()) && "PAID".equals(payload.paymentStatus())
                    && payload.customerId() != null) {
                OrderClient.OrderInfo order = orderClient.getOrder(payload.orderId());
                loyaltyService.earnForCompletedOrder(order);
            } else if ("REJECTED".equals(payload.to()) || "CANCELLED".equals(payload.to())) {
                promotionService.releaseByOrderId(payload.orderId());
            }
        }

        markProcessed(env.eventId());
    }

    @KafkaListener(topics = Topics.PAYMENT_EVENTS, groupId = "${spring.kafka.consumer.group-id:marketing-service}")
    @Transactional
    public void onPaymentEvent(String message) throws Exception {
        EventEnvelope<JsonNode> env = objectMapper.readValue(message, new TypeReference<>() {});
        if (env.eventId() == null || alreadyProcessed(env.eventId())) {
            return;
        }

        if (EventPayloads.REFUND_PROCESSED.equals(env.eventType())) {
            EventPayloads.RefundEventPayload payload =
                    objectMapper.treeToValue(env.payload(), EventPayloads.RefundEventPayload.class);
            if (payload.full()) {
                promotionService.releaseByOrderId(payload.orderId());
                loyaltyService.handleFullRefund(payload.orderId(), payload.customerId());
            }
        }

        markProcessed(env.eventId());
    }

    private boolean alreadyProcessed(String eventId) {
        boolean exists = processedRepo.existsById(new ProcessedEventId(eventId, CONSUMER));
        if (exists) {
            log.debug("Skipping already processed eventId={}", eventId);
        }
        return exists;
    }

    private void markProcessed(String eventId) {
        processedRepo.save(new ProcessedEventEntity(eventId, CONSUMER, clock.instant()));
    }
}
