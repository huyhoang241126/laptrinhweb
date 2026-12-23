package com.example.cafe.hr.repository;

import com.example.cafe.hr.entity.PayrollLineEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PayrollLineRepository extends JpaRepository<PayrollLineEntity, Long> {

    Optional<PayrollLineEntity> findByUserIdAndMonth(Long userId, String month);

    List<PayrollLineEntity> findByMonthOrderByUserIdAsc(String month);
}
