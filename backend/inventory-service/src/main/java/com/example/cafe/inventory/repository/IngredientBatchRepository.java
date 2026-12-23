package com.example.cafe.inventory.repository;

import com.example.cafe.inventory.entity.IngredientBatchEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface IngredientBatchRepository extends JpaRepository<IngredientBatchEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT b FROM IngredientBatchEntity b
            WHERE b.ingredientId = :ingredientId AND b.quantityRemaining > 0
            ORDER BY CASE WHEN b.expiryDate IS NULL THEN 1 ELSE 0 END ASC, b.expiryDate ASC, b.id ASC
            """)
    List<IngredientBatchEntity> findAvailableByIngredientIdForUpdate(@Param("ingredientId") Long ingredientId);

    @Query("""
            SELECT b FROM IngredientBatchEntity b
            WHERE b.ingredientId = :ingredientId AND b.quantityRemaining > 0
            ORDER BY CASE WHEN b.expiryDate IS NULL THEN 1 ELSE 0 END ASC, b.expiryDate ASC, b.id ASC
            """)
    List<IngredientBatchEntity> findAvailableByIngredientId(@Param("ingredientId") Long ingredientId);

    @Query("""
            SELECT b.ingredientId, MIN(b.expiryDate)
            FROM IngredientBatchEntity b
            WHERE b.quantityRemaining > 0 AND b.expiryDate IS NOT NULL
            GROUP BY b.ingredientId
            """)
    List<Object[]> findNearestExpiryByIngredient();

    @Query("""
            SELECT MIN(b.expiryDate)
            FROM IngredientBatchEntity b
            WHERE b.ingredientId = :ingredientId AND b.quantityRemaining > 0 AND b.expiryDate IS NOT NULL
            """)
    LocalDate findNearestExpiryForIngredient(@Param("ingredientId") Long ingredientId);

    @Query("""
            SELECT b FROM IngredientBatchEntity b
            WHERE b.quantityRemaining > 0 AND b.expiryDate IS NOT NULL AND b.expiryDate <= :threshold
            ORDER BY b.expiryDate ASC, b.id ASC
            """)
    List<IngredientBatchEntity> findExpiringOnOrBefore(@Param("threshold") LocalDate threshold);
}
