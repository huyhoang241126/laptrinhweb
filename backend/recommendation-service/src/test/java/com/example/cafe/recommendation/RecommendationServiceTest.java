package com.example.cafe.recommendation;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.example.cafe.recommendation.client.ProductClient;
import com.example.cafe.recommendation.client.ProductClient.ProductSummaryDto;
import com.example.cafe.recommendation.client.ProductClient.SummariesRequest;
import com.example.cafe.recommendation.config.EurekaMetadataConfig;
import com.example.cafe.recommendation.config.RecommendationExceptionHandler;
import com.example.cafe.recommendation.controller.QuizController;
import com.example.cafe.recommendation.service.QuizService;
import com.example.cafe.recommendation.service.RecommendationKafkaListener;
import com.example.cafe.recommendation.service.RecommendationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.DefaultTypedTuple;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class RecommendationServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOps;

    @Mock
    private ZSetOperations<String, String> zSetOps;

    @Mock
    private ProductClient productClient;

    private Clock fixedClock;
    private RecommendationService recommendationService;
    private RecommendationKafkaListener kafkaListener;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        // 2026-12-20 10:00:00 +07:00
        fixedClock = Clock.fixed(Instant.parse("2026-12-20T03:00:00Z"), TimeUtil.VN_ZONE);
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        lenient().when(redisTemplate.opsForZSet()).thenReturn(zSetOps);

        recommendationService = new RecommendationService(redisTemplate, productClient, fixedClock);
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        kafkaListener = new RecommendationKafkaListener(recommendationService, objectMapper);
    }

    @Test
    void orderCreatedUpdatesPopularAndUserZsetsWithTtlAndVnDate() throws Exception {
        // 2026-12-20T18:30:00Z -> 2026-12-21T01:30:00+07:00 => reco:popular:20261221
        OffsetDateTime occurredAtUtc = OffsetDateTime.of(2026, 12, 20, 18, 30, 0, 0, ZoneOffset.UTC);
        EventEnvelope<Map<String, Object>> envelope = new EventEnvelope<>(
                "evt-100",
                EventPayloads.ORDER_CREATED,
                1,
                occurredAtUtc,
                "trace-1",
                "order-service",
                Map.of(
                        "id", 55L,
                        "customerId", 42L,
                        "items", List.of(
                                Map.of("productId", 10L, "quantity", 2),
                                Map.of("productId", 20L, "quantity", 1)
                        )
                )
        );
        when(valueOps.setIfAbsent("evt:recommendation:evt-100", "1", Duration.ofDays(7))).thenReturn(true);

        kafkaListener.onOrderEvent(objectMapper.writeValueAsString(envelope));

        verify(valueOps).setIfAbsent("evt:recommendation:evt-100", "1", Duration.ofDays(7));
        verify(zSetOps).incrementScore("reco:popular:20261221", "10", 2.0);
        verify(zSetOps).incrementScore("reco:popular:20261221", "20", 1.0);
        verify(redisTemplate).expire("reco:popular:20261221", Duration.ofDays(10));

        verify(zSetOps).incrementScore("reco:user:42", "10", 2.0);
        verify(zSetOps).incrementScore("reco:user:42", "20", 1.0);
        verify(redisTemplate).expire("reco:user:42", Duration.ofDays(90));
    }

    @Test
    void orderCreatedWithoutCustomerIdOnlyUpdatesPopularZset() throws Exception {
        EventEnvelope<Map<String, Object>> envelope = new EventEnvelope<>(
                "evt-guest",
                EventPayloads.ORDER_CREATED,
                1,
                OffsetDateTime.now(fixedClock),
                "trace-2",
                "order-service",
                Map.of(
                        "id", 56L,
                        "items", List.of(Map.of("productId", 11L, "quantity", 3))
                )
        );
        when(valueOps.setIfAbsent("evt:recommendation:evt-guest", "1", Duration.ofDays(7))).thenReturn(true);

        kafkaListener.onOrderEvent(objectMapper.writeValueAsString(envelope));

        verify(zSetOps).incrementScore("reco:popular:20261220", "11", 3.0);
        verify(redisTemplate).expire("reco:popular:20261220", Duration.ofDays(10));
        verify(redisTemplate, never()).expire(eq("reco:user:null"), any());
    }

    @Test
    void duplicateEventIdIsSkippedIdempotently() throws Exception {
        EventEnvelope<Map<String, Object>> envelope = new EventEnvelope<>(
                "evt-dup",
                EventPayloads.ORDER_CREATED,
                1,
                OffsetDateTime.now(fixedClock),
                "trace-3",
                "order-service",
                Map.of(
                        "id", 57L,
                        "customerId", 7L,
                        "items", List.of(Map.of("productId", 10L, "quantity", 5))
                )
        );
        when(valueOps.setIfAbsent("evt:recommendation:evt-dup", "1", Duration.ofDays(7))).thenReturn(false);

        kafkaListener.onOrderEvent(objectMapper.writeValueAsString(envelope));

        verify(zSetOps, never()).incrementScore(anyString(), anyString(), anyDouble());
        verify(redisTemplate, never()).expire(anyString(), any());
    }

    @Test
    void orderStatusChangedCompletedWithItemsUpdatesZsets() throws Exception {
        EventEnvelope<Map<String, Object>> envelope = new EventEnvelope<>(
                "evt-comp",
                EventPayloads.ORDER_STATUS_CHANGED,
                1,
                OffsetDateTime.now(fixedClock),
                "trace-4",
                "order-service",
                Map.of(
                        "orderId", 58L,
                        "to", "COMPLETED",
                        "customerId", 99L,
                        "items", List.of(Map.of("productId", 30L, "quantity", 2))
                )
        );
        when(valueOps.setIfAbsent("evt:recommendation:evt-comp", "1", Duration.ofDays(7))).thenReturn(true);

        kafkaListener.onOrderEvent(objectMapper.writeValueAsString(envelope));

        verify(zSetOps).incrementScore("reco:popular:20261220", "30", 2.0);
        verify(zSetOps).incrementScore("reco:user:99", "30", 2.0);
    }

    @Test
    void popularAggregates7DaysFiltersUnavailableAndCategory() {
        when(zSetOps.reverseRangeWithScores("reco:popular:20261220", 0, -1))
                .thenReturn(Set.of(
                        new DefaultTypedTuple<>("1", 5.0),
                        new DefaultTypedTuple<>("2", 10.0),
                        new DefaultTypedTuple<>("3", 8.0)
                ));
        when(zSetOps.reverseRangeWithScores("reco:popular:20261219", 0, -1))
                .thenReturn(Set.of(
                        new DefaultTypedTuple<>("1", 7.0) // total 12.0 > 10.0
                ));

        when(productClient.summaries(any(SummariesRequest.class))).thenReturn(List.of(
                summary(1L, 100L, true),
                summary(2L, 100L, false), // unavailable -> must be filtered out
                summary(3L, 200L, true)
        ));

        List<ProductSummaryDto> all = recommendationService.getPopular(8, null);
        assertThat(all).extracting(ProductSummaryDto::id).containsExactly(1L, 3L);

        List<ProductSummaryDto> cat100 = recommendationService.getPopular(8, 100L);
        assertThat(cat100).extracting(ProductSummaryDto::id).containsExactly(1L);
    }

    @Test
    void fallbackReturnsEmptyListWhenProductServiceFails() {
        when(zSetOps.reverseRangeWithScores("reco:popular:20261220", 0, -1))
                .thenReturn(Set.of(new DefaultTypedTuple<>("1", 5.0)));
        when(zSetOps.reverseRange("reco:user:42", 0, 99))
                .thenReturn(new LinkedHashSet<>(List.of("1")));
        when(productClient.summaries(any(SummariesRequest.class)))
                .thenThrow(new RuntimeException("Connection refused"));

        assertThat(recommendationService.getPopular(8, null)).isEmpty();
        assertThat(recommendationService.getForYou(42L, 8)).isEmpty();
        assertThat(recommendationService.getSimilar(99L, 4)).isEmpty();
    }

    @Test
    void forYouUsesUserHistoryAndFallsBackToPopularWhenEmpty() {
        when(zSetOps.reverseRange("reco:user:42", 0, 99))
                .thenReturn(new LinkedHashSet<>(List.of("5", "6")));
        when(productClient.summaries(new SummariesRequest(List.of(5L, 6L))))
                .thenReturn(List.of(summary(5L, 1L, true), summary(6L, 1L, false)));

        List<ProductSummaryDto> forUser42 = recommendationService.getForYou(42L, 8);
        assertThat(forUser42).extracting(ProductSummaryDto::id).containsExactly(5L);

        // User 99 has no history -> fallback to popular
        when(zSetOps.reverseRange("reco:user:99", 0, 99)).thenReturn(Set.of());
        when(zSetOps.reverseRangeWithScores("reco:popular:20261220", 0, -1))
                .thenReturn(Set.of(new DefaultTypedTuple<>("7", 4.0)));
        when(productClient.summaries(new SummariesRequest(List.of(7L))))
                .thenReturn(List.of(summary(7L, 1L, true)));

        List<ProductSummaryDto> forUser99 = recommendationService.getForYou(99L, 8);
        assertThat(forUser99).extracting(ProductSummaryDto::id).containsExactly(7L);
    }

    @Test
    void similarExcludesRequestedProductId() {
        when(zSetOps.reverseRangeWithScores("reco:popular:20261220", 0, -1))
                .thenReturn(Set.of(
                        new DefaultTypedTuple<>("1", 10.0),
                        new DefaultTypedTuple<>("2", 8.0),
                        new DefaultTypedTuple<>("3", 6.0)
                ));
        when(productClient.summaries(new SummariesRequest(List.of(2L, 3L))))
                .thenReturn(List.of(summary(2L, 1L, true), summary(3L, 1L, true)));

        List<ProductSummaryDto> similar = recommendationService.getSimilar(1L, 4);
        assertThat(similar).extracting(ProductSummaryDto::id).containsExactly(2L, 3L);
    }

    @Test
    void quizReturns503FeatureUnavailableWhenTier1() throws Exception {
        QuizService quizService = new QuizService(productClient, redisTemplate, objectMapper);
        QuizController quizController = new QuizController(1, quizService);

        assertThatThrownBy(quizController::getQuiz)
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(503);
                    assertThat(apiEx.getCode()).isEqualTo(ErrorCode.FEATURE_UNAVAILABLE);
                });

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(quizController)
                .setControllerAdvice(new RecommendationExceptionHandler(fixedClock))
                .build();

        mockMvc.perform(get("/api/quiz"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("FEATURE_UNAVAILABLE"));

        mockMvc.perform(post("/api/quiz/answers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("FEATURE_UNAVAILABLE"));
    }

    @Test
    void eurekaFeaturesEmptyBelowTier3AndQuizAtTier3() {
        assertThat(EurekaMetadataConfig.featuresForTier(1)).isEmpty();
        assertThat(EurekaMetadataConfig.featuresForTier(2)).isEmpty();
        assertThat(EurekaMetadataConfig.featuresForTier(3)).isEqualTo("quiz");
    }

    private static ProductSummaryDto summary(Long id, Long categoryId, boolean available) {
        return new ProductSummaryDto(
                id,
                "Product " + id,
                "product-" + id,
                "Desc",
                null,
                categoryId,
                35000L,
                List.of(),
                List.of(),
                50,
                available,
                available ? null : "OUT_OF_STOCK",
                4.8,
                10
        );
    }
}
