package com.example.cafe.order.repository;

import com.example.cafe.order.entity.ProcessedEventEntity;
import com.example.cafe.order.entity.ProcessedEventId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEventEntity, ProcessedEventId> {
}
