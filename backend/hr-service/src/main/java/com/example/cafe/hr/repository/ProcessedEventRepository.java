package com.example.cafe.hr.repository;

import com.example.cafe.hr.entity.ProcessedEventEntity;
import com.example.cafe.hr.entity.ProcessedEventId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEventEntity, ProcessedEventId> {
}
