package com.example.cafe.hr.consumer;

import com.cafe.events.Topics;
import com.example.cafe.hr.service.StaffSyncService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class UserEventConsumer {

    private final StaffSyncService staffSyncService;

    public UserEventConsumer(StaffSyncService staffSyncService) {
        this.staffSyncService = staffSyncService;
    }

    @KafkaListener(
            topics = Topics.USER_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:hr-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onUserEvent(String message) throws Exception {
        staffSyncService.handleUserEventMessage(message);
    }
}
