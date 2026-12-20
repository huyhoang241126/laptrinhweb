package com.example.cafe.report.repository;

import com.example.cafe.report.entity.FactOrderItemEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface FactOrderItemRepository extends JpaRepository<FactOrderItemEntity, Long> {

    void deleteByOrderId(Long orderId);

    List<FactOrderItemEntity> findByOrderId(Long orderId);

    List<FactOrderItemEntity> findByOrderIdIn(Collection<Long> orderIds);
}
