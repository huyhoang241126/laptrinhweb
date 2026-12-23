package com.example.cafe.inventory.repository;

import com.example.cafe.inventory.entity.PurchaseReceiptLineEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface PurchaseReceiptLineRepository extends JpaRepository<PurchaseReceiptLineEntity, Long> {
    List<PurchaseReceiptLineEntity> findByReceiptIdOrderByIdAsc(Long receiptId);
    List<PurchaseReceiptLineEntity> findByReceiptIdInOrderByIdAsc(Collection<Long> receiptIds);
}
