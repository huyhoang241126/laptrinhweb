package com.example.cafe.marketing.repository;

import com.example.cafe.marketing.entity.PointsLedgerEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PointsLedgerRepository extends JpaRepository<PointsLedgerEntity, Long> {
    Page<PointsLedgerEntity> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    boolean existsByReasonAndRefId(String reason, String refId);

    Optional<PointsLedgerEntity> findByReasonAndRefId(String reason, String refId);
}
