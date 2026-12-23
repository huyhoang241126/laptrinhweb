package com.example.cafe.marketing.repository;

import com.example.cafe.marketing.entity.RewardEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RewardRepository extends JpaRepository<RewardEntity, Long> {
    List<RewardEntity> findByActiveTrueOrderByPointsCostAscIdAsc();

    List<RewardEntity> findAllByOrderByIdAsc();
}
