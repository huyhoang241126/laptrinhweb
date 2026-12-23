package com.example.cafe.marketing;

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
import com.example.cafe.marketing.service.CampaignService;
import com.example.cafe.marketing.service.LoyaltyCalculator;
import com.example.cafe.marketing.service.OutboxPublisher;
import com.example.cafe.marketing.service.SettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CampaignServiceTest {

    @Mock
    private CampaignRepository campaignRepo;

    @Mock
    private CampaignDeliveryRepository deliveryRepo;

    @Mock
    private LoyaltyAccountRepository accountRepo;

    @Mock
    private VoucherRepository voucherRepo;

    @Mock
    private SettingsService settingsService;

    @Mock
    private OutboxPublisher outboxPublisher;

    private LoyaltyCalculator calculator;
    private Clock fixedClock;
    private CampaignService campaignService;

    @BeforeEach
    void setUp() {
        calculator = new LoyaltyCalculator();
        fixedClock = Clock.fixed(Instant.parse("2026-12-21T03:00:00Z"), TimeUtil.VN_ZONE);
        campaignService = new CampaignService(
                campaignRepo, deliveryRepo, accountRepo, voucherRepo,
                settingsService, calculator, outboxPublisher, fixedClock);
    }

    @Test
    void sendingCampaignTwiceEmitsEventsOnceAndThrows409ConflictOnSecondCall() {
        Instant now = fixedClock.instant();
        CampaignEntity campaign = new CampaignEntity();
        campaign.setId(10L);
        campaign.setName("Ưu đãi cuối năm");
        campaign.setSegment("ALL");
        campaign.setVoucherId(5L);
        campaign.setMessage("Tặng bạn voucher giảm 20%");
        campaign.setStatus("DRAFT");
        campaign.setCreatedAt(now);
        campaign.setUpdatedAt(now);

        VoucherEntity template = new VoucherEntity();
        template.setId(5L);
        template.setCode("TEMPLATE20");
        template.setName("Giảm 20%");
        template.setType("PERCENT");
        template.setVoucherValue(20);
        template.setMaxDiscount(50_000L);
        template.setMinOrder(50_000L);
        template.setStartAt(now.minus(1, ChronoUnit.DAYS));
        template.setEndAt(now.plus(30, ChronoUnit.DAYS));

        LoyaltyAccountEntity user1 = account(101L, 3, now.minus(5, ChronoUnit.DAYS));
        LoyaltyAccountEntity user2 = account(102L, 1, now.minus(2, ChronoUnit.DAYS));

        when(campaignRepo.findById(10L)).thenReturn(Optional.of(campaign));
        when(settingsService.getSettings()).thenReturn(MarketingSettingsDto.defaults());
        when(accountRepo.findAll()).thenReturn(List.of(user1, user2));
        // 1st call updates 1 row (DRAFT -> SENT), 2nd call updates 0 rows
        when(campaignRepo.markSentIfDraft(eq(10L), eq(now), eq(2))).thenReturn(1, 0);
        when(voucherRepo.findById(5L)).thenReturn(Optional.of(template));

        AtomicLong voucherSeq = new AtomicLong(500L);
        when(voucherRepo.save(any(VoucherEntity.class))).thenAnswer(inv -> {
            VoucherEntity v = inv.getArgument(0);
            v.setId(voucherSeq.incrementAndGet());
            return v;
        });

        // 1st send -> succeeds
        CampaignDto sent = campaignService.sendCampaign(10L);
        assertThat(sent.status()).isEqualTo("SENT");
        assertThat(sent.sentCount()).isEqualTo(2);
        assertThat(sent.sentAt()).isNotNull();

        verify(voucherRepo, times(2)).save(any(VoucherEntity.class));
        verify(deliveryRepo, times(2)).save(any(CampaignDeliveryEntity.class));

        ArgumentCaptor<EventPayloads.CampaignDeliveryPayload> payloadCaptor =
                ArgumentCaptor.forClass(EventPayloads.CampaignDeliveryPayload.class);
        verify(outboxPublisher, times(2)).enqueue(
                eq(Topics.CAMPAIGN_EVENTS),
                anyString(),
                eq(EventPayloads.CAMPAIGN_DELIVERY),
                payloadCaptor.capture()
        );
        assertThat(payloadCaptor.getAllValues())
                .extracting(EventPayloads.CampaignDeliveryPayload::userId)
                .containsExactlyInAnyOrder(101L, 102L);
        assertThat(payloadCaptor.getAllValues())
                .allSatisfy(p -> assertThat(p.voucherId()).isNotNull());

        // 2nd send -> 409 CONFLICT, no extra events/vouchers/deliveries
        assertThatThrownBy(() -> campaignService.sendCampaign(10L))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(409);
                    assertThat(apiEx.getCode()).isEqualTo(ErrorCode.CONFLICT);
                });

        verify(voucherRepo, times(2)).save(any(VoucherEntity.class));
        verify(deliveryRepo, times(2)).save(any(CampaignDeliveryEntity.class));
        verify(outboxPublisher, times(2)).enqueue(anyString(), anyString(), anyString(), any());
    }

    @Test
    void segmentClassificationRespectsInactiveDaysBoundary() {
        Instant now = fixedClock.instant();
        int inactiveDays = 30;

        // Exactly 30 days ago (<= inactiveDays) with 2 orders -> RETURNING
        LoyaltyAccountEntity exactBoundaryReturning = account(1L, 2, now.minus(30, ChronoUnit.DAYS));
        // 30 days + 1 second ago (> inactiveDays) with 5 orders -> INACTIVE
        LoyaltyAccountEntity justOverBoundaryInactive = account(2L, 5, now.minus(30, ChronoUnit.DAYS).minusSeconds(1));
        // 1 order 10 days ago -> NEW
        LoyaltyAccountEntity recentNew = account(3L, 1, now.minus(10, ChronoUnit.DAYS));
        // 0 orders, never ordered -> NEW
        LoyaltyAccountEntity zeroOrderNew = account(4L, 0, null);

        when(accountRepo.findAll()).thenReturn(List.of(
                exactBoundaryReturning, justOverBoundaryInactive, recentNew, zeroOrderNew));

        List<LoyaltyAccountEntity> inactiveTargets = campaignService.resolveTargets("INACTIVE", inactiveDays, now);
        assertThat(inactiveTargets).extracting(LoyaltyAccountEntity::getUserId).containsExactly(2L);

        List<LoyaltyAccountEntity> returningTargets = campaignService.resolveTargets("RETURNING", inactiveDays, now);
        assertThat(returningTargets).extracting(LoyaltyAccountEntity::getUserId).containsExactly(1L);

        List<LoyaltyAccountEntity> newTargets = campaignService.resolveTargets("NEW", inactiveDays, now);
        assertThat(newTargets).extracting(LoyaltyAccountEntity::getUserId).containsExactlyInAnyOrder(3L, 4L);

        List<LoyaltyAccountEntity> allTargets = campaignService.resolveTargets("ALL", inactiveDays, now);
        assertThat(allTargets).hasSize(4);
    }

    private static LoyaltyAccountEntity account(Long userId, int orderCount, Instant lastOrderAt) {
        LoyaltyAccountEntity acc = new LoyaltyAccountEntity();
        acc.setUserId(userId);
        acc.setCustomerName("Khách " + userId);
        acc.setOrderCount(orderCount);
        acc.setLastOrderAt(lastOrderAt);
        acc.setTier(MemberTier.MEMBER);
        return acc;
    }
}
