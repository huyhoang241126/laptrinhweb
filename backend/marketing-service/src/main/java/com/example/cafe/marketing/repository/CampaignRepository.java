package com.example.cafe.marketing.repository;

import com.example.cafe.marketing.entity.CampaignEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface CampaignRepository extends JpaRepository<CampaignEntity, Long> {
    List<CampaignEntity> findAllByOrderByIdDesc();

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE CampaignEntity c SET c.status = 'SENT', c.sentAt = :now, c.sentCount = :cnt, c.updatedAt = :now " +
           "WHERE c.id = :id AND c.status = 'DRAFT'")
    int markSentIfDraft(@Param("id") Long id, @Param("now") Instant now, @Param("cnt") int cnt);
}
