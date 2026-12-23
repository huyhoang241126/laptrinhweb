package com.example.cafe.marketing.service;

import com.cafe.common.error.VoucherRejectReason;
import com.cafe.common.util.TimeUtil;
import com.example.cafe.marketing.dto.MarketingDtos.MemberTier;
import com.example.cafe.marketing.dto.MarketingDtos.VoucherBriefDto;
import com.example.cafe.marketing.dto.MarketingDtos.VoucherValidationDto;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;

/**
 * Kiểm tra 11 điều kiện voucher theo đúng thứ tự H5.2 (tách lớp thuần để dễ kiểm thử đơn vị).
 */
@Component
public class VoucherValidator {

    public record VoucherCandidate(
            Long id,
            String code,
            String name,
            String type,
            long value,
            Long maxDiscount,
            long minOrder,
            Instant startAt,
            Instant endAt,
            String timeWindowFrom,
            String timeWindowTo,
            List<Integer> weekdays,
            List<String> channels,
            MemberTier minTier,
            Integer usageLimit,
            Integer perUserLimit,
            int usedCount,
            Long ownerUserId,
            boolean active
    ) {}

    public record ValidationContext(
            long subtotal,
            String channel,
            Long userId,
            MemberTier userTier,
            int userRedemptionCount,
            Instant now
    ) {}

    /**
     * Thứ tự kiểm tra H5.2:
     * 1. NOT_FOUND (không tồn tại hoặc voucher cá nhân không thuộc userId)
     * 2. INACTIVE
     * 3. NOT_STARTED
     * 4. EXPIRED
     * 5. MIN_ORDER
     * 6. TIME_WINDOW
     * 7. WEEKDAY
     * 8. CHANNEL
     * 9. TIER
     * 10. USED_UP
     * 11. USER_LIMIT
     */
    public VoucherValidationDto validate(VoucherCandidate voucher, ValidationContext ctx) {
        if (voucher == null) {
            return invalid(VoucherRejectReason.NOT_FOUND, null);
        }
        if (voucher.ownerUserId() != null && (ctx.userId() == null || !voucher.ownerUserId().equals(ctx.userId()))) {
            return invalid(VoucherRejectReason.NOT_FOUND, null);
        }

        VoucherBriefDto brief = new VoucherBriefDto(voucher.code(), voucher.name(), voucher.type(), voucher.value());

        if (!voucher.active()) {
            return invalid(VoucherRejectReason.INACTIVE, brief);
        }
        Instant now = ctx.now();
        if (voucher.startAt() != null && now.isBefore(voucher.startAt())) {
            return invalid(VoucherRejectReason.NOT_STARTED, brief);
        }
        if (voucher.endAt() != null && now.isAfter(voucher.endAt())) {
            return invalid(VoucherRejectReason.EXPIRED, brief);
        }
        if (ctx.subtotal() < voucher.minOrder()) {
            return invalid(VoucherRejectReason.MIN_ORDER, brief);
        }

        ZonedDateTime vnNow = now.atZone(TimeUtil.VN_ZONE);

        if (voucher.timeWindowFrom() != null && voucher.timeWindowTo() != null
                && !voucher.timeWindowFrom().isBlank() && !voucher.timeWindowTo().isBlank()) {
            LocalTime from = LocalTime.parse(voucher.timeWindowFrom());
            LocalTime to = LocalTime.parse(voucher.timeWindowTo());
            LocalTime current = vnNow.toLocalTime();
            boolean inWindow = !from.isAfter(to)
                    ? (!current.isBefore(from) && !current.isAfter(to))
                    : (!current.isBefore(from) || !current.isAfter(to));
            if (!inWindow) {
                return invalid(VoucherRejectReason.TIME_WINDOW, brief);
            }
        }

        if (voucher.weekdays() != null && !voucher.weekdays().isEmpty()) {
            int isoDayOfWeek = vnNow.getDayOfWeek().getValue(); // 1=Mon..7=Sun
            if (!voucher.weekdays().contains(isoDayOfWeek)) {
                return invalid(VoucherRejectReason.WEEKDAY, brief);
            }
        }

        if (voucher.channels() != null && !voucher.channels().isEmpty()) {
            if (ctx.channel() == null || !voucher.channels().contains(ctx.channel())) {
                return invalid(VoucherRejectReason.CHANNEL, brief);
            }
        }

        if (voucher.minTier() != null) {
            MemberTier actualTier = ctx.userTier() == null ? MemberTier.MEMBER : ctx.userTier();
            if (actualTier.rank() < voucher.minTier().rank()) {
                return invalid(VoucherRejectReason.TIER, brief);
            }
        }

        if (voucher.usageLimit() != null && voucher.usedCount() >= voucher.usageLimit()) {
            return invalid(VoucherRejectReason.USED_UP, brief);
        }

        if (voucher.perUserLimit() != null && ctx.userRedemptionCount() >= voucher.perUserLimit()) {
            return invalid(VoucherRejectReason.USER_LIMIT, brief);
        }

        long discount = calculateDiscount(voucher, ctx.subtotal());
        return new VoucherValidationDto(true, discount, null, brief);
    }

    public long calculateDiscount(VoucherCandidate voucher, long subtotal) {
        if (subtotal <= 0) {
            return 0L;
        }
        if ("PERCENT".equalsIgnoreCase(voucher.type())) {
            long raw = (subtotal * voucher.value()) / 100L;
            long capped = voucher.maxDiscount() != null ? Math.min(voucher.maxDiscount(), raw) : raw;
            return Math.min(Math.max(0L, capped), subtotal);
        }
        return Math.min(Math.max(0L, voucher.value()), subtotal);
    }

    private VoucherValidationDto invalid(VoucherRejectReason reason, VoucherBriefDto brief) {
        return new VoucherValidationDto(false, 0L, reason, brief);
    }
}
