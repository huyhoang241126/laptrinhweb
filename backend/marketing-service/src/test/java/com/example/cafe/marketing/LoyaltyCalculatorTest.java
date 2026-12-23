package com.example.cafe.marketing;

import com.example.cafe.marketing.dto.MarketingDtos.CustomerSegment;
import com.example.cafe.marketing.dto.MarketingDtos.MarketingSettingsDto;
import com.example.cafe.marketing.dto.MarketingDtos.MemberTier;
import com.example.cafe.marketing.service.LoyaltyCalculator;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

class LoyaltyCalculatorTest {

    private final LoyaltyCalculator calculator = new LoyaltyCalculator();
    private final MarketingSettingsDto settings = MarketingSettingsDto.defaults();

    @Test
    void tierThresholdsAndNextTier() {
        assertThat(calculator.calculateTier(0, settings)).isEqualTo(MemberTier.MEMBER);
        assertThat(calculator.calculateTier(1_999_999, settings)).isEqualTo(MemberTier.MEMBER);
        assertThat(calculator.calculateTier(2_000_000, settings)).isEqualTo(MemberTier.SILVER);
        assertThat(calculator.calculateTier(4_999_999, settings)).isEqualTo(MemberTier.SILVER);
        assertThat(calculator.calculateTier(5_000_000, settings)).isEqualTo(MemberTier.GOLD);
        assertThat(calculator.calculateTier(9_999_999, settings)).isEqualTo(MemberTier.GOLD);
        assertThat(calculator.calculateTier(10_000_000, settings)).isEqualTo(MemberTier.DIAMOND);
        assertThat(calculator.calculateTier(25_000_000, settings)).isEqualTo(MemberTier.DIAMOND);

        assertThat(calculator.nextTier(MemberTier.MEMBER)).isEqualTo(MemberTier.SILVER);
        assertThat(calculator.nextTier(MemberTier.SILVER)).isEqualTo(MemberTier.GOLD);
        assertThat(calculator.nextTier(MemberTier.GOLD)).isEqualTo(MemberTier.DIAMOND);
        assertThat(calculator.nextTier(MemberTier.DIAMOND)).isNull();

        assertThat(calculator.amountToNextTier(1_500_000, MemberTier.MEMBER, settings)).isEqualTo(500_000L);
        assertThat(calculator.amountToNextTier(2_000_000, MemberTier.SILVER, settings)).isEqualTo(3_000_000L);
        assertThat(calculator.amountToNextTier(8_000_000, MemberTier.GOLD, settings)).isEqualTo(2_000_000L);
        assertThat(calculator.amountToNextTier(12_000_000, MemberTier.DIAMOND, settings)).isNull();
    }

    @Test
    void earnPointsWithTierMultipliers() {
        // H5.2 worked example: netAmount = 106_000 - 10_600 - 5_000 = 90_400 -> floor(90_400/10_000) = 9
        assertThat(calculator.calculatePointsToEarn(90_400, MemberTier.MEMBER, settings)).isEqualTo(9);
        // 100_000 -> base 10 -> 1.0 / 1.1 / 1.2 / 1.5
        assertThat(calculator.calculatePointsToEarn(100_000, MemberTier.MEMBER, settings)).isEqualTo(10);
        assertThat(calculator.calculatePointsToEarn(100_000, MemberTier.SILVER, settings)).isEqualTo(11);
        assertThat(calculator.calculatePointsToEarn(100_000, MemberTier.GOLD, settings)).isEqualTo(12);
        assertThat(calculator.calculatePointsToEarn(100_000, MemberTier.DIAMOND, settings)).isEqualTo(15);

        // Floor behavior: 95_000 -> base 9; 9 * 1.1 = 9.9 -> floor = 9; 9 * 1.5 = 13.5 -> floor = 13
        assertThat(calculator.calculatePointsToEarn(95_000, MemberTier.SILVER, settings)).isEqualTo(9);
        assertThat(calculator.calculatePointsToEarn(95_000, MemberTier.DIAMOND, settings)).isEqualTo(13);

        // Zero or negative netAmount yields 0
        assertThat(calculator.calculatePointsToEarn(0, MemberTier.DIAMOND, settings)).isZero();
        assertThat(calculator.calculatePointsToEarn(-50_000, MemberTier.DIAMOND, settings)).isZero();
    }

    @Test
    void balanceNeverGoesNegative() {
        assertThat(calculator.applyDelta(100, 25)).isEqualTo(125);
        assertThat(calculator.applyDelta(100, -40)).isEqualTo(60);
        assertThat(calculator.applyDelta(100, -100)).isZero();
        assertThat(calculator.applyDelta(30, -100)).isZero();
        assertThat(calculator.applyDelta(0, -1)).isZero();
    }

    @Test
    void maxRedeemablePointsRespectsBalanceAndFiftyPercentCap() {
        // subtotalAfterVoucher = 95_400 -> 50% = 47_700 -> at 100 VND/pt = 477 pts max
        assertThat(calculator.maxRedeemablePoints(95_400, 1000, settings)).isEqualTo(477);
        assertThat(calculator.maxRedeemablePoints(95_400, 200, settings)).isEqualTo(200);
        assertThat(calculator.calculatePointsDiscount(50, settings)).isEqualTo(5_000L);
    }

    @Test
    void crmSegmentClassification() {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        assertThat(calculator.classifySegment(0, null, 30, now)).isEqualTo(CustomerSegment.NEW);
        assertThat(calculator.classifySegment(1, now.minus(5, ChronoUnit.DAYS), 30, now))
                .isEqualTo(CustomerSegment.NEW);
        assertThat(calculator.classifySegment(2, now.minus(10, ChronoUnit.DAYS), 30, now))
                .isEqualTo(CustomerSegment.RETURNING);
        assertThat(calculator.classifySegment(5, now.minus(31, ChronoUnit.DAYS), 30, now))
                .isEqualTo(CustomerSegment.INACTIVE);
    }
}
