package com.example.cafe.marketing.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.marketing.dto.MarketingDtos.*;
import com.example.cafe.marketing.entity.CampaignDeliveryEntity;
import com.example.cafe.marketing.entity.CampaignEntity;
import com.example.cafe.marketing.entity.LoyaltyAccountEntity;
import com.example.cafe.marketing.entity.VoucherEntity;
import com.example.cafe.marketing.repository.CampaignDeliveryRepository;
import com.example.cafe.marketing.repository.CampaignRepository;
import com.example.cafe.marketing.repository.LoyaltyAccountRepository;
import com.example.cafe.marketing.repository.VoucherRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class CampaignService {
    private static final Set<String> VALID_SEGMENTS = Set.of("NEW", "RETURNING", "INACTIVE", "ALL");
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final CampaignRepository campaignRepo;
    private final CampaignDeliveryRepository deliveryRepo;
    private final LoyaltyAccountRepository accountRepo;
    private final VoucherRepository voucherRepo;
    private final SettingsService settingsService;
    private final LoyaltyCalculator calculator;
    private final OutboxPublisher outboxPublisher;
    private final Clock clock;

    public CampaignService(CampaignRepository campaignRepo,
                           CampaignDeliveryRepository deliveryRepo,
                           LoyaltyAccountRepository accountRepo,
                           VoucherRepository voucherRepo,
                           SettingsService settingsService,
                           LoyaltyCalculator calculator,
                           OutboxPublisher outboxPublisher,
                           Clock clock) {
        this.campaignRepo = campaignRepo;
        this.deliveryRepo = deliveryRepo;
        this.accountRepo = accountRepo;
        this.voucherRepo = voucherRepo;
        this.settingsService = settingsService;
        this.calculator = calculator;
        this.outboxPublisher = outboxPublisher;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<CampaignDto> listCampaigns() {
        return campaignRepo.findAllByOrderByIdDesc().stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public CampaignDto createCampaign(CampaignCreateRequest req) {
        String segment = req.segment().trim().toUpperCase(Locale.ROOT);
        if (!VALID_SEGMENTS.contains(segment)) {
            throw ApiException.validation("Phân khúc không hợp lệ: " + req.segment());
        }
        if (req.voucherId() != null && !voucherRepo.existsById(req.voucherId())) {
            throw ApiException.notFound("Không tìm thấy voucher mẫu #" + req.voucherId());
        }
        Instant now = clock.instant();
        CampaignEntity entity = new CampaignEntity();
        entity.setName(req.name().trim());
        entity.setSegment(segment);
        entity.setVoucherId(req.voucherId());
        entity.setMessage(req.message().trim());
        entity.setStatus("DRAFT");
        entity.setSentCount(0);
        entity.setSentAt(null);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);

        return toDto(campaignRepo.save(entity));
    }

    @Transactional
    public CampaignDto sendCampaign(Long id) {
        CampaignEntity campaign = campaignRepo.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy chiến dịch #" + id));

        Instant now = clock.instant();
        MarketingSettingsDto settings = settingsService.getSettings();
        List<LoyaltyAccountEntity> targets = resolveTargets(campaign.getSegment(), settings.inactiveDays(), now);

        int updated = campaignRepo.markSentIfDraft(id, now, targets.size());
        if (updated == 0) {
            throw new ApiException(ErrorCode.CONFLICT, "Chiến dịch đã được gửi trước đó");
        }

        VoucherEntity templateVoucher = null;
        if (campaign.getVoucherId() != null) {
            templateVoucher = voucherRepo.findById(campaign.getVoucherId())
                    .orElseThrow(() -> ApiException.notFound("Không tìm thấy voucher mẫu #" + campaign.getVoucherId()));
        }

        for (LoyaltyAccountEntity acc : targets) {
            Long issuedVoucherId = null;
            String issuedVoucherCode = null;
            if (templateVoucher != null) {
                VoucherEntity personal = issuePersonalVoucher(templateVoucher, campaign.getId(), acc.getUserId(), now);
                issuedVoucherId = personal.getId();
                issuedVoucherCode = personal.getCode();
            }

            CampaignDeliveryEntity delivery = new CampaignDeliveryEntity();
            delivery.setCampaignId(campaign.getId());
            delivery.setUserId(acc.getUserId());
            delivery.setVoucherId(issuedVoucherId);
            delivery.setVoucherCode(issuedVoucherCode);
            delivery.setDeliveredAt(now);
            deliveryRepo.save(delivery);

            EventPayloads.CampaignDeliveryPayload payload = new EventPayloads.CampaignDeliveryPayload(
                    campaign.getId(),
                    acc.getUserId(),
                    campaign.getName(),
                    campaign.getMessage(),
                    issuedVoucherId
            );
            outboxPublisher.enqueue(
                    Topics.CAMPAIGN_EVENTS,
                    String.valueOf(acc.getUserId()),
                    EventPayloads.CAMPAIGN_DELIVERY,
                    payload
            );
        }

        return new CampaignDto(
                campaign.getId(),
                campaign.getName(),
                campaign.getSegment(),
                campaign.getVoucherId(),
                campaign.getMessage(),
                "SENT",
                targets.size(),
                TimeUtil.toVn(now)
        );
    }

    public List<LoyaltyAccountEntity> resolveTargets(String segment, int inactiveDays, Instant now) {
        String seg = segment.trim().toUpperCase(Locale.ROOT);
        List<LoyaltyAccountEntity> all = accountRepo.findAll();
        if ("ALL".equals(seg)) {
            return all;
        }
        return all.stream()
                .filter(acc -> calculator.classifySegment(
                        acc.getOrderCount(), acc.getLastOrderAt(), inactiveDays, now).name().equals(seg))
                .toList();
    }

    private VoucherEntity issuePersonalVoucher(VoucherEntity template, Long campaignId, Long userId, Instant now) {
        VoucherEntity copy = new VoucherEntity();
        copy.setCode(generatePersonalCode(campaignId, userId));
        copy.setName(template.getName());
        copy.setType(template.getType());
        copy.setVoucherValue(template.getVoucherValue());
        copy.setMaxDiscount(template.getMaxDiscount());
        copy.setMinOrder(template.getMinOrder());
        copy.setStartAt(template.getStartAt());
        copy.setEndAt(template.getEndAt());
        copy.setTimeWindowFrom(template.getTimeWindowFrom());
        copy.setTimeWindowTo(template.getTimeWindowTo());
        copy.setWeekdaysJson(template.getWeekdaysJson());
        copy.setChannelsJson(template.getChannelsJson());
        copy.setMinTier(template.getMinTier());
        copy.setUsageLimit(1);
        copy.setPerUserLimit(1);
        copy.setUsedCount(0);
        copy.setOwnerUserId(userId);
        copy.setActive(true);
        copy.setCreatedAt(now);
        copy.setUpdatedAt(now);
        return voucherRepo.save(copy);
    }

    private static String generatePersonalCode(Long campaignId, Long userId) {
        StringBuilder sb = new StringBuilder();
        sb.append("CMP").append(campaignId).append("-").append(userId).append("-");
        for (int i = 0; i < 4; i++) {
            sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        }
        String code = sb.toString();
        return code.length() > 40 ? code.substring(0, 40) : code;
    }

    private CampaignDto toDto(CampaignEntity c) {
        return new CampaignDto(
                c.getId(),
                c.getName(),
                c.getSegment(),
                c.getVoucherId(),
                c.getMessage(),
                c.getStatus(),
                c.getSentCount(),
                TimeUtil.toVn(c.getSentAt())
        );
    }
}
