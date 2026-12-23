package com.example.cafe.inventory.repository;

import com.example.cafe.inventory.dto.InventoryDtos.MovementType;
import com.example.cafe.inventory.entity.StockMovementEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface StockMovementRepository extends JpaRepository<StockMovementEntity, Long> {

    @Query("""
            SELECT m FROM StockMovementEntity m
            WHERE (:ingredientId IS NULL OR m.ingredientId = :ingredientId)
              AND (:type IS NULL OR m.type = :type)
              AND (:fromTime IS NULL OR m.createdAt >= :fromTime)
              AND (:toTime IS NULL OR m.createdAt < :toTime)
            ORDER BY m.createdAt DESC, m.id DESC
            """)
    Page<StockMovementEntity> search(
            @Param("ingredientId") Long ingredientId,
            @Param("type") MovementType type,
            @Param("fromTime") Instant fromTime,
            @Param("toTime") Instant toTime,
            Pageable pageable
    );

    @Query("""
            SELECT m FROM StockMovementEntity m
            WHERE (:fromTime IS NULL OR m.createdAt >= :fromTime)
              AND (:toTime IS NULL OR m.createdAt < :toTime)
            """)
    List<StockMovementEntity> findByPeriod(
            @Param("fromTime") Instant fromTime,
            @Param("toTime") Instant toTime
    );
}
