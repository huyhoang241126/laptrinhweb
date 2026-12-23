package com.example.cafe.inventory.repository;

import com.example.cafe.inventory.entity.ConsumedOrderEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsumedOrderRepository extends JpaRepository<ConsumedOrderEntity, Long> {
}
