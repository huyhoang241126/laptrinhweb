package com.example.cafe.marketing.service;

import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.PageResponse;
import com.example.cafe.marketing.dto.MarketingDtos.*;
import com.example.cafe.marketing.entity.LoyaltyAccountEntity;
import com.example.cafe.marketing.repository.LoyaltyAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
public class CrmService {
    private final LoyaltyAccountRepository accountRepo;
    private final SettingsService settingsService;
    private final LoyaltyCalculator calculator;
    private final Clock clock;

    public CrmService(LoyaltyAccountRepository accountRepo,
                      SettingsService settingsService,
                      LoyaltyCalculator calculator,
                      Clock clock) {
        this.accountRepo = accountRepo;
        this.settingsService = settingsService;
        this.calculator = calculator;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<CustomerStatDto> listCustomers(String segment,
                                                       MemberTier tier,
                                                       String q,
                                                       int page,
                                                       int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        int safePage = Math.max(page, 0);
        MarketingSettingsDto settings = settingsService.getSettings();
        Instant now = clock.instant();
        String query = q == null ? null : q.trim().toLowerCase(Locale.ROOT);
        String segFilter = (segment == null || segment.isBlank() || "ALL".equalsIgnoreCase(segment))
                ? null
                : segment.trim().toUpperCase(Locale.ROOT);

        List<CustomerStatDto> filtered = accountRepo.findAll().stream()
                .map(acc -> toCustomerStat(acc, settings.inactiveDays(), now))
                .filter(c -> segFilter == null || c.segment().equals(segFilter))
                .filter(c -> tier == null || c.tier() == tier)
                .filter(c -> query == null || query.isBlank()
                        || (c.name() != null && c.name().toLowerCase(Locale.ROOT).contains(query))
                        || (c.phone() != null && c.phone().toLowerCase(Locale.ROOT).contains(query)))
                .sorted(Comparator.comparingLong(CustomerStatDto::totalSpend).reversed()
                        .thenComparingLong(CustomerStatDto::userId))
                .toList();

        int from = Math.min(safePage * safeSize, filtered.size());
        int to = Math.min(from + safeSize, filtered.size());
        return PageResponse.of(filtered.subList(from, to), safePage, safeSize, filtered.size());
    }

    @Transactional(readOnly = true)
    public List<SegmentSummaryDto> getSegments() {
        MarketingSettingsDto settings = settingsService.getSettings();
        Instant now = clock.instant();
        List<LoyaltyAccountEntity> all = accountRepo.findAll();

        long newCount = 0;
        long returningCount = 0;
        long inactiveCount = 0;
        for (LoyaltyAccountEntity acc : all) {
            CustomerSegment seg = calculator.classifySegment(
                    acc.getOrderCount(), acc.getLastOrderAt(), settings.inactiveDays(), now);
            switch (seg) {
                case NEW -> newCount++;
                case RETURNING -> returningCount++;
                case INACTIVE -> inactiveCount++;
            }
        }
        return List.of(
                new SegmentSummaryDto(CustomerSegment.NEW.name(), newCount),
                new SegmentSummaryDto(CustomerSegment.RETURNING.name(), returningCount),
                new SegmentSummaryDto(CustomerSegment.INACTIVE.name(), inactiveCount),
                new SegmentSummaryDto("ALL", all.size())
        );
    }

    private CustomerStatDto toCustomerStat(LoyaltyAccountEntity acc, int inactiveDays, Instant now) {
        CustomerSegment seg = calculator.classifySegment(
                acc.getOrderCount(), acc.getLastOrderAt(), inactiveDays, now);
        String name = (acc.getCustomerName() != null && !acc.getCustomerName().isBlank())
                ? acc.getCustomerName()
                : ("Khách #" + acc.getUserId());
        return new CustomerStatDto(
                acc.getUserId(),
                name,
                acc.getCustomerPhone(),
                acc.getTier(),
                acc.getOrderCount(),
                acc.getTotalSpend(),
                TimeUtil.toVn(acc.getLastOrderAt()),
                seg.name()
        );
    }
}
