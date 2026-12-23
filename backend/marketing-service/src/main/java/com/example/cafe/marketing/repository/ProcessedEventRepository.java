package com.example.cafe.marketing.repository;

import com.example.cafe.marketing.entity.ProcessedEventEntity;
import com.example.cafe.marketing.entity.ProcessedEventId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEventEntity, ProcessedEventId> {
}
