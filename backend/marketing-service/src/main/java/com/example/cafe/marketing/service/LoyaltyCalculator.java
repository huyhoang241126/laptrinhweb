package com.example.cafe.marketing.service;

import com.example.cafe.marketing.dto.MarketingDtos.CustomerSegment;
import com.example.cafe.marketing.dto.MarketingDtos.MarketingSettingsDto;
import com.example.cafe.marketing.dto.MarketingDtos.MemberTier;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Lớp nghiệp vụ thuần cho tính điểm, hạng thành viên và phân khúc CRM (H5.2, H8.3, H8.5, U8).
 */
@Component
public class LoyaltyCalculator {

    public MemberTier calculateTier(long spend12m, MarketingSettingsDto settings) {
        long safeSpend = Math.max(0L, spend12m);
        if (safeSpend >= settings.tierThresholds().DIAMOND()) {
            return MemberTier.DIAMOND;
        }
        if (safeSpend >= settings.tierThresholds().GOLD()) {
            return MemberTier.GOLD;
        }
        if (safeSpend >= settings.tierThresholds().SILVER()) {
            return MemberTier.SILVER;
        }
        return MemberTier.MEMBER;
    }

    public MemberTier nextTier(MemberTier tier) {
        return switch (tier) {
            case MEMBER -> MemberTier.SILVER;
            case SILVER -> MemberTier.GOLD;
            case GOLD -> MemberTier.DIAMOND;
            case DIAMOND -> null;
        };
    }

    public Long amountToNextTier(long spend12m, MemberTier tier, MarketingSettingsDto settings) {
        long safeSpend = Math.max(0L, spend12m);
        return switch (tier) {
            case MEMBER -> Math.max(0L, settings.tierThresholds().SILVER() - safeSpend);
            case SILVER -> Math.max(0L, settings.tierThresholds().GOLD() - safeSpend);
            case GOLD -> Math.max(0L, settings.tierThresholds().DIAMOND() - safeSpend);
            case DIAMOND -> null;
        };
    }

    public double multiplierFor(MemberTier tier, MarketingSettingsDto settings) {
        return switch (tier) {
            case MEMBER -> settings.tierMultipliers().MEMBER();
            case SILVER -> settings.tierMultipliers().SILVER();
            case GOLD -> settings.tierMultipliers().GOLD();
            case DIAMOND -> settings.tierMultipliers().DIAMOND();
        };
    }

    /**
     * H5.2: pointsToEarn = floor(floor(netAmount / pointsPerAmount) * multiplier).
     * Trong đó netAmount = max(0, subtotal - voucherDiscount - pointsDiscount).
     */
    public int calculatePointsToEarn(long netAmount, MemberTier tier, MarketingSettingsDto settings) {
        if (netAmount <= 0 || settings.pointsPerAmount() <= 0) {
            return 0;
        }
        long basePoints = netAmount / settings.pointsPerAmount();
        double multiplier = multiplierFor(tier, settings);
        return (int) Math.floor(basePoints * multiplier);
    }

    public long calculatePointsDiscount(int usePoints, MarketingSettingsDto settings) {
        if (usePoints <= 0) {
            return 0L;
        }
        return (long) usePoints * settings.pointValue();
    }

    /**
     * H5.2: điểm đổi tối đa không vượt quá số dư và không vượt quá 50% của (subtotal - voucherDiscount).
     */
    public int maxRedeemablePoints(long subtotalAfterVoucher, int availablePoints, MarketingSettingsDto settings) {
        if (subtotalAfterVoucher <= 0 || availablePoints <= 0 || settings.pointValue() <= 0) {
            return 0;
        }
        long maxDiscount = subtotalAfterVoucher / 2L;
        int maxByCap = (int) (maxDiscount / settings.pointValue());
        return Math.min(availablePoints, maxByCap);
    }

    /**
     * Số dư điểm không bao giờ âm (H8.3 / U8).
     */
    public int applyDelta(int currentBalance, int delta) {
        long next = (long) currentBalance + delta;
        if (next < 0) {
            return 0;
        }
        if (next > Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) next;
    }

    /**
     * H8.5: NEW (0-1 đơn COMPLETED), RETURNING (>= 2 đơn & đơn gần nhất <= inactiveDays),
     * INACTIVE (đơn gần nhất > inactiveDays).
     */
    public CustomerSegment classifySegment(int completedOrderCount, Instant lastOrderAt, int inactiveDays, Instant now) {
        if (lastOrderAt != null) {
            Instant cutoff = now.minus(Math.max(1, inactiveDays), ChronoUnit.DAYS);
            if (lastOrderAt.isBefore(cutoff)) {
                return CustomerSegment.INACTIVE;
            }
        }
        if (completedOrderCount >= 2) {
            return CustomerSegment.RETURNING;
        }
        return CustomerSegment.NEW;
    }
}
