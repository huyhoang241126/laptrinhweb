package com.example.cafe.marketing.repository;

import com.example.cafe.marketing.entity.PromotionReservationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PromotionReservationRepository extends JpaRepository<PromotionReservationEntity, String> {
    List<PromotionReservationEntity> findByStatusAndExpiresAtBefore(String status, Instant cutoff);

    Optional<PromotionReservationEntity> findByOrderId(Long orderId);
}
