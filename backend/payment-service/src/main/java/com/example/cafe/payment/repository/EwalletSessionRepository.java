package com.example.cafe.payment.repository;

import com.example.cafe.payment.entity.EwalletSessionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface EwalletSessionRepository extends JpaRepository<EwalletSessionEntity, Long> {
    Optional<EwalletSessionEntity> findByPaymentId(Long paymentId);
}
