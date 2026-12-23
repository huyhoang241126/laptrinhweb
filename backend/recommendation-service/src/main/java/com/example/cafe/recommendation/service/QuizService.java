package com.example.cafe.recommendation.service;

import com.cafe.common.web.AuthContext;
import com.example.cafe.recommendation.client.ProductClient;
import com.example.cafe.recommendation.client.ProductClient.ProductQueryRequest;
import com.example.cafe.recommendation.client.ProductClient.ProductSummaryDto;
import com.example.cafe.recommendation.dto.QuizDtos.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.*;

@Service
public class QuizService {
    private static final Logger log = LoggerFactory.getLogger(QuizService.class);

    public static final int MAX_RESULTS = 6;
    public static final Duration PROFILE_TTL = Duration.ofDays(90);
    public static final String PROFILE_KEY_PREFIX = "quiz:profile:";

    private record OptionWeight(
            Map<String, Integer> flavorWeights,
            Map<String, Integer> caffeineWeights,
            Map<String, Integer> sweetnessWeights,
            int milkYesWeight,
            int milkNoWeight
    ) {}

    private static final List<QuizQuestion> QUESTIONS = List.of(
            new QuizQuestion(
                    "q_flavor",
                    "Bạn yêu thích hương vị chủ đạo nào nhất?",
                    List.of(
                            new QuizOption("bold", "Đậm đà, rang mộc"),
                            new QuizOption("fruity", "Thanh mát, hương trái cây"),
                            new QuizOption("creamy", "Béo ngậy, ngọt dịu"),
                            new QuizOption("herbal", "Trà xanh, thảo mộc")
                    )
            ),
            new QuizQuestion(
                    "q_caffeine",
                    "Bạn muốn mức caffeine như thế nào?",
                    List.of(
                            new QuizOption("none", "Không caffeine"),
                            new QuizOption("low", "Nhẹ nhàng"),
                            new QuizOption("high", "Tỉnh táo mạnh")
                    )
            ),
            new QuizQuestion(
                    "q_sweetness",
                    "Độ ngọt ưa thích của bạn?",
                    List.of(
                            new QuizOption("low", "Ít ngọt / nguyên bản"),
                            new QuizOption("medium", "Ngọt vừa"),
                            new QuizOption("high", "Ngọt đậm")
                    )
            ),
            new QuizQuestion(
                    "q_milk",
                    "Bạn có muốn thức uống có sữa không?",
                    List.of(
                            new QuizOption("yes", "Có sữa / béo mịn"),
                            new QuizOption("no", "Không sữa / thanh vị")
                    )
            ),
            new QuizQuestion(
                    "q_style",
                    "Hôm nay bạn muốn thưởng thức kiểu đồ uống nào?",
                    List.of(
                            new QuizOption("hot", "Nóng ấm êm dịu"),
                            new QuizOption("iced", "Đá lạnh sảng khoái"),
                            new QuizOption("blended", "Đá xay / sinh tố sánh mịn"),
                            new QuizOption("light", "Trà trái cây thanh mát nhẹ bụng")
                    )
            )
    );

    private static final Map<String, Map<String, OptionWeight>> WEIGHTS = Map.of(
            "q_flavor", Map.of(
                    "bold", new OptionWeight(Map.of("ROASTY", 3, "CHOCOLATEY", 2, "NUTTY", 1), Map.of("HIGH", 1), Map.of("LOW", 1), 0, 1),
                    "fruity", new OptionWeight(Map.of("FRUITY", 3, "FLORAL", 2, "CITRUS", 1), Map.of("NONE", 1), Map.of("MEDIUM", 1), 0, 1),
                    "creamy", new OptionWeight(Map.of("CREAMY", 3, "CARAMEL", 2, "NUTTY", 1), Map.of("LOW", 1), Map.of("HIGH", 1), 1, 0),
                    "herbal", new OptionWeight(Map.of("HERBAL", 3, "FLORAL", 2, "EARTHY", 1), Map.of("LOW", 1), Map.of("LOW", 1), 0, 0)
            ),
            "q_caffeine", Map.of(
                    "none", new OptionWeight(Map.of("FRUITY", 1), Map.of("NONE", 4), Map.of(), 0, 0),
                    "low", new OptionWeight(Map.of(), Map.of("LOW", 4), Map.of(), 0, 0),
                    "high", new OptionWeight(Map.of("ROASTY", 1), Map.of("HIGH", 4), Map.of(), 0, 0)
            ),
            "q_sweetness", Map.of(
                    "low", new OptionWeight(Map.of(), Map.of(), Map.of("LOW", 4), 0, 0),
                    "medium", new OptionWeight(Map.of(), Map.of(), Map.of("MEDIUM", 4), 0, 0),
                    "high", new OptionWeight(Map.of("CARAMEL", 1), Map.of(), Map.of("HIGH", 4), 0, 0)
            ),
            "q_milk", Map.of(
                    "yes", new OptionWeight(Map.of("CREAMY", 1), Map.of(), Map.of(), 4, 0),
                    "no", new OptionWeight(Map.of(), Map.of(), Map.of(), 0, 4)
            ),
            "q_style", Map.of(
                    "hot", new OptionWeight(Map.of("ROASTY", 1, "NUTTY", 1), Map.of("LOW", 1), Map.of("MEDIUM", 1), 1, 0),
                    "iced", new OptionWeight(Map.of("ROASTY", 1), Map.of("HIGH", 1), Map.of("LOW", 1), 0, 1),
                    "blended", new OptionWeight(Map.of("CREAMY", 2, "CARAMEL", 1), Map.of("LOW", 1), Map.of("HIGH", 1), 2, 0),
                    "light", new OptionWeight(Map.of("FRUITY", 2, "FLORAL", 1), Map.of("NONE", 1), Map.of("LOW", 1), 0, 2)
            )
    );

