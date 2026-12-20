package com.example.cafe.order.repository;

import com.example.cafe.order.entity.OrderCodeSeqEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;

public interface OrderCodeSeqRepository extends JpaRepository<OrderCodeSeqEntity, LocalDate> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM OrderCodeSeqEntity s WHERE s.seqDate = :date")
    Optional<OrderCodeSeqEntity> findByDateForUpdate(@Param("date") LocalDate date);
}
