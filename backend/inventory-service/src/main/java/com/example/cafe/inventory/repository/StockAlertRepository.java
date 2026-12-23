package com.example.cafe.inventory.repository;

import com.example.cafe.inventory.dto.InventoryDtos.AlertType;
import com.example.cafe.inventory.entity.StockAlertEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockAlertRepository extends JpaRepository<StockAlertEntity, Long> {
    boolean existsByIngredientIdAndTypeAndAcknowledgedFalse(Long ingredientId, AlertType type);
    List<StockAlertEntity> findByAcknowledgedOrderByCreatedAtDescIdDesc(boolean acknowledged);
    List<StockAlertEntity> findAllByOrderByCreatedAtDescIdDesc();
}