    private final ProductClient productClient;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public QuizService(ProductClient productClient,
                       StringRedisTemplate redisTemplate,
                       ObjectMapper objectMapper) {
        this.productClient = productClient;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public List<QuizQuestion> getQuestions() {
        return QUESTIONS;
    }

    public TasteProfile computeTasteProfile(Map<String, String> answers) {
        Map<String, Integer> flavorScores = new HashMap<>();
        Map<String, Integer> caffeineScores = new HashMap<>();
        Map<String, Integer> sweetnessScores = new HashMap<>();
        int milkYes = 0;
        int milkNo = 0;

        if (answers != null) {
            for (Map.Entry<String, String> entry : answers.entrySet()) {
                String qId = entry.getKey();
                String optId = entry.getValue();
                if (qId == null || optId == null) continue;
                Map<String, OptionWeight> qWeights = WEIGHTS.get(qId.trim());
                if (qWeights == null) continue;
                OptionWeight w = qWeights.get(optId.trim().toLowerCase(Locale.ROOT));
                if (w == null) continue;

                w.flavorWeights().forEach((k, v) -> flavorScores.merge(k, v, Integer::sum));
                w.caffeineWeights().forEach((k, v) -> caffeineScores.merge(k, v, Integer::sum));
                w.sweetnessWeights().forEach((k, v) -> sweetnessScores.merge(k, v, Integer::sum));
                milkYes += w.milkYesWeight();
                milkNo += w.milkNoWeight();
            }
        }

        List<String> topFlavors = flavorScores.entrySet().stream()
                .sorted(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).reversed()
                        .thenComparing(Map.Entry::getKey))
                .limit(2)
                .map(Map.Entry::getKey)
                .toList();
        if (topFlavors.isEmpty()) {
            topFlavors = List.of("ROASTY", "CREAMY");
        }

        String caffeine = pickTopKey(caffeineScores, List.of("HIGH", "LOW", "NONE"), "LOW");
        String sweetness = pickTopKey(sweetnessScores, List.of("MEDIUM", "LOW", "HIGH"), "MEDIUM");
        boolean milk = milkYes >= milkNo && milkYes > 0;

        return new TasteProfile(topFlavors, caffeine, sweetness, milk);
    }

    public QuizResult evaluateAndRecommend(Map<String, String> answers, AuthContext user) {
        TasteProfile profile = computeTasteProfile(answers);

        if (user != null && user.isCustomer() && user.userId() != null) {
            saveProfileToRedis(user.userId(), profile);
        }

        List<ProductSummaryDto> queried = queryProducts(profile);
        Map<Long, ProductSummaryDto> uniqueAvailable = new LinkedHashMap<>();
        for (ProductSummaryDto p : queried) {
            if (p != null && p.id() != null && p.available()) {
                uniqueAvailable.putIfAbsent(p.id(), p);
            }
        }

        List<ProductSummaryDto> products = uniqueAvailable.values().stream()
                .limit(MAX_RESULTS)
                .toList();

        return new QuizResult(profile, products);
    }

    private List<ProductSummaryDto> queryProducts(TasteProfile profile) {
        try {
            ProductQueryRequest req = new ProductQueryRequest(
                    profile.flavors(),
                    List.of(),
                    profile.caffeine(),
                    profile.sweetness(),
                    profile.milk() ? "YES" : "NO",
                    12
            );
            List<ProductSummaryDto> res = productClient.query(req);
            return res == null ? List.of() : res;
        } catch (Exception e) {
            log.warn("ProductClient.query failed for quiz, returning empty list: {}", e.getMessage());
            return List.of();
        }
    }

    private void saveProfileToRedis(Long userId, TasteProfile profile) {
        try {
            String key = PROFILE_KEY_PREFIX + userId;
            String json = objectMapper.writeValueAsString(profile);
            redisTemplate.opsForValue().set(key, json, PROFILE_TTL);
        } catch (Exception e) {
            log.warn("Failed to cache quiz profile for user {}: {}", userId, e.getMessage());
        }
    }

    private static String pickTopKey(Map<String, Integer> scores, List<String> order, String fallback) {
        if (scores.isEmpty()) {
            return fallback;
        }
        String best = fallback;
        int bestScore = Integer.MIN_VALUE;
        for (String key : order) {
            int s = scores.getOrDefault(key, Integer.MIN_VALUE);
            if (s > bestScore) {
                bestScore = s;
                best = key;
            }
        }
        return best;
    }
}
