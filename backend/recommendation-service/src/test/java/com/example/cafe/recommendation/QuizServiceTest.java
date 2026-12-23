package com.example.cafe.recommendation;

import com.cafe.common.web.AuthContext;
import com.example.cafe.recommendation.client.ProductClient;
import com.example.cafe.recommendation.client.ProductClient.ProductQueryRequest;
import com.example.cafe.recommendation.client.ProductClient.ProductSummaryDto;
import com.example.cafe.recommendation.dto.QuizDtos.QuizResult;
import com.example.cafe.recommendation.dto.QuizDtos.TasteProfile;
import com.example.cafe.recommendation.service.QuizService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QuizServiceTest {

    @Mock
    private ProductClient productClient;

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOps;

    private ObjectMapper objectMapper;
    private QuizService quizService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        quizService = new QuizService(productClient, redisTemplate, objectMapper);
    }

    @Test
    void twoDifferentAnswerSetsProduceDifferentTasteProfiles() {
        TasteProfile boldProfile = quizService.computeTasteProfile(Map.of(
                "q_flavor", "bold",
                "q_caffeine", "high",
                "q_sweetness", "low",
                "q_milk", "no"
        ));

        TasteProfile creamyProfile = quizService.computeTasteProfile(Map.of(
                "q_flavor", "creamy",
                "q_caffeine", "none",
                "q_sweetness", "high",
                "q_milk", "yes"
        ));

        assertThat(boldProfile).isNotEqualTo(creamyProfile);
        assertThat(boldProfile.flavors()).containsExactly("ROASTY", "CHOCOLATEY");
        assertThat(boldProfile.caffeine()).isEqualTo("HIGH");
        assertThat(boldProfile.sweetness()).isEqualTo("LOW");
        assertThat(boldProfile.milk()).isFalse();

        assertThat(creamyProfile.flavors()).containsExactly("CREAMY", "CARAMEL");
        assertThat(creamyProfile.caffeine()).isEqualTo("NONE");
        assertThat(creamyProfile.sweetness()).isEqualTo("HIGH");
        assertThat(creamyProfile.milk()).isTrue();
    }

    @Test
    void filtersUnavailableProductsAndCapsAt6InStableOrder() {
        when(productClient.query(any(ProductQueryRequest.class))).thenReturn(List.of(
                summary(1L, true),
                summary(2L, false), // unavailable -> filtered out
                summary(3L, true),
                summary(4L, true),
                summary(5L, false), // unavailable -> filtered out
                summary(6L, true),
                summary(7L, true),
                summary(8L, true),
                summary(9L, true),  // 7th available -> capped at 6
                summary(10L, true)
        ));

        AuthContext customer = new AuthContext(55L, "CUSTOMER", Set.of(), 1L, null, null);
        QuizResult result = quizService.evaluateAndRecommend(
                Map.of("q_flavor", "fruity", "q_caffeine", "none", "q_sweetness", "medium", "q_milk", "no"),
                customer
        );

        assertThat(result.products())
                .hasSize(6)
                .extracting(ProductSummaryDto::id)
                .containsExactly(1L, 3L, 4L, 6L, 7L, 8L);

        // Customer profile saved to Redis with 90-day TTL
        verify(valueOps).set(eq("quiz:profile:55"), anyString(), eq(Duration.ofDays(90)));
    }

    @Test
    void guestOrAnonymousDoesNotPersistTasteProfileInRedis() {
        when(productClient.query(any(ProductQueryRequest.class))).thenReturn(List.of(summary(1L, true)));

        AuthContext guest = new AuthContext(null, "GUEST", Set.of(), 1L, 3L, "sess-1");
        QuizResult guestResult = quizService.evaluateAndRecommend(
                Map.of("q_flavor", "herbal", "q_caffeine", "low", "q_sweetness", "low", "q_milk", "no"),
                guest
        );
        assertThat(guestResult.products()).hasSize(1);

        AuthContext anonymous = AuthContext.anonymous(1L);
        quizService.evaluateAndRecommend(
                Map.of("q_flavor", "bold", "q_caffeine", "high", "q_sweetness", "low", "q_milk", "no"),
                anonymous
        );

        verify(valueOps, never()).set(anyString(), anyString(), any(Duration.class));
    }

    private static ProductSummaryDto summary(Long id, boolean available) {
        return new ProductSummaryDto(
                id,
                "Drink " + id,
                "drink-" + id,
                "Desc",
                null,
                1L,
                45000L,
                List.of(),
                List.of("ROASTY"),
                50,
                available,
                available ? null : "OUT_OF_STOCK",
                4.5,
                12
        );
    }
}
