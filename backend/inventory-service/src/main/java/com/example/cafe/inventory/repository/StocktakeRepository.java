package com.example.cafe.inventory.repository;

import com.example.cafe.inventory.entity.StocktakeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StocktakeRepository extends JpaRepository<StocktakeEntity, Long> {
    List<StocktakeEntity> findAllByOrderByCountedAtDescIdDesc();
}
