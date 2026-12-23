package com.example.cafe.payment.repository;

import com.example.cafe.payment.dto.PaymentDtos.ShiftStatus;
import com.example.cafe.payment.entity.CashShiftEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface CashShiftRepository extends JpaRepository<CashShiftEntity, Long> {
    Optional<CashShiftEntity> findFirstByCashierIdAndStatusOrderByOpenedAtDesc(Long cashierId, ShiftStatus status);

    boolean existsByCashierIdAndStatus(Long cashierId, ShiftStatus status);

    @Query("""
            SELECT s FROM CashShiftEntity s
            WHERE (:cashierId IS NULL OR s.cashierId = :cashierId)
              AND (:fromTime IS NULL OR s.openedAt >= :fromTime)
              AND (:toTime IS NULL OR s.openedAt < :toTime)
            ORDER BY s.openedAt DESC
            """)
    Page<CashShiftEntity> findFiltered(
            @Param("cashierId") Long cashierId,
            @Param("fromTime") Instant fromTime,
            @Param("toTime") Instant toTime,
            Pageable pageable
    );
}
