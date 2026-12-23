package com.example.cafe.hr.repository;

import com.example.cafe.hr.entity.StaffProfileEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StaffProfileRepository extends JpaRepository<StaffProfileEntity, Long> {
    List<StaffProfileEntity> findAllByOrderByUserIdAsc();
}
