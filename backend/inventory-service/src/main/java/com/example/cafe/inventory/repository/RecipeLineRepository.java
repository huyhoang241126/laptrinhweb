package com.example.cafe.inventory.repository;

import com.example.cafe.inventory.entity.RecipeLineEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface RecipeLineRepository extends JpaRepository<RecipeLineEntity, Long> {
    List<RecipeLineEntity> findByRecipeIdOrderByIdAsc(Long recipeId);
    List<RecipeLineEntity> findByRecipeIdIn(Collection<Long> recipeIds);
    List<RecipeLineEntity> findByIngredientId(Long ingredientId);
    boolean existsByIngredientId(Long ingredientId);
    void deleteByRecipeId(Long recipeId);
}
