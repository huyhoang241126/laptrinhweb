package com.example.cafe.marketing.repository;

import com.example.cafe.marketing.entity.ReviewPhotoEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ReviewPhotoRepository extends JpaRepository<ReviewPhotoEntity, Long> {
    List<ReviewPhotoEntity> findByReviewIdOrderBySortOrderAscIdAsc(Long reviewId);

    List<ReviewPhotoEntity> findByReviewIdInOrderByReviewIdAscSortOrderAscIdAsc(Collection<Long> reviewIds);
}
