package com.example.cafe.order.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.example.cafe.order.dto.CartDtos.OptionSelection;
import com.example.cafe.order.dto.OrderDtos.OrderChannel;
import com.example.cafe.order.service.PricingCalculator.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * U1: Kiểm thử PricingCalculator — ví dụ H5.2, đủ 11 lý do VoucherRejectReason,
 * quy tắc làm tròn xuống và giới hạn 50% điểm.
 */
class PricingCalculatorTest {

    private static final List<DeliveryTier> SEED_TIERS = List.of(
            new DeliveryTier(2.0, 15_000L),
            new DeliveryTier(4.0, 25_000L),
            new DeliveryTier(6.0, 35_000L)
    );

    // 2026-05-06T10:30:00+07:00 (Wednesday, weekday=3)
    private static final Instant WED_1030_VN = OffsetDateTime.parse("2026-05-06T10:30:00+07:00").toInstant();

    private static VoucherDefinition baseVoucher() {
        return new VoucherDefinition(
                "CAFE10",
                VoucherType.PERCENT,
                10,
                20_000L,
                true,
                OffsetDateTime.parse("2026-05-01T00:00:00+07:00").toInstant(),
                OffsetDateTime.parse("2026-05-31T23:59:59+07:00").toInstant(),
                50_000L,
                LocalTime.of(8, 0),
                LocalTime.of(20, 0),
                Set.of(1, 2, 3, 4, 5),
                Set.of(OrderChannel.QR_TABLE, OrderChannel.PICKUP, OrderChannel.DELIVERY),
                MemberTier.SILVER,
                100,
                10,
                2,
                null
        );
    }

    private static VoucherEvalContext baseCtx() {
        return new VoucherEvalContext(106_000L, WED_1030_VN, OrderChannel.DELIVERY, MemberTier.GOLD, 42L, 0);
    }

    @Test
    void h52ReferenceExampleCalculatesExactTotals() {
        // Cà phê sữa 29.000 + L 6.000 + yến mạch 10.000 + trân châu 8.000, x2,
        // giao 3.2km, voucher 10% max 20.000, 50 điểm, MEMBER (1.0x)
        var line = new LinePriceInput(29_000L, List.of(6_000L, 10_000L, 8_000L), 2);
        assertEquals(53_000L, PricingCalculator.unitPrice(line.basePrice(), line.extraPrices()));

        PriceBreakdown result = PricingCalculator.calculate(
                List.of(line),
                new VoucherRule(VoucherType.PERCENT, 10, 20_000L),
                50,
                100,
                3.2,
                6.0,
                SEED_TIERS,
                200_000L,
                1.0
        );

        assertEquals(106_000L, result.subtotal());
        assertEquals(10_600L, result.voucherDiscount());
        assertEquals(5_000L, result.pointsDiscount());
        assertEquals(25_000L, result.deliveryFee());
        assertEquals(115_400L, result.total());
        assertEquals(9L, result.pointsToEarn());
    }

