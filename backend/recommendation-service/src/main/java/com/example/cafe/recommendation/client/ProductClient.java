package com.example.cafe.recommendation.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

@FeignClient(name = "product-service", url = "${clients.product-service.url:}", configuration = FeignConfig.class)
public interface ProductClient {

    record SummariesRequest(List<Long> ids) {}

    record ProductQueryRequest(
            List<String> flavorTags,
            List<String> dietaryTags,
            String caffeine,
            String sweetness,
            String milk,
            Integer limit
    ) {}

    record ProductSummaryDto(
            Long id,
            String name,
            String slug,
            String shortDescription,
            String imageUrl,
            Long categoryId,
            long basePrice,
            List<String> dietaryTags,
            List<String> flavorTags,
            Integer caffeineMg,
            boolean available,
            String unavailableReason,
            double ratingAvg,
            int ratingCount
    ) {}

    @PostMapping("/internal/products/summaries")
    List<ProductSummaryDto> summaries(@RequestBody SummariesRequest request);

    @PostMapping("/internal/products/query")
    List<ProductSummaryDto> query(@RequestBody ProductQueryRequest request);
}
