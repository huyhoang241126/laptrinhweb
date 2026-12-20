package com.example.cafe.recommendation.controller;

import com.cafe.common.security.RequireRole;
import com.cafe.common.web.AuthContext;
import com.example.cafe.recommendation.client.ProductClient.ProductSummaryDto;
import com.example.cafe.recommendation.service.RecommendationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/recommendations")
public class RecommendationController {

    private final RecommendationService recommendationService;

    public RecommendationController(RecommendationService recommendationService) {
        this.recommendationService = recommendationService;
    }

    @GetMapping("/popular")
    public List<ProductSummaryDto> popular(
            @RequestParam(defaultValue = "8") int limit,
            @RequestParam(required = false) Long categoryId
    ) {
        return recommendationService.getPopular(limit, categoryId);
    }

    @GetMapping("/for-you")
    @RequireRole("CUSTOMER")
    public List<ProductSummaryDto> forYou(
            AuthContext auth,
            @RequestParam(defaultValue = "8") int limit
    ) {
        return recommendationService.getForYou(auth.userId(), limit);
    }

    @GetMapping("/similar/{productId}")
    public List<ProductSummaryDto> similar(
            @PathVariable Long productId,
            @RequestParam(defaultValue = "4") int limit
    ) {
        return recommendationService.getSimilar(productId, limit);
    }
}
