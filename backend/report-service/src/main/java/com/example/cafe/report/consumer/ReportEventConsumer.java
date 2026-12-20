package com.example.cafe.report.consumer;

import com.cafe.events.Topics;
import com.example.cafe.report.service.ReportIngestionService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class ReportEventConsumer {

    private final ReportIngestionService ingestionService;

    public ReportEventConsumer(ReportIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @KafkaListener(
            topics = Topics.ORDER_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:report-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onOrderEvent(String message) throws Exception {
        ingestionService.handleOrderEventMessage(message);
    }

    @KafkaListener(
            topics = Topics.PAYMENT_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:report-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onPaymentEvent(String message) throws Exception {
        ingestionService.handlePaymentEventMessage(message);
    }

    @KafkaListener(
            topics = Topics.INVENTORY_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:report-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onInventoryEvent(String message) throws Exception {
        ingestionService.handleInventoryEventMessage(message);
    }

    @KafkaListener(
            topics = Topics.AUDIT_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:report-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onAuditEvent(String message) throws Exception {
        ingestionService.handleAuditEventMessage(message);
    }
}
