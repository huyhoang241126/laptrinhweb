package com.example.cafe.marketing.repository;

import com.example.cafe.marketing.entity.LoyaltyOrderEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface LoyaltyOrderRepository extends JpaRepository<LoyaltyOrderEntity, Long> {

    @Query("SELECT COALESCE(SUM(o.totalAmount), 0) FROM LoyaltyOrderEntity o " +
           "WHERE o.userId = :userId AND o.status = 'COMPLETED' AND o.completedAt >= :since")
    long sumCompletedSpendSince(@Param("userId") Long userId, @Param("since") Instant since);

    @Query("SELECT COALESCE(SUM(o.totalAmount), 0) FROM LoyaltyOrderEntity o " +
           "WHERE o.userId = :userId AND o.status = 'COMPLETED'")
    long sumAllCompletedSpend(@Param("userId") Long userId);

    @Query("SELECT COUNT(o) FROM LoyaltyOrderEntity o WHERE o.userId = :userId AND o.status = 'COMPLETED'")
    int countCompletedOrders(@Param("userId") Long userId);

    @Query("SELECT MAX(o.completedAt) FROM LoyaltyOrderEntity o WHERE o.userId = :userId AND o.status = 'COMPLETED'")
    Optional<Instant> findLastCompletedAt(@Param("userId") Long userId);
}
