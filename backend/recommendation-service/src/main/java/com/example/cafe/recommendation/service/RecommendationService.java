package com.example.cafe.recommendation.service;

import com.cafe.common.util.TimeUtil;
import com.example.cafe.recommendation.client.ProductClient;
import com.example.cafe.recommendation.client.ProductClient.ProductSummaryDto;
import com.example.cafe.recommendation.client.ProductClient.SummariesRequest;
import com.example.cafe.recommendation.config.CacheConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class RecommendationService {

    private static final Logger log = LoggerFactory.getLogger(RecommendationService.class);

    public static final String POPULAR_KEY_PREFIX = "reco:popular:";
    public static final String USER_KEY_PREFIX = "reco:user:";
    public static final String EVENT_KEY_PREFIX = "evt:recommendation:";

    public static final Duration EVENT_TTL = Duration.ofDays(7);
    public static final Duration POPULAR_TTL = Duration.ofDays(10);
    public static final Duration USER_TTL = Duration.ofDays(90);
    public static final int POPULAR_WINDOW_DAYS = 7;

    private static final int MAX_LIMIT = 50;
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");

    public record OrderItemQuantity(Long productId, int quantity) {}

    private final StringRedisTemplate redisTemplate;
    private final ProductClient productClient;
    private final Clock clock;

    public RecommendationService(StringRedisTemplate redisTemplate,
                                 ProductClient productClient,
                                 Clock clock) {
        this.redisTemplate = redisTemplate;
        this.productClient = productClient;
        this.clock = clock;
    }

    /**
     * Cập nhật điểm bán chạy theo ngày (Asia/Ho_Chi_Minh) và theo người dùng,
     * đảm bảo idempotent qua Redis SET NX evt:recommendation:{eventId} TTL 7 ngày.
     */
    public boolean recordOrderItems(String eventId,
                                    OffsetDateTime occurredAt,
                                    Long customerId,
                                    List<OrderItemQuantity> items) {
        if (eventId == null || eventId.isBlank()) {
            log.warn("Skipping recommendation update without eventId");
            return false;
        }
        String eventKey = EVENT_KEY_PREFIX + eventId;
        Boolean isNew = redisTemplate.opsForValue().setIfAbsent(eventKey, "1", EVENT_TTL);
        if (Boolean.FALSE.equals(isNew)) {
            log.debug("Duplicate order event skipped for recommendation: eventId={}", eventId);
            return false;
        }

        if (items == null || items.isEmpty()) {
            return true;
        }

        LocalDate vnDate = occurredAt != null
                ? occurredAt.atZoneSameInstant(TimeUtil.VN_ZONE).toLocalDate()
                : LocalDate.now(clock.withZone(TimeUtil.VN_ZONE));
        String popularKey = POPULAR_KEY_PREFIX + DATE_FORMATTER.format(vnDate);
        String userKey = customerId != null ? USER_KEY_PREFIX + customerId : null;

        boolean updated = false;
        for (OrderItemQuantity item : items) {
            if (item == null || item.productId() == null || item.quantity() <= 0) {
                continue;
            }
            String member = String.valueOf(item.productId());
            redisTemplate.opsForZSet().incrementScore(popularKey, member, item.quantity());
            if (userKey != null) {
                redisTemplate.opsForZSet().incrementScore(userKey, member, item.quantity());
            }
            updated = true;
        }

        if (updated) {
            redisTemplate.expire(popularKey, POPULAR_TTL);
            if (userKey != null) {
                redisTemplate.expire(userKey, USER_TTL);
            }
        }
        return true;
    }

    @Cacheable(
            cacheNames = CacheConfig.POPULAR_CACHE,
            key = "(#categoryId == null ? 'all' : #categoryId) + ':' + #limit",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<ProductSummaryDto> getPopular(int limit, Long categoryId) {
        int effectiveLimit = normalizeLimit(limit, 8);
        List<Long> rankedIds = getPopularProductIds();
        return fetchAndFilterSummaries(rankedIds, categoryId, null, effectiveLimit);
    }

    public List<ProductSummaryDto> getForYou(Long userId, int limit) {
        int effectiveLimit = normalizeLimit(limit, 8);
        List<Long> rankedIds = userId != null ? getUserProductIds(userId) : List.of();
        if (rankedIds.isEmpty()) {
            rankedIds = getPopularProductIds();
        }
        return fetchAndFilterSummaries(rankedIds, null, null, effectiveLimit);
    }

    public List<ProductSummaryDto> getSimilar(Long productId, int limit) {
        int effectiveLimit = normalizeLimit(limit, 4);
        List<Long> rankedIds = getPopularProductIds();
        return fetchAndFilterSummaries(rankedIds, null, productId, effectiveLimit);
    }

    List<Long> getPopularProductIds() {
        LocalDate today = LocalDate.now(clock.withZone(TimeUtil.VN_ZONE));
        Map<Long, Double> scores = new HashMap<>();
        try {
            for (int i = 0; i < POPULAR_WINDOW_DAYS; i++) {
                String key = POPULAR_KEY_PREFIX + DATE_FORMATTER.format(today.minusDays(i));
                Set<ZSetOperations.TypedTuple<String>> tuples =
                        redisTemplate.opsForZSet().reverseRangeWithScores(key, 0, -1);
                if (tuples == null || tuples.isEmpty()) {
                    continue;
                }
                for (ZSetOperations.TypedTuple<String> tuple : tuples) {
                    if (tuple == null || tuple.getValue() == null || tuple.getScore() == null) {
                        continue;
                    }
                    Long productId = parseProductId(tuple.getValue());
                    if (productId != null) {
                        scores.merge(productId, tuple.getScore(), Double::sum);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to read popular scores from Redis: {}", e.getMessage());
            return List.of();
        }

        return scores.entrySet().stream()
                .sorted(Comparator.<Map.Entry<Long, Double>>comparingDouble(Map.Entry::getValue).reversed()
                        .thenComparingLong(Map.Entry::getKey))
                .map(Map.Entry::getKey)
                .toList();
    }

    List<Long> getUserProductIds(Long userId) {
        String key = USER_KEY_PREFIX + userId;
        try {
            Set<String> members = redisTemplate.opsForZSet().reverseRange(key, 0, 99);
            if (members == null || members.isEmpty()) {
                return List.of();
            }
            List<Long> ids = new ArrayList<>(members.size());
            for (String member : members) {
                Long productId = parseProductId(member);
                if (productId != null) {
                    ids.add(productId);
                }
            }
            return ids;
        } catch (Exception e) {
            log.warn("Failed to read user recommendation scores from Redis for userId={}: {}", userId, e.getMessage());
            return List.of();
        }
    }

    private List<ProductSummaryDto> fetchAndFilterSummaries(List<Long> rankedIds,
                                                            Long categoryId,
                                                            Long excludeProductId,
                                                            int limit) {
        if (rankedIds == null || rankedIds.isEmpty()) {
            return List.of();
        }
        List<Long> candidateIds = rankedIds.stream()
                .filter(id -> id != null && !id.equals(excludeProductId))
                .toList();
        if (candidateIds.isEmpty()) {
            return List.of();
        }

        List<ProductSummaryDto> summaries;
        try {
            summaries = productClient.summaries(new SummariesRequest(candidateIds));
        } catch (Exception e) {
            log.warn("product-service unavailable when fetching summaries for recommendations: {}", e.getMessage());
            return List.of();
        }

        if (summaries == null || summaries.isEmpty()) {
            return List.of();
        }

        Map<Long, ProductSummaryDto> byId = new HashMap<>(summaries.size());
        for (ProductSummaryDto summary : summaries) {
            if (summary != null && summary.id() != null) {
                byId.put(summary.id(), summary);
            }
        }

        List<ProductSummaryDto> result = new ArrayList<>(Math.min(limit, candidateIds.size()));
        for (Long id : candidateIds) {
            ProductSummaryDto summary = byId.get(id);
            if (summary == null || !summary.available()) {
                continue;
            }
            if (categoryId != null && !categoryId.equals(summary.categoryId())) {
                continue;
            }
            result.add(summary);
            if (result.size() >= limit) {
                break;
            }
        }
        return result;
    }

    private static int normalizeLimit(int limit, int defaultLimit) {
        if (limit <= 0) {
            return defaultLimit;
        }
        return Math.min(limit, MAX_LIMIT);
    }

    private static Long parseProductId(String raw) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
