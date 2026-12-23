package com.example.cafe.marketing.repository;

import com.example.cafe.marketing.entity.ReviewCaseEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewCaseRepository extends JpaRepository<ReviewCaseEntity, Long> {
    Page<ReviewCaseEntity> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);

    Page<ReviewCaseEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
