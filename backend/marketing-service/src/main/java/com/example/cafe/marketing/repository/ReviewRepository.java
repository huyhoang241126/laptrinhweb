package com.example.cafe.marketing.repository;

import com.example.cafe.marketing.entity.ReviewEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReviewRepository extends JpaRepository<ReviewEntity, Long> {
    boolean existsByOrderId(Long orderId);

    Page<ReviewEntity> findByHiddenFalseOrderByCreatedAtDesc(Pageable pageable);

    Page<ReviewEntity> findByProductIdAndHiddenFalseOrderByCreatedAtDesc(Long productId, Pageable pageable);

    Page<ReviewEntity> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    @Query("SELECT r FROM ReviewEntity r " +
           "WHERE (:rating IS NULL OR r.rating = :rating) " +
           "AND (:hidden IS NULL OR r.hidden = :hidden) " +
           "ORDER BY r.createdAt DESC")
    Page<ReviewEntity> searchAdmin(@Param("rating") Integer rating,
                                   @Param("hidden") Boolean hidden,
                                   Pageable pageable);
}
