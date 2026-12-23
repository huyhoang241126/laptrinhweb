package com.example.cafe.marketing.dto;

import com.cafe.common.error.VoucherRejectReason;
import jakarta.validation.constraints.*;

import java.time.OffsetDateTime;
import java.util.List;

public final class MarketingDtos {
    private MarketingDtos() {}

    public enum MemberTier {
        MEMBER(0),
        SILVER(1),
        GOLD(2),
        DIAMOND(3);

        private final int rank;

        MemberTier(int rank) {
            this.rank = rank;
        }

        public int rank() {
            return rank;
        }
    }

    public enum VoucherType { PERCENT, FIXED }

    public enum CustomerSegment { NEW, RETURNING, INACTIVE }

    public enum ReviewCaseStatus { OPEN, IN_PROGRESS, RESOLVED }

    public record LoyaltyAccountDto(
            int points,
            MemberTier tier,
            long spend12m,
            MemberTier nextTier,
            Long amountToNextTier,
            double multiplier
    ) {}

    public record PointsEntryDto(
            Long id,
            int delta,
            String reason,
            Long orderId,
            int balanceAfter,
            OffsetDateTime createdAt
    ) {}

    public record RewardDto(
            Long id,
            String name,
            int pointsCost,
            String voucherType,
            long voucherValue,
            Long maxDiscount,
            long minOrder,
            int validDays,
            boolean active
    ) {}

    public record RewardInput(
            @NotBlank @Size(max = 160) String name,
            @Min(1) int pointsCost,
            @NotBlank String voucherType,
            @Min(1) long voucherValue,
            Long maxDiscount,
            @Min(0) long minOrder,
            @Min(1) int validDays,
            Boolean active
    ) {}

    public record TimeWindowDto(String from, String to) {}

    public record VoucherDto(
            Long id,
            String code,
            String name,
            String type,
            long value,
            Long maxDiscount,
            long minOrder,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            TimeWindowDto timeWindow,
            List<Integer> weekdays,
            List<String> channels,
            MemberTier minTier,
            Integer usageLimit,
            Integer perUserLimit,
            int usedCount,
            Long ownerUserId,
            boolean active
    ) {}

    public record VoucherInput(
            @NotBlank @Size(max = 40) String code,
            @NotBlank @Size(max = 160) String name,
            @NotBlank String type,
            @Min(1) long value,
            Long maxDiscount,
            @Min(0) long minOrder,
            @NotNull OffsetDateTime startAt,
            @NotNull OffsetDateTime endAt,
            TimeWindowDto timeWindow,
            List<Integer> weekdays,
            List<String> channels,
            MemberTier minTier,
            Integer usageLimit,
            Integer perUserLimit,
            Long ownerUserId,
            Boolean active
    ) {}

    public record VoucherActiveRequest(@NotNull Boolean active) {}

    public record VoucherValidateRequest(
            @NotBlank String code,
            @Min(0) long subtotal,
            String channel
    ) {}

    public record VoucherBriefDto(
            String code,
            String name,
            String type,
            long value
    ) {}

    public record VoucherValidationDto(
            boolean valid,
            long discount,
            VoucherRejectReason reason,
            VoucherBriefDto voucher
    ) {}

    public record ReviewDto(
            Long id,
            Long orderId,
            Long productId,
            String userName,
            int rating,
            String comment,
            List<String> photoUrls,
            String ownerReply,
            OffsetDateTime repliedAt,
            boolean hidden,
            OffsetDateTime createdAt
    ) {}

    public record ReviewReplyRequest(@NotBlank @Size(max = 1000) String reply) {}

    public record ReviewHiddenRequest(@NotNull Boolean hidden) {}

    public record ReviewCaseDto(
            Long id,
            Long reviewId,
            String orderCode,
            String customerName,
            int rating,
            String comment,
            String status,
            String assigneeName,
            String resolutionNote,
            OffsetDateTime createdAt
    ) {}

    public record ReviewCaseUpdateRequest(
            String status,
            String assigneeName,
            String resolutionNote
    ) {}

    public record CustomerStatDto(
            Long userId,
            String name,
            String phone,
            MemberTier tier,
            int orderCount,
            long totalSpend,
            OffsetDateTime lastOrderAt,
            String segment
    ) {}

    public record SegmentSummaryDto(
            String segment,
            long count
    ) {}

    public record TierThresholdsDto(
            long SILVER,
            long GOLD,
            long DIAMOND
    ) {}

    public record TierMultipliersDto(
            double MEMBER,
            double SILVER,
            double GOLD,
            double DIAMOND
    ) {}

    public record MarketingSettingsDto(
            @Min(1) long pointsPerAmount,
            @Min(1) long pointValue,
            @NotNull TierThresholdsDto tierThresholds,
            @NotNull TierMultipliersDto tierMultipliers,
            @Min(1) int inactiveDays
    ) {
        public static MarketingSettingsDto defaults() {
            return new MarketingSettingsDto(
                    10000L,
                    100L,
                    new TierThresholdsDto(2_000_000L, 5_000_000L, 10_000_000L),
                    new TierMultipliersDto(1.0, 1.1, 1.2, 1.5),
                    30
            );
        }
    }

    // Internal Promotions API DTOs
    public record PromotionPreviewRequest(
            Long userId,
            @Min(0) long subtotal,
            String channel,
            String voucherCode,
            @Min(0) int usePoints
    ) {}

    public record PromotionProblem(
            String code,
            String message
    ) {}

    public record PromotionPreviewResponse(
            long voucherDiscount,
            long pointsDiscount,
            long pointsToEarn,
            VoucherValidationDto voucherValidation,
            List<PromotionProblem> problems
    ) {}

    public record PromotionReserveRequest(
            Long userId,
            @Min(0) long subtotal,
            String channel,
            String voucherCode,
            @Min(0) int usePoints
    ) {}

    public record PromotionReserveResponse(
            String reservationId,
            long voucherDiscount,
            long pointsDiscount,
            int pointsUsed,
            String voucherCode,
            OffsetDateTime expiresAt
    ) {}

    public record PromotionCommitRequest(@NotNull Long orderId) {}

    // Campaigns (Tier 3 - H6.9 / H8.5)
    public record CampaignDto(
            Long id,
            String name,
            String segment,
            Long voucherId,
            String message,
            String status,
            int sentCount,
            OffsetDateTime sentAt
    ) {}

    public record CampaignCreateRequest(
            @NotBlank @Size(max = 160) String name,
            @NotBlank String segment,
            Long voucherId,
            @NotBlank @Size(max = 1000) String message
    ) {}
}
