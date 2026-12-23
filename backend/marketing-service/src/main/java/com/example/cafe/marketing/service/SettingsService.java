package com.example.cafe.marketing.service;

import com.example.cafe.marketing.dto.MarketingDtos.MarketingSettingsDto;
import com.example.cafe.marketing.dto.MarketingDtos.TierMultipliersDto;
import com.example.cafe.marketing.dto.MarketingDtos.TierThresholdsDto;
import com.example.cafe.marketing.entity.MarketingSettingsEntity;
import com.example.cafe.marketing.repository.MarketingSettingsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
public class SettingsService {
    private static final Long SINGLETON_ID = 1L;

    private final MarketingSettingsRepository repo;
    private final Clock clock;

    public SettingsService(MarketingSettingsRepository repo, Clock clock) {
        this.repo = repo;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MarketingSettingsDto getSettings() {
        return repo.findById(SINGLETON_ID)
                .map(this::toDto)
                .orElseGet(MarketingSettingsDto::defaults);
    }

    @Transactional
    public MarketingSettingsDto updateSettings(MarketingSettingsDto input) {
        MarketingSettingsEntity entity = repo.findById(SINGLETON_ID).orElseGet(() -> {
            MarketingSettingsEntity e = new MarketingSettingsEntity();
            e.setId(SINGLETON_ID);
            return e;
        });
        entity.setPointsPerAmount(input.pointsPerAmount());
        entity.setPointValue(input.pointValue());
        entity.setSilverThreshold(input.tierThresholds().SILVER());
        entity.setGoldThreshold(input.tierThresholds().GOLD());
        entity.setDiamondThreshold(input.tierThresholds().DIAMOND());
        entity.setMemberMultiplier(input.tierMultipliers().MEMBER());
        entity.setSilverMultiplier(input.tierMultipliers().SILVER());
        entity.setGoldMultiplier(input.tierMultipliers().GOLD());
        entity.setDiamondMultiplier(input.tierMultipliers().DIAMOND());
        entity.setInactiveDays(input.inactiveDays());
        entity.setUpdatedAt(clock.instant());
        return toDto(repo.save(entity));
    }

    private MarketingSettingsDto toDto(MarketingSettingsEntity e) {
        return new MarketingSettingsDto(
                e.getPointsPerAmount(),
                e.getPointValue(),
                new TierThresholdsDto(e.getSilverThreshold(), e.getGoldThreshold(), e.getDiamondThreshold()),
                new TierMultipliersDto(
                        e.getMemberMultiplier(),
                        e.getSilverMultiplier(),
                        e.getGoldMultiplier(),
                        e.getDiamondMultiplier()
                ),
                e.getInactiveDays()
        );
    }
}
