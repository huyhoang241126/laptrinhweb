package com.example.cafe.hr.repository;

import com.example.cafe.hr.entity.SwapRequestEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SwapRequestRepository extends JpaRepository<SwapRequestEntity, Long> {

    List<SwapRequestEntity> findAllByOrderByIdDesc();

    @Query("""
            SELECT r FROM SwapRequestEntity r
            WHERE r.fromUserId = :userId
               OR r.toUserId = :userId
               OR (r.toUserId IS NULL AND r.status = 'PENDING')
            ORDER BY r.id DESC
            """)
    List<SwapRequestEntity> findVisibleForUser(@Param("userId") Long userId);

    void deleteBySlotId(Long slotId);
}
