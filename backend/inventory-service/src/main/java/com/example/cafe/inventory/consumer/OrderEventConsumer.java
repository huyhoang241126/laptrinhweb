package com.example.cafe.inventory.consumer;

import com.cafe.events.Topics;
import com.example.cafe.inventory.service.InventoryConsumptionService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class OrderEventConsumer {

    private final InventoryConsumptionService consumptionService;

    public OrderEventConsumer(InventoryConsumptionService consumptionService) {
        this.consumptionService = consumptionService;
    }

    @KafkaListener(
            topics = Topics.ORDER_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:inventory-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onOrderEvent(String message) throws Exception {
        consumptionService.handleOrderEventMessage(message);
    }
}
