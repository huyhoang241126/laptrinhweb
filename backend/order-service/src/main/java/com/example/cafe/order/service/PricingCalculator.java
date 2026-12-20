package com.example.cafe.order.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.example.cafe.order.dto.OrderDtos.OrderChannel;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Công thức tính tiền H5.2 (server luôn tự tính).
 */
public final class PricingCalculator {
    public static final long DEFAULT_POINT_VALUE = 100L;
    public static final long DEFAULT_POINTS_PER_AMOUNT = 10_000L;

    private PricingCalculator() {}

    public enum VoucherType { PERCENT, FIXED }

    public enum MemberTier { MEMBER, SILVER, GOLD, PLATINUM }

    /**
     * Đủ 11 lý do từ chối voucher theo H5.2 / H3.
     */
    public enum VoucherRejectReason {
        NOT_FOUND,
        INACTIVE,
        NOT_STARTED,
        EXPIRED,
        MIN_ORDER,
        TIME_WINDOW,
        WEEKDAY,
        CHANNEL,
        TIER,
        USED_UP,
        USER_LIMIT
    }

    public record VoucherRule(VoucherType type, long value, Long maxDiscount) {}

    public record VoucherDefinition(
            String code,
            VoucherType type,
            long value,
            Long maxDiscount,
            boolean active,
            Instant startAt,
            Instant endAt,
            Long minOrder,
            LocalTime timeWindowStart,
            LocalTime timeWindowEnd,
            Set<Integer> weekdays,
            Set<OrderChannel> channels,
            MemberTier minTier,
            Integer usageLimit,
            int usedCount,
            Integer perUserLimit,
            Long ownerUserId
    ) {
        public VoucherRule toRule() {
            return new VoucherRule(type, value, maxDiscount);
        }
    }

    public record VoucherEvalContext(
            long subtotal,
            Instant now,
            OrderChannel channel,
            MemberTier customerTier,
            Long userId,
            int userUsedCount
    ) {}

    public record VoucherValidationResult(
            boolean valid,
            long discount,
            VoucherRejectReason reason
    ) {
        public static VoucherValidationResult ok(long discount) {
            return new VoucherValidationResult(true, discount, null);
        }

        public static VoucherValidationResult reject(VoucherRejectReason reason) {
            return new VoucherValidationResult(false, 0L, reason);
        }
    }

    public record DeliveryTier(double uptoKm, long fee) {}

    public record LinePriceInput(long basePrice, List<Long> extraPrices, int quantity) {}

    public record PriceBreakdown(
            long subtotal,
            long voucherDiscount,
            long pointsDiscount,
            long deliveryFee,
            long total,
            long pointsToEarn
    ) {}

    /**
     * Kiểm tra voucher theo đúng thứ tự H5.2:
     * tồn tại (và ownerUserId), active, startAt, endAt, minOrder, timeWindow, weekdays,
     * channels, minTier, usedCount < usageLimit, perUserLimit.
     */
    public static VoucherValidationResult validateVoucher(VoucherDefinition voucher, VoucherEvalContext ctx) {
        if (voucher == null) {
            return VoucherValidationResult.reject(VoucherRejectReason.NOT_FOUND);
        }
        if (voucher.ownerUserId() != null && !voucher.ownerUserId().equals(ctx.userId())) {
            return VoucherValidationResult.reject(VoucherRejectReason.NOT_FOUND);
        }
        if (!voucher.active()) {
            return VoucherValidationResult.reject(VoucherRejectReason.INACTIVE);
        }
        Instant now = ctx.now();
        if (voucher.startAt() != null && now.isBefore(voucher.startAt())) {
            return VoucherValidationResult.reject(VoucherRejectReason.NOT_STARTED);
        }
        if (voucher.endAt() != null && now.isAfter(voucher.endAt())) {
            return VoucherValidationResult.reject(VoucherRejectReason.EXPIRED);
        }
        if (voucher.minOrder() != null && ctx.subtotal() < voucher.minOrder()) {
            return VoucherValidationResult.reject(VoucherRejectReason.MIN_ORDER);
        }
        ZonedDateTime nowVn = now.atZone(TimeUtil.VN_ZONE);
        if (voucher.timeWindowStart() != null && voucher.timeWindowEnd() != null) {
            LocalTime current = nowVn.toLocalTime();
            if (current.isBefore(voucher.timeWindowStart()) || current.isAfter(voucher.timeWindowEnd())) {
                return VoucherValidationResult.reject(VoucherRejectReason.TIME_WINDOW);
            }
        }
        if (voucher.weekdays() != null && !voucher.weekdays().isEmpty()) {
            int weekday = nowVn.getDayOfWeek().getValue(); // 1=Mon..7=Sun
            if (!voucher.weekdays().contains(weekday)) {
                return VoucherValidationResult.reject(VoucherRejectReason.WEEKDAY);
            }
        }
        if (voucher.channels() != null && !voucher.channels().isEmpty()) {
            if (ctx.channel() == null || !voucher.channels().contains(ctx.channel())) {
                return VoucherValidationResult.reject(VoucherRejectReason.CHANNEL);
            }
        }
        if (voucher.minTier() != null) {
            MemberTier tier = ctx.customerTier() != null ? ctx.customerTier() : MemberTier.MEMBER;
            if (tier.ordinal() < voucher.minTier().ordinal()) {
                return VoucherValidationResult.reject(VoucherRejectReason.TIER);
            }
        }
        if (voucher.usageLimit() != null && voucher.usedCount() >= voucher.usageLimit()) {
            return VoucherValidationResult.reject(VoucherRejectReason.USED_UP);
        }
        if (voucher.perUserLimit() != null && ctx.userUsedCount() >= voucher.perUserLimit()) {
            return VoucherValidationResult.reject(VoucherRejectReason.USER_LIMIT);
        }
        long discount = voucherDiscount(ctx.subtotal(), voucher.toRule());
        return VoucherValidationResult.ok(discount);
    }

