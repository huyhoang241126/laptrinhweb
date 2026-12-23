package com.example.cafe.payment.repository;

import com.example.cafe.payment.dto.PaymentDtos.RefundStatus;
import com.example.cafe.payment.entity.RefundEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface RefundRepository extends JpaRepository<RefundEntity, Long> {
    List<RefundEntity> findByRequestedByIdOrderByCreatedAtDesc(Long requestedById);

    Page<RefundEntity> findByStatusOrderByCreatedAtDesc(RefundStatus status, Pageable pageable);

    Page<RefundEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @Query("SELECT COALESCE(SUM(r.amount), 0) FROM RefundEntity r WHERE r.orderId = :orderId AND r.status = :status")
    long sumAmountByOrderIdAndStatus(@Param("orderId") Long orderId, @Param("status") RefundStatus status);

    @Query("SELECT COUNT(r) FROM RefundEntity r WHERE r.orderId = :orderId AND r.status = :status")
    long countByOrderIdAndStatus(@Param("orderId") Long orderId, @Param("status") RefundStatus status);

    default long sumProcessedAmountByOrderId(Long orderId) {
        return sumAmountByOrderIdAndStatus(orderId, RefundStatus.PROCESSED);
    }

    default long countProcessedByOrderId(Long orderId) {
        return countByOrderIdAndStatus(orderId, RefundStatus.PROCESSED);
    }
}
