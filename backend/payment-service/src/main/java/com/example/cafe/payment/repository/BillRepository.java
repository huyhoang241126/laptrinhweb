package com.example.cafe.payment.repository;

import com.example.cafe.payment.entity.BillEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BillRepository extends JpaRepository<BillEntity, Long> {
    List<BillEntity> findByOrderIdOrderByIdAsc(Long orderId);
    Optional<BillEntity> findByIdAndOrderId(Long id, Long orderId);
    void deleteByOrderId(Long orderId);
}
