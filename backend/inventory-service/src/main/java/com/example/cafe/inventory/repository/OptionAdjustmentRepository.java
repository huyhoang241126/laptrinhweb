package com.example.cafe.inventory.repository;

import com.example.cafe.inventory.entity.OptionAdjustmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface OptionAdjustmentRepository extends JpaRepository<OptionAdjustmentEntity, Long> {
    List<OptionAdjustmentEntity> findByRecipeIdOrderByIdAsc(Long recipeId);
    List<OptionAdjustmentEntity> findByIngredientId(Long ingredientId);
    List<OptionAdjustmentEntity> findByOptionIdIn(Collection<Long> optionIds);
    boolean existsByIngredientId(Long ingredientId);
    void deleteByRecipeId(Long recipeId);
}