    @Test
    void allElevenVoucherRejectReasonsCovered() {
        VoucherDefinition base = baseVoucher();
        VoucherEvalContext ctx = baseCtx();

        // Valid baseline
        VoucherValidationResult ok = PricingCalculator.validateVoucher(base, ctx);
        assertTrue(ok.valid());
        assertEquals(10_600L, ok.discount());
        assertNull(ok.reason());

        // 1. NOT_FOUND (null or wrong ownerUserId)
        assertEquals(VoucherRejectReason.NOT_FOUND, PricingCalculator.validateVoucher(null, ctx).reason());
        VoucherDefinition ownedByOther = new VoucherDefinition(
                base.code(), base.type(), base.value(), base.maxDiscount(), base.active(),
                base.startAt(), base.endAt(), base.minOrder(), base.timeWindowStart(), base.timeWindowEnd(),
                base.weekdays(), base.channels(), base.minTier(), base.usageLimit(), base.usedCount(),
                base.perUserLimit(), 999L);
        assertEquals(VoucherRejectReason.NOT_FOUND, PricingCalculator.validateVoucher(ownedByOther, ctx).reason());

        // 2. INACTIVE
        VoucherDefinition inactive = new VoucherDefinition(
                base.code(), base.type(), base.value(), base.maxDiscount(), false,
                base.startAt(), base.endAt(), base.minOrder(), base.timeWindowStart(), base.timeWindowEnd(),
                base.weekdays(), base.channels(), base.minTier(), base.usageLimit(), base.usedCount(),
                base.perUserLimit(), null);
        assertEquals(VoucherRejectReason.INACTIVE, PricingCalculator.validateVoucher(inactive, ctx).reason());

        // 3. NOT_STARTED
        VoucherEvalContext beforeStart = new VoucherEvalContext(
                106_000L, OffsetDateTime.parse("2026-04-30T23:59:59+07:00").toInstant(),
                OrderChannel.DELIVERY, MemberTier.GOLD, 42L, 0);
        assertEquals(VoucherRejectReason.NOT_STARTED, PricingCalculator.validateVoucher(base, beforeStart).reason());

        // 4. EXPIRED
        VoucherEvalContext afterEnd = new VoucherEvalContext(
                106_000L, OffsetDateTime.parse("2026-06-01T00:00:00+07:00").toInstant(),
                OrderChannel.DELIVERY, MemberTier.GOLD, 42L, 0);
        assertEquals(VoucherRejectReason.EXPIRED, PricingCalculator.validateVoucher(base, afterEnd).reason());

        // 5. MIN_ORDER
        VoucherEvalContext lowSubtotal = new VoucherEvalContext(
                49_999L, WED_1030_VN, OrderChannel.DELIVERY, MemberTier.GOLD, 42L, 0);
        assertEquals(VoucherRejectReason.MIN_ORDER, PricingCalculator.validateVoucher(base, lowSubtotal).reason());

        // 6. TIME_WINDOW
        VoucherEvalContext tooLate = new VoucherEvalContext(
                106_000L, OffsetDateTime.parse("2026-05-06T21:00:00+07:00").toInstant(),
                OrderChannel.DELIVERY, MemberTier.GOLD, 42L, 0);
        assertEquals(VoucherRejectReason.TIME_WINDOW, PricingCalculator.validateVoucher(base, tooLate).reason());

        // 7. WEEKDAY (2026-05-09 is Saturday, weekday=6)
        VoucherEvalContext saturday = new VoucherEvalContext(
                106_000L, OffsetDateTime.parse("2026-05-09T10:30:00+07:00").toInstant(),
                OrderChannel.DELIVERY, MemberTier.GOLD, 42L, 0);
        assertEquals(VoucherRejectReason.WEEKDAY, PricingCalculator.validateVoucher(base, saturday).reason());

        // 8. CHANNEL
        VoucherEvalContext wrongChannel = new VoucherEvalContext(
                106_000L, WED_1030_VN, OrderChannel.POS, MemberTier.GOLD, 42L, 0);
        assertEquals(VoucherRejectReason.CHANNEL, PricingCalculator.validateVoucher(base, wrongChannel).reason());

        // 9. TIER
        VoucherEvalContext lowTier = new VoucherEvalContext(
                106_000L, WED_1030_VN, OrderChannel.DELIVERY, MemberTier.MEMBER, 42L, 0);
        assertEquals(VoucherRejectReason.TIER, PricingCalculator.validateVoucher(base, lowTier).reason());

        // 10. USED_UP
        VoucherDefinition usedUp = new VoucherDefinition(
                base.code(), base.type(), base.value(), base.maxDiscount(), true,
                base.startAt(), base.endAt(), base.minOrder(), base.timeWindowStart(), base.timeWindowEnd(),
                base.weekdays(), base.channels(), base.minTier(), 100, 100,
                base.perUserLimit(), null);
        assertEquals(VoucherRejectReason.USED_UP, PricingCalculator.validateVoucher(usedUp, ctx).reason());

        // 11. USER_LIMIT
        VoucherEvalContext userLimitHit = new VoucherEvalContext(
                106_000L, WED_1030_VN, OrderChannel.DELIVERY, MemberTier.GOLD, 42L, 2);
        assertEquals(VoucherRejectReason.USER_LIMIT, PricingCalculator.validateVoucher(base, userLimitHit).reason());

        // Confirm enum has exact count of 11 reasons
        assertEquals(11, VoucherRejectReason.values().length);
    }

