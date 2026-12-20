package com.example.cafe.payment.repository;

import com.example.cafe.payment.entity.InvoiceSeqEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;

public interface InvoiceSeqRepository extends JpaRepository<InvoiceSeqEntity, LocalDate> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM InvoiceSeqEntity s WHERE s.seqDate = :date")
    Optional<InvoiceSeqEntity> findByDateForUpdate(@Param("date") LocalDate date);
}
