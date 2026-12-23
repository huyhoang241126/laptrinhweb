package com.example.cafe.inventory.repository;

import com.example.cafe.inventory.entity.ProcessedEventEntity;
import com.example.cafe.inventory.entity.ProcessedEventId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEventEntity, ProcessedEventId> {
}
