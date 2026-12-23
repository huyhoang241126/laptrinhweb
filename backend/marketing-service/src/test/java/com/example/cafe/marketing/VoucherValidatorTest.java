package com.example.cafe.marketing;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.error.VoucherRejectReason;
import com.cafe.common.util.TimeUtil;
import com.example.cafe.marketing.dto.MarketingDtos.*;
import com.example.cafe.marketing.entity.LoyaltyAccountEntity;
import com.example.cafe.marketing.entity.VoucherEntity;
import com.example.cafe.marketing.repository.*;
import com.example.cafe.marketing.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VoucherValidatorTest {

    private final VoucherValidator validator = new VoucherValidator();

    // Monday 2026-12-21 10:30 +07:00 (ISO weekday = 1)
    private final Instant monday1030Vn = ZonedDateTime.of(2026, 12, 21, 10, 30, 0, 0, TimeUtil.VN_ZONE).toInstant();

    @Mock private VoucherRepository voucherRepo;
    @Mock private VoucherRedemptionRepository redemptionRepo;
    @Mock private PromotionReservationRepository reservationRepo;
    @Mock private LoyaltyAccountRepository accountRepo;
    @Mock private PointsLedgerRepository ledgerRepo;
    @Mock private LoyaltyService loyaltyService;
    @Mock private SettingsService settingsService;

    private VoucherValidator.VoucherCandidate validVoucher() {
        return new VoucherValidator.VoucherCandidate(
                1L, "MOC10", "Giảm 10% tối đa 20k", "PERCENT", 10L, 20_000L, 50_000L,
                monday1030Vn.minusSeconds(3600),
                monday1030Vn.plusSeconds(3600),
                "08:00", "17:00",
                List.of(1, 2, 3, 4, 5),
                List.of("QR_TABLE", "PICKUP", "DELIVERY"),
                MemberTier.SILVER,
                100, 2, 10,
                null, true
        );
    }

    private VoucherValidator.ValidationContext validCtx() {
        return new VoucherValidator.ValidationContext(
                106_000L, "DELIVERY", 42L, MemberTier.SILVER, 0, monday1030Vn
        );
    }

    @Test
    void validPercentAndFixedDiscounts() {
        VoucherValidationDto res = validator.validate(validVoucher(), validCtx());
        assertThat(res.valid()).isTrue();
        assertThat(res.reason()).isNull();
        // H5.2 example: 10% of 106_000 = 10_600 (< 20_000 cap)
        assertThat(res.discount()).isEqualTo(10_600L);

        // Capped at maxDiscount 20_000 for subtotal 300_000
        VoucherValidationDto capped = validator.validate(validVoucher(),
                new VoucherValidator.ValidationContext(300_000L, "DELIVERY", 42L, MemberTier.GOLD, 0, monday1030Vn));
        assertThat(capped.valid()).isTrue();
        assertThat(capped.discount()).isEqualTo(20_000L);

        // FIXED voucher capped at subtotal
        VoucherValidator.VoucherCandidate fixed = new VoucherValidator.VoucherCandidate(
                2L, "FIX50K", "Giảm 50k", "FIXED", 50_000L, null, 0L,
                monday1030Vn.minusSeconds(3600), monday1030Vn.plusSeconds(3600),
                null, null, null, null, null, null, null, 0, null, true
        );
        VoucherValidationDto fixedRes = validator.validate(fixed,
                new VoucherValidator.ValidationContext(35_000L, "POS", 42L, MemberTier.MEMBER, 0, monday1030Vn));
        assertThat(fixedRes.valid()).isTrue();
        assertThat(fixedRes.discount()).isEqualTo(35_000L);
    }

    @Test
    void allElevenRejectReasonsInExactH52Order() {
        // 1. NOT_FOUND (null voucher)
        assertThat(validator.validate(null, validCtx()).reason()).isEqualTo(VoucherRejectReason.NOT_FOUND);

        // 2. INACTIVE (even if also expired and below minOrder -> INACTIVE must win)
        VoucherValidator.VoucherCandidate inactive = new VoucherValidator.VoucherCandidate(
                1L, "X", "X", "FIXED", 10_000L, null, 500_000L,
                monday1030Vn.plusSeconds(3600), monday1030Vn.minusSeconds(3600),
                null, null, null, null, null, 1, 1, 1, null, false);
        assertThat(validator.validate(inactive, validCtx()).reason()).isEqualTo(VoucherRejectReason.INACTIVE);

        // 3. NOT_STARTED (even if below minOrder -> NOT_STARTED wins)
        VoucherValidator.VoucherCandidate notStarted = new VoucherValidator.VoucherCandidate(
                1L, "X", "X", "FIXED", 10_000L, null, 500_000L,
                monday1030Vn.plusSeconds(60), monday1030Vn.plusSeconds(3600),
                null, null, null, null, null, null, null, 0, null, true);
        assertThat(validator.validate(notStarted, validCtx()).reason()).isEqualTo(VoucherRejectReason.NOT_STARTED);

        // 4. EXPIRED (even if below minOrder -> EXPIRED wins)
        VoucherValidator.VoucherCandidate expired = new VoucherValidator.VoucherCandidate(
                1L, "X", "X", "FIXED", 10_000L, null, 500_000L,
                monday1030Vn.minusSeconds(7200), monday1030Vn.minusSeconds(60),
                null, null, null, null, null, null, null, 0, null, true);
        assertThat(validator.validate(expired, validCtx()).reason()).isEqualTo(VoucherRejectReason.EXPIRED);

        // 5. MIN_ORDER (even if outside timeWindow -> MIN_ORDER wins)
        VoucherValidator.VoucherCandidate minOrder = new VoucherValidator.VoucherCandidate(
                1L, "X", "X", "FIXED", 10_000L, null, 200_000L,
                monday1030Vn.minusSeconds(3600), monday1030Vn.plusSeconds(3600),
                "14:00", "16:00", List.of(7), List.of("POS"), MemberTier.DIAMOND, 1, 1, 1, null, true);
        assertThat(validator.validate(minOrder, validCtx()).reason()).isEqualTo(VoucherRejectReason.MIN_ORDER);

        // 6. TIME_WINDOW (even if wrong weekday -> TIME_WINDOW wins)
        VoucherValidator.VoucherCandidate timeWindow = new VoucherValidator.VoucherCandidate(
                1L, "X", "X", "FIXED", 10_000L, null, 50_000L,
                monday1030Vn.minusSeconds(3600), monday1030Vn.plusSeconds(3600),
                "14:00", "16:00", List.of(7), List.of("POS"), MemberTier.DIAMOND, 1, 1, 1, null, true);
        assertThat(validator.validate(timeWindow, validCtx()).reason()).isEqualTo(VoucherRejectReason.TIME_WINDOW);

        // 7. WEEKDAY (even if wrong channel -> WEEKDAY wins)
        VoucherValidator.VoucherCandidate weekday = new VoucherValidator.VoucherCandidate(
                1L, "X", "X", "FIXED", 10_000L, null, 50_000L,
                monday1030Vn.minusSeconds(3600), monday1030Vn.plusSeconds(3600),
                "08:00", "17:00", List.of(6, 7), List.of("POS"), MemberTier.DIAMOND, 1, 1, 1, null, true);
        assertThat(validator.validate(weekday, validCtx()).reason()).isEqualTo(VoucherRejectReason.WEEKDAY);

        // 8. CHANNEL (even if tier too low -> CHANNEL wins)
        VoucherValidator.VoucherCandidate channel = new VoucherValidator.VoucherCandidate(
                1L, "X", "X", "FIXED", 10_000L, null, 50_000L,
                monday1030Vn.minusSeconds(3600), monday1030Vn.plusSeconds(3600),
                "08:00", "17:00", List.of(1), List.of("POS"), MemberTier.DIAMOND, 1, 1, 1, null, true);
        assertThat(validator.validate(channel, validCtx()).reason()).isEqualTo(VoucherRejectReason.CHANNEL);

        // 9. TIER (even if used up -> TIER wins)
        VoucherValidator.VoucherCandidate tier = new VoucherValidator.VoucherCandidate(
                1L, "X", "X", "FIXED", 10_000L, null, 50_000L,
                monday1030Vn.minusSeconds(3600), monday1030Vn.plusSeconds(3600),
                "08:00", "17:00", List.of(1), List.of("DELIVERY"), MemberTier.GOLD, 1, 1, 1, null, true);
        assertThat(validator.validate(tier, validCtx()).reason()).isEqualTo(VoucherRejectReason.TIER);

        // 10. USED_UP (even if userLimit reached -> USED_UP wins)
        VoucherValidator.VoucherCandidate usedUp = new VoucherValidator.VoucherCandidate(
                1L, "X", "X", "FIXED", 10_000L, null, 50_000L,
                monday1030Vn.minusSeconds(3600), monday1030Vn.plusSeconds(3600),
                "08:00", "17:00", List.of(1), List.of("DELIVERY"), MemberTier.SILVER, 10, 1, 10, null, true);
        VoucherValidator.ValidationContext ctxUsedByUser = new VoucherValidator.ValidationContext(
                106_000L, "DELIVERY", 42L, MemberTier.SILVER, 1, monday1030Vn);
        assertThat(validator.validate(usedUp, ctxUsedByUser).reason()).isEqualTo(VoucherRejectReason.USED_UP);

        // 11. USER_LIMIT
        VoucherValidator.VoucherCandidate userLimit = new VoucherValidator.VoucherCandidate(
                1L, "X", "X", "FIXED", 10_000L, null, 50_000L,
                monday1030Vn.minusSeconds(3600), monday1030Vn.plusSeconds(3600),
                "08:00", "17:00", List.of(1), List.of("DELIVERY"), MemberTier.SILVER, 10, 1, 5, null, true);
        assertThat(validator.validate(userLimit, ctxUsedByUser).reason()).isEqualTo(VoucherRejectReason.USER_LIMIT);
    }

    @Test
    void personalVoucherOnlyUsableByOwner() {
        VoucherValidator.VoucherCandidate personal = new VoucherValidator.VoucherCandidate(
                9L, "RW-MINE", "Voucher riêng", "FIXED", 15_000L, null, 40_000L,
                monday1030Vn.minusSeconds(3600), monday1030Vn.plusSeconds(3600),
                null, null, null, null, null, 1, 1, 0, 42L, true
        );

        // Owner 42 succeeds
        assertThat(validator.validate(personal, validCtx()).valid()).isTrue();
        // Another user 99 gets NOT_FOUND
        VoucherValidator.ValidationContext otherUser = new VoucherValidator.ValidationContext(
                106_000L, "DELIVERY", 99L, MemberTier.DIAMOND, 0, monday1030Vn);
        assertThat(validator.validate(personal, otherUser).reason()).isEqualTo(VoucherRejectReason.NOT_FOUND);
        // Anonymous user gets NOT_FOUND
        VoucherValidator.ValidationContext anon = new VoucherValidator.ValidationContext(
                106_000L, "DELIVERY", null, MemberTier.MEMBER, 0, monday1030Vn);
        assertThat(validator.validate(personal, anon).reason()).isEqualTo(VoucherRejectReason.NOT_FOUND);
    }

    @Test
    void reserveFailsWithUsedUpWhenAtomicUpdateReturnsZeroRows() {
        Clock fixedClock = Clock.fixed(monday1030Vn, TimeUtil.VN_ZONE);
        VoucherService voucherService = new VoucherService(
                voucherRepo, redemptionRepo, accountRepo, validator, new ObjectMapper(), fixedClock);
        PromotionService promotionService = new PromotionService(
                voucherRepo, redemptionRepo, reservationRepo, accountRepo, ledgerRepo,
                voucherService, loyaltyService, settingsService, validator, new LoyaltyCalculator(), fixedClock);

        VoucherEntity entity = new VoucherEntity();
        entity.setId(5L);
        entity.setCode("LIMITED");
        entity.setName("Limited voucher");
        entity.setType("FIXED");
        entity.setVoucherValue(10_000L);
        entity.setMinOrder(0L);
        entity.setStartAt(monday1030Vn.minusSeconds(3600));
        entity.setEndAt(monday1030Vn.plusSeconds(3600));
        entity.setUsageLimit(10);
        entity.setUsedCount(9);
        entity.setActive(true);

        LoyaltyAccountEntity acc = new LoyaltyAccountEntity();
        acc.setUserId(42L);
        acc.setPoints(100);
        acc.setTier(MemberTier.MEMBER);

        when(settingsService.getSettings()).thenReturn(MarketingSettingsDto.defaults());
        when(loyaltyService.getOrCreateAccountForUpdate(42L)).thenReturn(acc);
        when(voucherRepo.findByCodeIgnoreCase("LIMITED")).thenReturn(Optional.of(entity));
        when(redemptionRepo.countActiveByVoucherAndUser(5L, 42L)).thenReturn(0);
        // Simulate race condition: atomic UPDATE returns 0 rows updated
        when(voucherRepo.incrementUsedCountIfAvailable(eq(5L), any())).thenReturn(0);

        assertThatThrownBy(() -> promotionService.reserve(
                new PromotionReserveRequest(42L, 100_000L, "DELIVERY", "LIMITED", 0)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getCode()).isEqualTo(ErrorCode.VOUCHER_INVALID);
                    assertThat(api.getStatus()).isEqualTo(422);
                    assertThat(api.getDetails()).containsEntry("reason", VoucherRejectReason.USED_UP.name());
                });
    }
}
