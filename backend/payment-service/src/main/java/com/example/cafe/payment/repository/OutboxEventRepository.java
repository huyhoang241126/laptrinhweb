package com.example.cafe.payment.repository;

import com.example.cafe.payment.entity.OutboxEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface OutboxEventRepository extends JpaRepository<OutboxEventEntity, Long> {

    @Query(value = "SELECT * FROM outbox_event WHERE sent_at IS NULL ORDER BY id ASC LIMIT :limit FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    List<OutboxEventEntity> findPendingForUpdateSkipLocked(@Param("limit") int limit);

    @Modifying
    @Query("DELETE FROM OutboxEventEntity e WHERE e.sentAt IS NOT NULL AND e.sentAt < :cutoff")
    int deleteSentBefore(@Param("cutoff") Instant cutoff);
}