    public static long unitPrice(long basePrice, List<Long> extraPrices) {
        long extras = extraPrices == null ? 0L : extraPrices.stream().mapToLong(Long::longValue).sum();
        return basePrice + extras;
    }

    public static long lineTotal(long unitPrice, int quantity) {
        return unitPrice * quantity;
    }

    public static long voucherDiscount(long subtotal, VoucherRule voucher) {
        if (voucher == null || subtotal <= 0) return 0L;
        if (voucher.type() == VoucherType.PERCENT) {
            long raw = Math.floorDiv(subtotal * voucher.value(), 100L);
            if (voucher.maxDiscount() != null) {
                return Math.min(Math.min(voucher.maxDiscount(), raw), subtotal);
            }
            return Math.min(subtotal, raw);
        }
        return Math.min(voucher.value(), subtotal);
    }

    public static long pointsDiscount(int usePoints, int availablePoints, long afterVoucher, long pointValue) {
        if (usePoints <= 0) return 0L;
        if (usePoints > availablePoints) {
            throw new ApiException(ErrorCode.POINTS_INSUFFICIENT, "Số điểm không đủ");
        }
        long discount = usePoints * pointValue;
        long maxAllowed = Math.floorDiv(Math.max(0L, afterVoucher), 2L);
        if (discount > maxAllowed) {
            throw new ApiException(ErrorCode.POINTS_INSUFFICIENT, "Điểm sử dụng vượt quá 50% giá trị đơn");
        }
        return discount;
    }

    public static double haversineKm(double lat1, double lng1, double lat2, double lng2) {
        final double R = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        double km = R * c;
        return Math.ceil(km * 10.0) / 10.0;
    }

    public static long deliveryFee(double distanceKm, double maxRadiusKm, List<DeliveryTier> tiers,
                                   Long freeShipThreshold, long afterVoucher) {
        double roundedKm = Math.ceil(distanceKm * 10.0) / 10.0;
        if (roundedKm > maxRadiusKm) {
            throw new ApiException(ErrorCode.OUT_OF_DELIVERY_RANGE, "Vượt quá phạm vi giao hàng");
        }
        if (freeShipThreshold != null && afterVoucher >= freeShipThreshold) {
            return 0L;
        }
        return tiers.stream()
                .sorted(Comparator.comparingDouble(DeliveryTier::uptoKm))
                .filter(t -> t.uptoKm() >= roundedKm)
                .findFirst()
                .map(DeliveryTier::fee)
                .orElseThrow(() -> new ApiException(ErrorCode.OUT_OF_DELIVERY_RANGE, "Vượt quá phạm vi giao hàng"));
    }

    public static long pointsToEarn(long subtotal, long voucherDiscount, long pointsDiscount,
                                    long pointsPerAmount, double multiplier) {
        long eligible = Math.max(0L, subtotal - voucherDiscount - pointsDiscount);
        long basePoints = Math.floorDiv(eligible, pointsPerAmount);
        return (long) Math.floor(basePoints * multiplier);
    }

    public static PriceBreakdown calculate(
            List<LinePriceInput> lines,
            VoucherRule voucher,
            int usePoints,
            int availablePoints,
            Double distanceKm,
            double maxRadiusKm,
            List<DeliveryTier> tiers,
            Long freeShipThreshold,
            double tierMultiplier
    ) {
        long subtotal = 0L;
        for (LinePriceInput line : lines) {
            long up = unitPrice(line.basePrice(), line.extraPrices());
            subtotal += lineTotal(up, line.quantity());
        }
        long vDiscount = voucherDiscount(subtotal, voucher);
        long afterVoucher = Math.max(0L, subtotal - vDiscount);
        long pDiscount = pointsDiscount(usePoints, availablePoints, afterVoucher, DEFAULT_POINT_VALUE);
        long dFee = distanceKm == null ? 0L : deliveryFee(distanceKm, maxRadiusKm, tiers, freeShipThreshold, afterVoucher);
        long total = Math.max(0L, subtotal - vDiscount - pDiscount + dFee);
        long earn = pointsToEarn(subtotal, vDiscount, pDiscount, DEFAULT_POINTS_PER_AMOUNT, tierMultiplier);
        return new PriceBreakdown(subtotal, vDiscount, pDiscount, dFee, total, earn);
    }
}
