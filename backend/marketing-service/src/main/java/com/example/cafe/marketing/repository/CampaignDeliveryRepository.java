package com.example.cafe.marketing.repository;

import com.example.cafe.marketing.entity.CampaignDeliveryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CampaignDeliveryRepository extends JpaRepository<CampaignDeliveryEntity, Long> {
    List<CampaignDeliveryEntity> findByCampaignIdOrderByIdAsc(Long campaignId);
}
