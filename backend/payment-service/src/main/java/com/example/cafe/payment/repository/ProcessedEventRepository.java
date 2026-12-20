package com.example.cafe.payment.repository;

import com.example.cafe.payment.entity.ProcessedEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEventEntity, ProcessedEventEntity.ProcessedEventId> {
    boolean existsByEventIdAndConsumer(String eventId, String consumer);
}
