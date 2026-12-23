package com.example.cafe.hr.repository;

import com.example.cafe.hr.entity.AttendanceEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AttendanceRepository extends JpaRepository<AttendanceEntity, Long> {

    Optional<AttendanceEntity> findFirstByUserIdAndCheckOutIsNullOrderByCheckInDesc(Long userId);

    @Query("""
            SELECT a FROM AttendanceEntity a
            WHERE (:userId IS NULL OR a.userId = :userId)
              AND a.workDate >= :fromDate
              AND a.workDate <= :toDate
            ORDER BY a.checkIn DESC, a.id DESC
            """)
    List<AttendanceEntity> findByFilters(
            @Param("userId") Long userId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    @Query("""
            SELECT a FROM AttendanceEntity a
            WHERE a.userId = :userId
              AND a.checkOut IS NOT NULL
              AND a.checkIn < :monthEnd
              AND a.checkOut > :monthStart
            ORDER BY a.checkIn ASC
            """)
    List<AttendanceEntity> findCompletedOverlappingRange(
            @Param("userId") Long userId,
            @Param("monthStart") Instant monthStart,
            @Param("monthEnd") Instant monthEnd);
}
