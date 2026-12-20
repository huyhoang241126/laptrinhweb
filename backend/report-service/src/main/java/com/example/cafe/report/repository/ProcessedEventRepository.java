package com.example.cafe.report.repository;

import com.example.cafe.report.entity.ProcessedEventEntity;
import com.example.cafe.report.entity.ProcessedEventId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEventEntity, ProcessedEventId> {
}
