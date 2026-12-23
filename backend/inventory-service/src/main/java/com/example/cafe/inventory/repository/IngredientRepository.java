package com.example.cafe.inventory.repository;

import com.example.cafe.inventory.dto.InventoryDtos.IngredientStatus;
import com.example.cafe.inventory.entity.IngredientEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface IngredientRepository extends JpaRepository<IngredientEntity, Long> {
    Optional<IngredientEntity> findByNameIgnoreCase(String name);
    boolean existsByNameIgnoreCase(String name);
    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
    List<IngredientEntity> findAllByStatusOrderByNameAsc(IngredientStatus status);
    List<IngredientEntity> findAllByOrderByNameAsc();
}
