package com.example.cafe.marketing.repository;

import com.example.cafe.marketing.entity.LoyaltyAccountEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface LoyaltyAccountRepository extends JpaRepository<LoyaltyAccountEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM LoyaltyAccountEntity a WHERE a.userId = :userId")
    Optional<LoyaltyAccountEntity> findByIdForUpdate(@Param("userId") Long userId);
}
