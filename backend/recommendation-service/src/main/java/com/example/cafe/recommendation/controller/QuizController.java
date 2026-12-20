package com.example.cafe.recommendation.controller;

import com.cafe.common.error.ApiException;
import com.example.cafe.recommendation.client.ProductClient.ProductSummaryDto;
import com.example.cafe.recommendation.service.RecommendationService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/quiz")
public class QuizController {

    private final int appTier;
    private final RecommendationService recommendationService;

    public QuizController(@Value("${app.tier:1}") int appTier,
                          RecommendationService recommendationService) {
        this.appTier = appTier;
        this.recommendationService = recommendationService;
    }

    @GetMapping
    public Map<String, Object> getQuiz() {
        requireTier3();
        return Map.of("questions", List.of());
    }

    @PostMapping("/answers")
    public List<ProductSummaryDto> submitAnswers(@RequestBody(required = false) Map<String, Object> body) {
        requireTier3();
        return recommendationService.getPopular(4, null);
    }

    private void requireTier3() {
        if (appTier < 3) {
            throw ApiException.featureUnavailable("Tính năng quiz khẩu vị chưa được kích hoạt ở tầng hiện tại");
        }
    }
}
