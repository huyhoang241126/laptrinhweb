package com.example.cafe.report.repository;

import com.example.cafe.report.entity.FactPaymentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FactPaymentRepository extends JpaRepository<FactPaymentEntity, Long> {

    List<FactPaymentEntity> findByOrderId(Long orderId);
}
