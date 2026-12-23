package com.example.cafe.marketing.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.PageResponse;
import com.example.cafe.marketing.client.OrderClient;
import com.example.cafe.marketing.dto.MarketingDtos.*;
import com.example.cafe.marketing.entity.*;
import com.example.cafe.marketing.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class LoyaltyService {
    private static final Logger log = LoggerFactory.getLogger(LoyaltyService.class);
    private static final String TIER_LOCK_KEY = "lock:marketing:tiers";

    private final LoyaltyAccountRepository accountRepo;
    private final PointsLedgerRepository ledgerRepo;
    private final LoyaltyOrderRepository loyaltyOrderRepo;
    private final RewardRepository rewardRepo;
    private final VoucherRepository voucherRepo;
    private final VoucherService voucherService;
    private final SettingsService settingsService;
    private final LoyaltyCalculator calculator;
    private final StringRedisTemplate redisTemplate;
    private final Clock clock;

    public LoyaltyService(LoyaltyAccountRepository accountRepo,
                          PointsLedgerRepository ledgerRepo,
                          LoyaltyOrderRepository loyaltyOrderRepo,
                          RewardRepository rewardRepo,
                          VoucherRepository voucherRepo,
                          VoucherService voucherService,
                          SettingsService settingsService,
                          LoyaltyCalculator calculator,
                          StringRedisTemplate redisTemplate,
                          Clock clock) {
        this.accountRepo = accountRepo;
        this.ledgerRepo = ledgerRepo;
        this.loyaltyOrderRepo = loyaltyOrderRepo;
        this.rewardRepo = rewardRepo;
        this.voucherRepo = voucherRepo;
        this.voucherService = voucherService;
        this.settingsService = settingsService;
        this.calculator = calculator;
        this.redisTemplate = redisTemplate;
        this.clock = clock;
    }

    @Transactional
    public LoyaltyAccountEntity getOrCreateAccount(Long userId) {
        return accountRepo.findById(userId).orElseGet(() -> {
            LoyaltyAccountEntity entity = new LoyaltyAccountEntity();
            entity.setUserId(userId);
            entity.setPoints(0);
            entity.setTier(MemberTier.MEMBER);
            entity.setSpend12m(0L);
            entity.setOrderCount(0);
            entity.setTotalSpend(0L);
            entity.setUpdatedAt(clock.instant());
            return accountRepo.save(entity);
        });
    }

    @Transactional
    public LoyaltyAccountEntity getOrCreateAccountForUpdate(Long userId) {
        return accountRepo.findByIdForUpdate(userId).orElseGet(() -> {
            LoyaltyAccountEntity entity = new LoyaltyAccountEntity();
            entity.setUserId(userId);
            entity.setPoints(0);
            entity.setTier(MemberTier.MEMBER);
            entity.setSpend12m(0L);
            entity.setOrderCount(0);
            entity.setTotalSpend(0L);
            entity.setUpdatedAt(clock.instant());
            return accountRepo.saveAndFlush(entity);
        });
    }

    @Transactional
    public LoyaltyAccountDto getMyAccount(Long userId) {
        LoyaltyAccountEntity acc = getOrCreateAccount(userId);
        MarketingSettingsDto settings = settingsService.getSettings();
        MemberTier tier = acc.getTier();
        return new LoyaltyAccountDto(
                acc.getPoints(),
                tier,
                acc.getSpend12m(),
                calculator.nextTier(tier),
                calculator.amountToNextTier(acc.getSpend12m(), tier, settings),
                calculator.multiplierFor(tier, settings)
        );
    }

    @Transactional(readOnly = true)
    public PageResponse<PointsEntryDto> getHistory(Long userId, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        Page<PointsLedgerEntity> p = ledgerRepo.findByUserIdOrderByCreatedAtDescIdDesc(
                userId, PageRequest.of(Math.max(page, 0), safeSize));
        List<PointsEntryDto> items = p.getContent().stream()
                .map(e -> new PointsEntryDto(
                        e.getId(),
                        e.getDelta(),
                        e.getReason(),
                        e.getOrderId(),
                        e.getBalanceAfter(),
                        TimeUtil.toVn(e.getCreatedAt())
                ))
                .toList();
        return PageResponse.of(items, p.getNumber(), p.getSize(), p.getTotalElements());
    }

    @Transactional(readOnly = true)
    public List<RewardDto> listActiveRewards() {
        return rewardRepo.findByActiveTrueOrderByPointsCostAscIdAsc().stream()
                .map(this::toRewardDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RewardDto> listAllRewards() {
        return rewardRepo.findAllByOrderByIdAsc().stream()
                .map(this::toRewardDto)
                .toList();
    }

    @Transactional
    public RewardDto createReward(RewardInput input) {
        validateRewardInput(input);
        Instant now = clock.instant();
        RewardEntity e = new RewardEntity();
        applyRewardInput(e, input);
        e.setCreatedAt(now);
        e.setUpdatedAt(now);
        return toRewardDto(rewardRepo.save(e));
    }

    @Transactional
    public RewardDto updateReward(Long id, RewardInput input) {
        validateRewardInput(input);
        RewardEntity e = rewardRepo.findById(id).orElseThrow(ApiException::notFound);
        applyRewardInput(e, input);
        e.setUpdatedAt(clock.instant());
        return toRewardDto(rewardRepo.save(e));
    }

    @Transactional
    public VoucherDto redeemReward(Long userId, Long rewardId) {
        RewardEntity reward = rewardRepo.findById(rewardId).orElseThrow(ApiException::notFound);
        if (!reward.isActive()) {
            throw ApiException.notFound("Phần thưởng không còn khả dụng");
        }
        LoyaltyAccountEntity acc = getOrCreateAccountForUpdate(userId);
        if (acc.getPoints() < reward.getPointsCost()) {
            throw new ApiException(ErrorCode.POINTS_INSUFFICIENT, "Số điểm không đủ để đổi phần thưởng này");
        }

        Instant now = clock.instant();
        int newBalance = calculator.applyDelta(acc.getPoints(), -reward.getPointsCost());
        acc.setPoints(newBalance);
        acc.setUpdatedAt(now);
        accountRepo.save(acc);

        String code = "RW-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        VoucherEntity voucher = new VoucherEntity();
        voucher.setCode(code);
        voucher.setName(reward.getName());
        voucher.setType(reward.getVoucherType());
        voucher.setVoucherValue(reward.getVoucherValue());
        voucher.setMaxDiscount(reward.getMaxDiscount());
        voucher.setMinOrder(reward.getMinOrder());
        voucher.setStartAt(now);
        voucher.setEndAt(now.plus(reward.getValidDays(), ChronoUnit.DAYS));
        voucher.setUsageLimit(1);
        voucher.setPerUserLimit(1);
        voucher.setUsedCount(0);
        voucher.setOwnerUserId(userId);
        voucher.setActive(true);
        voucher.setCreatedAt(now);
        voucher.setUpdatedAt(now);
        VoucherEntity savedVoucher = voucherRepo.save(voucher);

        PointsLedgerEntity entry = new PointsLedgerEntity();
        entry.setUserId(userId);
        entry.setDelta(-reward.getPointsCost());
        entry.setReason("REDEEM");
        entry.setRefId("reward:" + savedVoucher.getId());
        entry.setOrderId(null);
        entry.setBalanceAfter(newBalance);
        entry.setCreatedAt(now);
        ledgerRepo.save(entry);

        return voucherService.toDto(savedVoucher);
    }

    /**
     * Cộng điểm 1 lần khi đơn COMPLETED & PAID (H8.3).
     */
    @Transactional
    public void earnForCompletedOrder(OrderClient.OrderInfo order) {
        if (order == null || order.customerId() == null) {
            return;
        }
        String earnRef = "order:" + order.id();
        if (ledgerRepo.existsByReasonAndRefId("EARN", earnRef) || loyaltyOrderRepo.existsById(order.id())) {
            return;
        }
        Instant now = clock.instant();
        Instant completedAt = order.completedAt() != null ? order.completedAt().toInstant() : now;
        MarketingSettingsDto settings = settingsService.getSettings();
        LoyaltyAccountEntity acc = getOrCreateAccountForUpdate(order.customerId());

        if (order.customerName() != null && !order.customerName().isBlank()) {
            acc.setCustomerName(order.customerName());
        }
        if (order.customerPhone() != null && !order.customerPhone().isBlank()) {
            acc.setCustomerPhone(order.customerPhone());
        }

        long netAmount = Math.max(0L, order.subtotal() - order.voucherDiscount() - order.pointsDiscount());
        int earned = calculator.calculatePointsToEarn(netAmount, acc.getTier(), settings);

        LoyaltyOrderEntity lo = new LoyaltyOrderEntity();
        lo.setOrderId(order.id());
        lo.setUserId(order.customerId());
        lo.setOrderCode(order.code() != null ? order.code() : ("ORD-" + order.id()));
        lo.setNetAmount(netAmount);
        lo.setTotalAmount(Math.max(0L, order.total()));
        lo.setPointsEarned(earned);
        lo.setPointsUsed(Math.max(0, order.pointsUsed()));
        lo.setVoucherCode(order.voucherCode());
        lo.setStatus("COMPLETED");
        lo.setCompletedAt(completedAt);
        loyaltyOrderRepo.saveAndFlush(lo);

        if (earned > 0) {
            int newBalance = calculator.applyDelta(acc.getPoints(), earned);
            acc.setPoints(newBalance);

            PointsLedgerEntity entry = new PointsLedgerEntity();
            entry.setUserId(order.customerId());
            entry.setDelta(earned);
            entry.setReason("EARN");
            entry.setRefId(earnRef);
            entry.setOrderId(order.id());
            entry.setBalanceAfter(newBalance);
            entry.setCreatedAt(now);
            ledgerRepo.save(entry);
        }

        refreshAccountStatsAndTier(acc, settings, now);
    }

    /**
     * Hoàn tiền toàn phần (REFUND_PROCESSED full=true): trả điểm đã dùng & thu hồi điểm đã thưởng (REVERSE),
     * số dư điểm không bao giờ âm.
     */
    @Transactional
    public void handleFullRefund(Long orderId, Long customerIdFromEvent) {
        LoyaltyOrderEntity lo = loyaltyOrderRepo.findById(orderId).orElse(null);
        Long userId = lo != null ? lo.getUserId() : customerIdFromEvent;
        if (userId == null) {
            return;
        }
        Instant now = clock.instant();
        MarketingSettingsDto settings = settingsService.getSettings();
        LoyaltyAccountEntity acc = getOrCreateAccountForUpdate(userId);

        if (lo != null) {
            if (lo.getPointsUsed() > 0) {
                String refundRef = "refund-return:" + orderId;
                if (!ledgerRepo.existsByReasonAndRefId("REFUND", refundRef)) {
                    int newBal = calculator.applyDelta(acc.getPoints(), lo.getPointsUsed());
                    acc.setPoints(newBal);
                    PointsLedgerEntity entry = new PointsLedgerEntity();
                    entry.setUserId(userId);
                    entry.setDelta(lo.getPointsUsed());
                    entry.setReason("REFUND");
                    entry.setRefId(refundRef);
                    entry.setOrderId(orderId);
                    entry.setBalanceAfter(newBal);
                    entry.setCreatedAt(now);
                    ledgerRepo.save(entry);
                }
            }
            if (lo.getPointsEarned() > 0) {
                String reverseRef = "refund-reverse:" + orderId;
                if (!ledgerRepo.existsByReasonAndRefId("REVERSE", reverseRef)) {
                    int newBal = calculator.applyDelta(acc.getPoints(), -lo.getPointsEarned());
                    int actualDelta = newBal - acc.getPoints();
                    acc.setPoints(newBal);
                    PointsLedgerEntity entry = new PointsLedgerEntity();
                    entry.setUserId(userId);
                    entry.setDelta(actualDelta);
                    entry.setReason("REVERSE");
                    entry.setRefId(reverseRef);
                    entry.setOrderId(orderId);
                    entry.setBalanceAfter(newBal);
                    entry.setCreatedAt(now);
                    ledgerRepo.save(entry);
                }
            }
            lo.setStatus("REVERSED");
            loyaltyOrderRepo.saveAndFlush(lo);
        }

        refreshAccountStatsAndTier(acc, settings, now);
    }

    @Scheduled(cron = "0 0 2 * * *", zone = "Asia/Ho_Chi_Minh")
    public void scheduledRecalculateTiers() {
        Boolean acquired = Boolean.FALSE;
        try {
            acquired = redisTemplate.opsForValue().setIfAbsent(TIER_LOCK_KEY, "1", Duration.ofMinutes(10));
        } catch (Exception e) {
            log.warn("Redis lock {} failed, skipping tier recalculation: {}", TIER_LOCK_KEY, e.getMessage());
            return;
        }
        if (!Boolean.TRUE.equals(acquired)) {
            return;
        }
        try {
            recalculateAllTiers();
        } finally {
            try {
                redisTemplate.delete(TIER_LOCK_KEY);
            } catch (Exception ignored) {
            }
        }
    }

    @Transactional
    public void recalculateAllTiers() {
        Instant now = clock.instant();
        MarketingSettingsDto settings = settingsService.getSettings();
        List<LoyaltyAccountEntity> accounts = accountRepo.findAll();
        for (LoyaltyAccountEntity acc : accounts) {
            refreshAccountStatsAndTier(acc, settings, now);
        }
    }

    private void refreshAccountStatsAndTier(LoyaltyAccountEntity acc, MarketingSettingsDto settings, Instant now) {
        Instant since12m = now.minus(365, ChronoUnit.DAYS);
        long spend12m = loyaltyOrderRepo.sumCompletedSpendSince(acc.getUserId(), since12m);
        long totalSpend = loyaltyOrderRepo.sumAllCompletedSpend(acc.getUserId());
        int orderCount = loyaltyOrderRepo.countCompletedOrders(acc.getUserId());
        Instant lastOrderAt = loyaltyOrderRepo.findLastCompletedAt(acc.getUserId()).orElse(null);

        acc.setSpend12m(spend12m);
        acc.setTotalSpend(totalSpend);
        acc.setOrderCount(orderCount);
        acc.setLastOrderAt(lastOrderAt);
        acc.setTier(calculator.calculateTier(spend12m, settings));
        acc.setUpdatedAt(now);
        accountRepo.save(acc);
    }

    private void validateRewardInput(RewardInput input) {
        String type = input.voucherType().trim().toUpperCase(Locale.ROOT);
        if (!"PERCENT".equals(type) && !"FIXED".equals(type)) {
            throw ApiException.validation("Loại voucher phần thưởng phải là PERCENT hoặc FIXED");
        }
    }

    private void applyRewardInput(RewardEntity e, RewardInput input) {
        e.setName(input.name().trim());
        e.setPointsCost(input.pointsCost());
        e.setVoucherType(input.voucherType().trim().toUpperCase(Locale.ROOT));
        e.setVoucherValue(input.voucherValue());
        e.setMaxDiscount(input.maxDiscount());
        e.setMinOrder(input.minOrder());
        e.setValidDays(input.validDays());
        e.setActive(input.active() == null || input.active());
    }

    private RewardDto toRewardDto(RewardEntity e) {
        return new RewardDto(
                e.getId(),
                e.getName(),
                e.getPointsCost(),
                e.getVoucherType(),
                e.getVoucherValue(),
                e.getMaxDiscount(),
                e.getMinOrder(),
                e.getValidDays(),
                e.isActive()
        );
    }
}
