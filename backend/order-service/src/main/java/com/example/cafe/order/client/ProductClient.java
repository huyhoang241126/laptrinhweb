package com.example.cafe.order.client;

import com.example.cafe.order.dto.CartDtos;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

@FeignClient(name = "product-service", url = "${clients.product-service.url:}", configuration = FeignConfig.class)
public interface ProductClient {

    record ResolveItem(
            int ref,
            long productId,
            List<CartDtos.OptionSelection> selections
    ) {}

    record ResolveRequest(
            List<ResolveItem> items
    ) {}

    record ResolvedLine(
            int ref,
            long productId,
            String productName,
            String imageUrl,
            long basePrice,
            List<CartDtos.ChosenOption> chosen,
            long unitPrice,
            int prepSeconds
    ) {}

    record ResolveProblem(
            int ref,
            String code,
            long productId,
            List<Long> optionIds
    ) {}

    record ResolveResponse(
            List<ResolvedLine> lines,
            List<ResolveProblem> problems
    ) {}

    record SummariesRequest(List<Long> ids) {}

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

    @PostMapping("/internal/products/resolve")
    ResolveResponse resolve(@RequestBody ResolveRequest request);

    @PostMapping("/internal/products/summaries")
    List<ProductSummaryDto> summaries(@RequestBody SummariesRequest request);
}
