package com.example.cafe.marketing.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.error.VoucherRejectReason;
import com.cafe.common.util.TimeUtil;
import com.example.cafe.marketing.dto.MarketingDtos.*;
import com.example.cafe.marketing.entity.*;
import com.example.cafe.marketing.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class PromotionService {
    private static final Logger log = LoggerFactory.getLogger(PromotionService.class);
    private static final Duration RESERVATION_TTL = Duration.ofMinutes(15);

    private final VoucherRepository voucherRepo;
    private final VoucherRedemptionRepository redemptionRepo;
    private final PromotionReservationRepository reservationRepo;
    private final LoyaltyAccountRepository accountRepo;
    private final PointsLedgerRepository ledgerRepo;
    private final VoucherService voucherService;
    private final LoyaltyService loyaltyService;
    private final SettingsService settingsService;
    private final VoucherValidator voucherValidator;
    private final LoyaltyCalculator loyaltyCalculator;
    private final Clock clock;

    public PromotionService(VoucherRepository voucherRepo,
                            VoucherRedemptionRepository redemptionRepo,
                            PromotionReservationRepository reservationRepo,
                            LoyaltyAccountRepository accountRepo,
                            PointsLedgerRepository ledgerRepo,
                            VoucherService voucherService,
                            LoyaltyService loyaltyService,
                            SettingsService settingsService,
                            VoucherValidator voucherValidator,
                            LoyaltyCalculator loyaltyCalculator,
                            Clock clock) {
        this.voucherRepo = voucherRepo;
        this.redemptionRepo = redemptionRepo;
        this.reservationRepo = reservationRepo;
        this.accountRepo = accountRepo;
        this.ledgerRepo = ledgerRepo;
        this.voucherService = voucherService;
        this.loyaltyService = loyaltyService;
        this.settingsService = settingsService;
        this.voucherValidator = voucherValidator;
        this.loyaltyCalculator = loyaltyCalculator;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PromotionPreviewResponse preview(PromotionPreviewRequest req) {
        Instant now = clock.instant();
        MarketingSettingsDto settings = settingsService.getSettings();
        LoyaltyAccountEntity acc = req.userId() == null ? null : accountRepo.findById(req.userId()).orElse(null);
        MemberTier tier = acc != null ? acc.getTier() : MemberTier.MEMBER;
        int availablePoints = acc != null ? acc.getPoints() : 0;

        List<PromotionProblem> problems = new ArrayList<>();
        VoucherValidationDto voucherValidation = null;
        long voucherDiscount = 0L;

        if (req.voucherCode() != null && !req.voucherCode().isBlank()) {
            VoucherEntity voucher = voucherRepo.findByCodeIgnoreCase(req.voucherCode().trim()).orElse(null);
            int userUsed = (voucher != null && req.userId() != null)
                    ? redemptionRepo.countActiveByVoucherAndUser(voucher.getId(), req.userId())
                    : 0;
            voucherValidation = voucherValidator.validate(
                    voucher == null ? null : voucherService.toCandidate(voucher),
                    new VoucherValidator.ValidationContext(
                            req.subtotal(), req.channel(), req.userId(), tier, userUsed, now)
            );
            if (voucherValidation.valid()) {
                voucherDiscount = voucherValidation.discount();
            } else {
                problems.add(new PromotionProblem(
                        ErrorCode.VOUCHER_INVALID.name(),
                        "Voucher không hợp lệ: " + voucherValidation.reason()
                ));
            }
        }

        long subtotalAfterVoucher = Math.max(0L, req.subtotal() - voucherDiscount);
        long pointsDiscount = 0L;
        if (req.usePoints() > 0) {
            int maxPoints = loyaltyCalculator.maxRedeemablePoints(subtotalAfterVoucher, availablePoints, settings);
            if (req.userId() == null || req.usePoints() > availablePoints || req.usePoints() > maxPoints) {
                problems.add(new PromotionProblem(
                        ErrorCode.POINTS_INSUFFICIENT.name(),
                        "Số điểm sử dụng vượt quá số dư hoặc giới hạn 50% đơn hàng"
                ));
            } else {
                pointsDiscount = loyaltyCalculator.calculatePointsDiscount(req.usePoints(), settings);
            }
        }

        long netAmount = Math.max(0L, req.subtotal() - voucherDiscount - pointsDiscount);
        long pointsToEarn = req.userId() == null
                ? 0L
                : loyaltyCalculator.calculatePointsToEarn(netAmount, tier, settings);

        return new PromotionPreviewResponse(
                voucherDiscount,
                pointsDiscount,
                pointsToEarn,
                voucherValidation,
                problems
        );
    }

    @Transactional
    public PromotionReserveResponse reserve(PromotionReserveRequest req) {
        Instant now = clock.instant();
        MarketingSettingsDto settings = settingsService.getSettings();
        LoyaltyAccountEntity acc = req.userId() != null
                ? loyaltyService.getOrCreateAccountForUpdate(req.userId())
                : null;
        MemberTier tier = acc != null ? acc.getTier() : MemberTier.MEMBER;
        int availablePoints = acc != null ? acc.getPoints() : 0;

        String reservationId = UUID.randomUUID().toString();
        Long voucherId = null;
        String voucherCode = null;
        long voucherDiscount = 0L;

        if (req.voucherCode() != null && !req.voucherCode().isBlank()) {
            VoucherEntity voucher = voucherRepo.findByCodeIgnoreCase(req.voucherCode().trim()).orElse(null);
            int userUsed = (voucher != null && req.userId() != null)
                    ? redemptionRepo.countActiveByVoucherAndUser(voucher.getId(), req.userId())
                    : 0;
            VoucherValidationDto validation = voucherValidator.validate(
                    voucher == null ? null : voucherService.toCandidate(voucher),
                    new VoucherValidator.ValidationContext(
                            req.subtotal(), req.channel(), req.userId(), tier, userUsed, now)
            );
            if (!validation.valid()) {
                throw new ApiException(
                        ErrorCode.VOUCHER_INVALID,
                        "Voucher không hợp lệ: " + validation.reason(),
                        Map.of("reason", validation.reason().name())
                );
            }
            int updated = voucherRepo.incrementUsedCountIfAvailable(voucher.getId(), now);
            if (updated != 1) {
                throw new ApiException(
                        ErrorCode.VOUCHER_INVALID,
                        "Voucher đã hết lượt sử dụng",
                        Map.of("reason", VoucherRejectReason.USED_UP.name())
                );
            }
            voucherId = voucher.getId();
            voucherCode = voucher.getCode();
            voucherDiscount = validation.discount();

            VoucherRedemptionEntity redemption = new VoucherRedemptionEntity();
            redemption.setVoucherId(voucher.getId());
            redemption.setUserId(req.userId() != null ? req.userId() : 0L);
            redemption.setReservationId(reservationId);
            redemption.setDiscountAmount(voucherDiscount);
            redemption.setStatus("RESERVED");
            redemption.setCreatedAt(now);
            redemption.setUpdatedAt(now);
            redemptionRepo.save(redemption);
        }

        long subtotalAfterVoucher = Math.max(0L, req.subtotal() - voucherDiscount);
        int pointsUsed = 0;
        long pointsDiscount = 0L;
        if (req.usePoints() > 0) {
            int maxPoints = loyaltyCalculator.maxRedeemablePoints(subtotalAfterVoucher, availablePoints, settings);
            if (acc == null || req.usePoints() > availablePoints || req.usePoints() > maxPoints) {
                throw new ApiException(ErrorCode.POINTS_INSUFFICIENT,
                        "Số điểm sử dụng vượt quá số dư hoặc giới hạn 50% đơn hàng");
            }
            pointsUsed = req.usePoints();
            pointsDiscount = loyaltyCalculator.calculatePointsDiscount(pointsUsed, settings);

            int newBal = loyaltyCalculator.applyDelta(acc.getPoints(), -pointsUsed);
            acc.setPoints(newBal);
            acc.setUpdatedAt(now);
            accountRepo.save(acc);

            PointsLedgerEntity entry = new PointsLedgerEntity();
            entry.setUserId(acc.getUserId());
            entry.setDelta(-pointsUsed);
            entry.setReason("REDEEM");
            entry.setRefId("reserve:" + reservationId);
            entry.setOrderId(null);
            entry.setBalanceAfter(newBal);
            entry.setCreatedAt(now);
            ledgerRepo.save(entry);
        }

        Instant expiresAt = now.plus(RESERVATION_TTL);
        PromotionReservationEntity res = new PromotionReservationEntity();
        res.setId(reservationId);
        res.setUserId(req.userId());
        res.setVoucherId(voucherId);
        res.setVoucherCode(voucherCode);
        res.setVoucherDiscount(voucherDiscount);
        res.setPointsUsed(pointsUsed);
        res.setPointsDiscount(pointsDiscount);
        res.setStatus("RESERVED");
        res.setExpiresAt(expiresAt);
        res.setCreatedAt(now);
        res.setUpdatedAt(now);
        reservationRepo.save(res);

        return new PromotionReserveResponse(
                reservationId,
                voucherDiscount,
                pointsDiscount,
                pointsUsed,
                voucherCode,
                TimeUtil.toVn(expiresAt)
        );
    }

    @Transactional
    public void commit(String reservationId, Long orderId) {
        PromotionReservationEntity res = reservationRepo.findById(reservationId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy giữ chỗ khuyến mãi"));
        if ("COMMITTED".equals(res.getStatus())) {
            return;
        }
        if (!"RESERVED".equals(res.getStatus())) {
            throw new ApiException(ErrorCode.CONFLICT, "Giữ chỗ khuyến mãi đã hết hạn hoặc đã huỷ");
        }
        Instant now = clock.instant();
        res.setOrderId(orderId);
        res.setStatus("COMMITTED");
        res.setUpdatedAt(now);
        reservationRepo.save(res);

        redemptionRepo.findByReservationId(reservationId).ifPresent(r -> {
            r.setOrderId(orderId);
            r.setStatus("COMMITTED");
            r.setUpdatedAt(now);
            redemptionRepo.save(r);
        });

        if (res.getPointsUsed() > 0) {
            ledgerRepo.findByReasonAndRefId("REDEEM", "reserve:" + reservationId).ifPresent(entry -> {
                entry.setOrderId(orderId);
                ledgerRepo.save(entry);
            });
        }
    }

    @Transactional
    public void release(String reservationId) {
        PromotionReservationEntity res = reservationRepo.findById(reservationId).orElse(null);
        if (res == null) {
            return;
        }
        releaseEntity(res, "RELEASED");
    }

    @Transactional
    public void releaseByOrderId(Long orderId) {
        reservationRepo.findByOrderId(orderId).ifPresent(res -> releaseEntity(res, "RELEASED"));
    }

    @Scheduled(fixedDelay = 60_000)
    @Transactional
    public void expireStaleReservations() {
        Instant now = clock.instant();
        List<PromotionReservationEntity> expired = reservationRepo.findByStatusAndExpiresAtBefore("RESERVED", now);
        for (PromotionReservationEntity res : expired) {
            releaseEntity(res, "EXPIRED");
        }
        if (!expired.isEmpty()) {
            log.info("Released {} expired promotion reservations", expired.size());
        }
    }

    private void releaseEntity(PromotionReservationEntity res, String targetStatus) {
        if ("RELEASED".equals(res.getStatus()) || "EXPIRED".equals(res.getStatus())) {
            return;
        }
        Instant now = clock.instant();
        if (res.getVoucherId() != null) {
            voucherRepo.decrementUsedCount(res.getVoucherId(), now);
            redemptionRepo.findByReservationId(res.getId()).ifPresent(r -> {
                r.setStatus("RELEASED");
                r.setUpdatedAt(now);
                redemptionRepo.save(r);
            });
        }
        if (res.getPointsUsed() > 0 && res.getUserId() != null) {
            String releaseRef = "release:" + res.getId();
            if (!ledgerRepo.existsByReasonAndRefId("RELEASE", releaseRef)) {
                LoyaltyAccountEntity acc = loyaltyService.getOrCreateAccountForUpdate(res.getUserId());
                int newBal = loyaltyCalculator.applyDelta(acc.getPoints(), res.getPointsUsed());
                acc.setPoints(newBal);
                acc.setUpdatedAt(now);
                accountRepo.save(acc);

                PointsLedgerEntity entry = new PointsLedgerEntity();
                entry.setUserId(res.getUserId());
                entry.setDelta(res.getPointsUsed());
                entry.setReason("RELEASE");
                entry.setRefId(releaseRef);
                entry.setOrderId(res.getOrderId());
                entry.setBalanceAfter(newBal);
                entry.setCreatedAt(now);
                ledgerRepo.save(entry);
            }
        }
        res.setStatus(targetStatus);
        res.setUpdatedAt(now);
        reservationRepo.save(res);
    }
}
