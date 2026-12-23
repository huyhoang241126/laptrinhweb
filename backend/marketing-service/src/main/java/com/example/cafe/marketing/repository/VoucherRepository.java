package com.example.cafe.marketing.repository;

import com.example.cafe.marketing.entity.VoucherEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface VoucherRepository extends JpaRepository<VoucherEntity, Long> {
    Optional<VoucherEntity> findByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCase(String code);

    List<VoucherEntity> findAllByOrderByIdDesc();

    @Query("SELECT v FROM VoucherEntity v WHERE v.active = true AND v.endAt >= :now " +
           "AND (v.ownerUserId IS NULL OR v.ownerUserId = :userId) ORDER BY v.endAt ASC")
    List<VoucherEntity> findAvailableForUser(@Param("userId") Long userId, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE VoucherEntity v SET v.usedCount = v.usedCount + 1, v.updatedAt = :now " +
           "WHERE v.id = :id AND (v.usageLimit IS NULL OR v.usedCount < v.usageLimit)")
    int incrementUsedCountIfAvailable(@Param("id") Long id, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE VoucherEntity v SET v.usedCount = CASE WHEN v.usedCount > 0 THEN v.usedCount - 1 ELSE 0 END, " +
           "v.updatedAt = :now WHERE v.id = :id")
    int decrementUsedCount(@Param("id") Long id, @Param("now") Instant now);
}
