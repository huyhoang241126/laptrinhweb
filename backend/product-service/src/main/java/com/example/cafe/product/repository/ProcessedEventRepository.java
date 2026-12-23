package com.example.cafe.product.repository;

import com.example.cafe.product.entity.ProcessedEventEntity;
import com.example.cafe.product.entity.ProcessedEventId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEventEntity, ProcessedEventId> {

    @Modifying
    @Query("DELETE FROM ProcessedEventEntity p WHERE p.processedAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);
}
