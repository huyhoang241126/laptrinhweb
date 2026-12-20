package com.example.cafe.store.repository;

import com.example.cafe.store.entity.DiningTable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DiningTableRepository extends JpaRepository<DiningTable, Long> {
    List<DiningTable> findByBranchIdOrderByIdAsc(Long branchId);
    Optional<DiningTable> findByQrToken(String qrToken);
    Optional<DiningTable> findFirstBySessionIdOrderByIdAsc(String sessionId);
    List<DiningTable> findByMergedIntoId(Long mergedIntoId);
    boolean existsByMergedIntoId(Long mergedIntoId);
}
