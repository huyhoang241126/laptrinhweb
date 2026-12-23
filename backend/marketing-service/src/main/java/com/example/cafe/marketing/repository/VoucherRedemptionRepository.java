package com.example.cafe.marketing.repository;

import com.example.cafe.marketing.entity.VoucherRedemptionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface VoucherRedemptionRepository extends JpaRepository<VoucherRedemptionEntity, Long> {

    @Query("SELECT COUNT(r) FROM VoucherRedemptionEntity r " +
           "WHERE r.voucherId = :voucherId AND r.userId = :userId AND r.status IN ('RESERVED', 'COMMITTED')")
    int countActiveByVoucherAndUser(@Param("voucherId") Long voucherId, @Param("userId") Long userId);

    Optional<VoucherRedemptionEntity> findByReservationId(String reservationId);
}
