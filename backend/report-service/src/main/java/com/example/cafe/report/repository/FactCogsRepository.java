package com.example.cafe.report.repository;

import com.example.cafe.report.entity.FactCogsEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface FactCogsRepository extends JpaRepository<FactCogsEntity, Long> {

    List<FactCogsEntity> findByOrderIdIn(Collection<Long> orderIds);
}
