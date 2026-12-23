package com.example.cafe.marketing.controller;

import com.cafe.common.security.RequirePerm;
import com.cafe.common.web.PageResponse;
import com.example.cafe.marketing.dto.MarketingDtos.*;
import com.example.cafe.marketing.service.ReviewService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
@RequirePerm("REVIEW_MODERATE")
public class AdminReviewController {
    private final ReviewService reviewService;

    public AdminReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping("/reviews")
    public PageResponse<ReviewDto> listReviews(@RequestParam(required = false) Integer rating,
                                               @RequestParam(required = false) Boolean hidden,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return reviewService.listAdmin(rating, hidden, page, size);
    }

    @PostMapping("/reviews/{id}/reply")
    public ReviewDto reply(@PathVariable Long id, @Valid @RequestBody ReviewReplyRequest req) {
        return reviewService.reply(id, req.reply());
    }

    @PatchMapping("/reviews/{id}/hidden")
    public ReviewDto setHidden(@PathVariable Long id, @Valid @RequestBody ReviewHiddenRequest req) {
        return reviewService.setHidden(id, req.hidden());
    }

    @GetMapping("/review-cases")
    public PageResponse<ReviewCaseDto> listCases(@RequestParam(required = false) String status,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        return reviewService.listCases(status, page, size);
    }

    @PatchMapping("/review-cases/{id}")
    public ReviewCaseDto updateCase(@PathVariable Long id, @RequestBody ReviewCaseUpdateRequest req) {
        return reviewService.updateCase(id, req);
    }
}
