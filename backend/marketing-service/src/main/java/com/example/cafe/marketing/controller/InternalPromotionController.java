package com.example.cafe.marketing.controller;

import com.example.cafe.marketing.dto.MarketingDtos.*;
import com.example.cafe.marketing.service.PromotionService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/promotions")
public class InternalPromotionController {
    private final PromotionService promotionService;

    public InternalPromotionController(PromotionService promotionService) {
        this.promotionService = promotionService;
    }

    @PostMapping("/preview")
    public PromotionPreviewResponse preview(@Valid @RequestBody PromotionPreviewRequest req) {
        return promotionService.preview(req);
    }

    @PostMapping("/reserve")
    public PromotionReserveResponse reserve(@Valid @RequestBody PromotionReserveRequest req) {
        return promotionService.reserve(req);
    }

    @PostMapping("/{reservationId}/commit")
    public ResponseEntity<Void> commit(@PathVariable String reservationId,
                                       @Valid @RequestBody PromotionCommitRequest req) {
        promotionService.commit(reservationId, req.orderId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{reservationId}/release")
    public ResponseEntity<Void> release(@PathVariable String reservationId) {
        promotionService.release(reservationId);
        return ResponseEntity.noContent().build();
    }
}
