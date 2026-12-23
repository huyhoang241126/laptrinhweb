package com.example.cafe.inventory.repository;

import com.example.cafe.inventory.entity.StocktakeLineEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface StocktakeLineRepository extends JpaRepository<StocktakeLineEntity, Long> {
    List<StocktakeLineEntity> findByStocktakeIdOrderByIdAsc(Long stocktakeId);
    List<StocktakeLineEntity> findByStocktakeIdInOrderByIdAsc(Collection<Long> stocktakeIds);
}
