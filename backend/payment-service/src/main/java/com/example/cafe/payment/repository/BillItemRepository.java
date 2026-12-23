package com.example.cafe.payment.repository;

import com.example.cafe.payment.entity.BillItemEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface BillItemRepository extends JpaRepository<BillItemEntity, Long> {
    List<BillItemEntity> findByBillIdInOrderByIdAsc(Collection<Long> billIds);
    void deleteByBillIdIn(Collection<Long> billIds);
}
