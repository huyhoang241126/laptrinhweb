package com.example.cafe.product.controller;

import com.example.cafe.product.dto.ProductDtos.*;
import com.example.cafe.product.service.PriceCheckService;
import com.example.cafe.product.service.ProductService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/internal/products")
public class InternalProductController {
    private final PriceCheckService priceCheckService;
    private final ProductService productService;

    public InternalProductController(PriceCheckService priceCheckService, ProductService productService) {
        this.priceCheckService = priceCheckService;
        this.productService = productService;
    }

    @PostMapping("/resolve")
    public ResolveResponse resolve(@Valid @RequestBody ResolveRequest request) {
        return priceCheckService.resolve(request);
    }

    @PostMapping("/summaries")
    public List<ProductSummaryDto> summaries(@RequestBody SummariesRequest request) {
        return productService.getSummaries(request == null ? List.of() : request.ids());
    }

    @PostMapping("/query")
    public List<ProductSummaryDto> query(@RequestBody(required = false) ProductQueryRequest request) {
        return productService.queryForQuiz(request);
    }

    @PostMapping("/price-check")
    public List<CheckedLine> priceCheck(
            @Valid @RequestBody List<CartLineInput> lines,
            @RequestParam(defaultValue = "true") boolean strict
    ) {
        return priceCheckService.check(lines, strict);
    }
}
