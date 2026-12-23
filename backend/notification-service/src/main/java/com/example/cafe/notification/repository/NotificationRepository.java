package com.example.cafe.notification.repository;

import com.example.cafe.notification.document.NotificationDocument;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface NotificationRepository extends MongoRepository<NotificationDocument, Long> {
    Page<NotificationDocument> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);
    Page<NotificationDocument> findByUserIdAndReadFalseOrderByCreatedAtDesc(Long userId, Pageable pageable);
    long countByUserIdAndReadFalse(Long userId);
}
