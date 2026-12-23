package com.example.cafe.payment.repository;

import com.example.cafe.payment.dto.PaymentDtos.PaymentState;
import com.example.cafe.payment.entity.PaymentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<PaymentEntity, Long> {
    List<PaymentEntity> findByOrderIdOrderByCreatedAtAsc(Long orderId);
    Optional<PaymentEntity> findFirstByOrderIdAndStatusOrderByPaidAtDesc(Long orderId, PaymentState status);
    List<PaymentEntity> findByShiftIdAndStatus(Long shiftId, PaymentState status);

    @Query("SELECT COALESCE(MAX(p.paymentVersion), 0) FROM PaymentEntity p WHERE p.orderId = :orderId")
    long findMaxPaymentVersionByOrderId(@Param("orderId") Long orderId);
}
