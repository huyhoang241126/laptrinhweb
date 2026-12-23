package com.example.cafe.inventory.repository;

import com.example.cafe.inventory.entity.PurchaseReceiptEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PurchaseReceiptRepository extends JpaRepository<PurchaseReceiptEntity, Long> {
    List<PurchaseReceiptEntity> findAllByOrderByReceivedAtDescIdDesc();
}
