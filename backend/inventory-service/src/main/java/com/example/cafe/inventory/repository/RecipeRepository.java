package com.example.cafe.inventory.repository;

import com.example.cafe.inventory.entity.RecipeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RecipeRepository extends JpaRepository<RecipeEntity, Long> {
    Optional<RecipeEntity> findByProductId(Long productId);
    List<RecipeEntity> findByIdIn(Collection<Long> ids);
}