    @Test
    void roundingDownAndCapRulesForVoucherAndPoints() {
        // PERCENT floor: 33_333 * 15 / 100 = 4999.95 -> 4999
        assertEquals(4_999L, PricingCalculator.voucherDiscount(33_333L, new VoucherRule(VoucherType.PERCENT, 15, null)));
        // PERCENT capped by maxDiscount
        assertEquals(20_000L, PricingCalculator.voucherDiscount(300_000L, new VoucherRule(VoucherType.PERCENT, 10, 20_000L)));
        // FIXED capped by subtotal
        assertEquals(25_000L, PricingCalculator.voucherDiscount(25_000L, new VoucherRule(VoucherType.FIXED, 50_000L, null)));

        // Points cap: 50% of 99_999 = floor(49_999.5) = 49_999 -> 499 points (49_900) ok, 500 points (50_000) rejected
        assertEquals(49_900L, PricingCalculator.pointsDiscount(499, 1000, 99_999L, 100L));
        ApiException capEx = assertThrows(ApiException.class, () ->
                PricingCalculator.pointsDiscount(500, 1000, 99_999L, 100L));
        assertEquals(ErrorCode.POINTS_INSUFFICIENT, capEx.getCode());
        assertEquals(422, capEx.getStatus());

        // Points balance check
        ApiException balEx = assertThrows(ApiException.class, () ->
                PricingCalculator.pointsDiscount(101, 100, 100_000L, 100L));
        assertEquals(ErrorCode.POINTS_INSUFFICIENT, balEx.getCode());

        // pointsToEarn floor with multiplier: floor(95_000 / 10_000) = 9; floor(9 * 1.25) = 11
        assertEquals(11L, PricingCalculator.pointsToEarn(100_000L, 5_000L, 0L, 10_000L, 1.25));
    }

    @Test
    void freeShippingAppliesWhenAfterVoucherMeetsThreshold() {
        var line = new LinePriceInput(100_000L, List.of(), 2);
        PriceBreakdown result = PricingCalculator.calculate(
                List.of(line), null, 0, 0, 5.5, 6.0, SEED_TIERS, 200_000L, 1.0);
        assertEquals(0L, result.deliveryFee());
        assertEquals(200_000L, result.total());
    }

    @Test
    void deliveryOutOfRangeThrows422() {
        var line = new LinePriceInput(50_000L, List.of(), 1);
        ApiException ex = assertThrows(ApiException.class, () -> PricingCalculator.calculate(
                List.of(line), null, 0, 0, 6.1, 6.0, SEED_TIERS, 200_000L, 1.0));
        assertEquals(ErrorCode.OUT_OF_DELIVERY_RANGE, ex.getCode());
        assertEquals(422, ex.getStatus());
    }

    @Test
    void cartItemKeyIsOrderIndependentForSelections() {
        var selA = CartService.normalizeSelections(List.of(
                new OptionSelection(2L, List.of(20L, 10L)),
                new OptionSelection(1L, List.of(5L))
        ));
        var selB = CartService.normalizeSelections(List.of(
                new OptionSelection(1L, List.of(5L)),
                new OptionSelection(2L, List.of(10L, 20L))
        ));
        assertEquals(
                CartService.computeItemKey(99L, selA, "ít đá"),
                CartService.computeItemKey(99L, selB, "ít đá")
        );
    }

    @Test
    void haversineKmRoundsUpToOneDecimal() {
        // Same point = 0.0 km
        assertEquals(0.0, PricingCalculator.haversineKm(10.7769, 106.7009, 10.7769, 106.7009));
        // Approx ~1.1 km in HCMC
        double km = PricingCalculator.haversineKm(10.7769, 106.7009, 10.7869, 106.7009);
        assertTrue(km >= 1.1 && km <= 1.2, "Expected ~1.2 km, got " + km);
    }
}
