package com.example.cafe.recommendation.service;

import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.recommendation.service.RecommendationService.OrderItemQuantity;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Consumer lắng nghe topic order.events (B5.9 & B9):
 * cập nhật Redis ZSET reco:popular:{yyyyMMdd} và reco:user:{userId}.
 */
@Service
public class RecommendationKafkaListener {

    private static final Logger log = LoggerFactory.getLogger(RecommendationKafkaListener.class);

    private final RecommendationService recommendationService;
    private final ObjectMapper objectMapper;

    public RecommendationKafkaListener(RecommendationService recommendationService,
                                       ObjectMapper objectMapper) {
        this.recommendationService = recommendationService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(
            id = "recommendation-order-events",
            topics = Topics.ORDER_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:recommendation-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onOrderEvent(String message) throws Exception {
        EventEnvelope<JsonNode> envelope = objectMapper.readValue(
                message, new TypeReference<EventEnvelope<JsonNode>>() {}
        );
        if (envelope == null || envelope.eventId() == null || envelope.eventId().isBlank()) {
            log.warn("Skipping order event without eventId");
            return;
        }

        String eventType = envelope.eventType();
        JsonNode payload = envelope.payload();
        if (payload == null || payload.isNull()) {
            return;
        }

        if (EventPayloads.ORDER_CREATED.equals(eventType)) {
            List<OrderItemQuantity> items = extractItems(payload);
            Long customerId = extractCustomerId(payload);
            recommendationService.recordOrderItems(envelope.eventId(), envelope.occurredAt(), customerId, items);
            log.info("Processed ORDER_CREATED for recommendation: eventId={}, items={}", envelope.eventId(), items.size());
        } else if (EventPayloads.ORDER_STATUS_CHANGED.equals(eventType)) {
            String toStatus = payload.hasNonNull("to") ? payload.get("to").asText() : null;
            List<OrderItemQuantity> items = extractItems(payload);
            if (!items.isEmpty() && (toStatus == null || "COMPLETED".equalsIgnoreCase(toStatus))) {
                Long customerId = extractCustomerId(payload);
                recommendationService.recordOrderItems(envelope.eventId(), envelope.occurredAt(), customerId, items);
                log.info("Processed ORDER_STATUS_CHANGED({}) for recommendation: eventId={}, items={}",
                        toStatus, envelope.eventId(), items.size());
            }
        }
    }

    private Long extractCustomerId(JsonNode payload) {
        if (payload.hasNonNull("customerId")) {
            return payload.get("customerId").asLong();
        }
        if (payload.hasNonNull("userId")) {
            return payload.get("userId").asLong();
        }
        return null;
    }

    private List<OrderItemQuantity> extractItems(JsonNode payload) {
        JsonNode itemsNode = payload.get("items");
        if (itemsNode == null || !itemsNode.isArray()) {
            return List.of();
        }
        List<OrderItemQuantity> items = new ArrayList<>(itemsNode.size());
        for (JsonNode item : itemsNode) {
            if (item == null || !item.hasNonNull("productId")) {
                continue;
            }
            Long productId = item.get("productId").asLong();
            int qty = item.hasNonNull("quantity") ? item.get("quantity").asInt() : 0;
            if (qty > 0) {
                items.add(new OrderItemQuantity(productId, qty));
            }
        }
        return items;
    }
}
