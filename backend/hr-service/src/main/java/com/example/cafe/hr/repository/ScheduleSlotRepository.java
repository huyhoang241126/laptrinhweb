package com.example.cafe.hr.repository;

import com.example.cafe.hr.entity.ScheduleSlotEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public interface ScheduleSlotRepository extends JpaRepository<ScheduleSlotEntity, Long> {

    List<ScheduleSlotEntity> findByUserIdAndWorkDateAndStatusOrderByStartTimeAsc(
            Long userId, LocalDate workDate, String status);

    @Query("""
            SELECT s FROM ScheduleSlotEntity s
            WHERE s.userId = :userId
              AND s.workDate = :workDate
              AND s.status = 'SCHEDULED'
              AND s.startTime < :endTime
              AND :startTime < s.endTime
              AND (:excludeId IS NULL OR s.id <> :excludeId)
            """)
    List<ScheduleSlotEntity> findOverlapping(
            @Param("userId") Long userId,
            @Param("workDate") LocalDate workDate,
            @Param("startTime") LocalTime startTime,
            @Param("endTime") LocalTime endTime,
            @Param("excludeId") Long excludeId);

    @Query("""
            SELECT s FROM ScheduleSlotEntity s
            WHERE (:userId IS NULL OR s.userId = :userId)
              AND s.workDate >= :fromDate
              AND s.workDate <= :toDate
            ORDER BY s.workDate ASC, s.startTime ASC, s.id ASC
            """)
    List<ScheduleSlotEntity> findSchedule(
            @Param("userId") Long userId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);
}
