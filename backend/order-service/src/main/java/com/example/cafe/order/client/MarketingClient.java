package com.example.cafe.order.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.time.OffsetDateTime;
import java.util.List;

@FeignClient(name = "marketing-service", url = "${clients.marketing-service.url:}", configuration = FeignConfig.class)
public interface MarketingClient {

    record PromotionPreviewRequest(
            Long userId,
            long subtotal,
            String channel,
            String voucherCode,
            int usePoints
    ) {}

    record PromotionProblem(
            String code,
            String message
    ) {}

    record VoucherBrief(
            String code,
            String name,
            String type,
            long value
    ) {}

    record VoucherValidation(
            boolean valid,
            long discount,
            String reason,
            VoucherBrief voucher
    ) {}

    record PromotionPreviewResponse(
            long voucherDiscount,
            long pointsDiscount,
            long pointsToEarn,
            VoucherValidation voucherValidation,
            List<PromotionProblem> problems
    ) {}

    record PromotionReserveRequest(
            Long userId,
            long subtotal,
            String channel,
            String voucherCode,
            int usePoints
    ) {}

    record PromotionReserveResponse(
            String reservationId,
            long voucherDiscount,
            long pointsDiscount,
            int pointsUsed,
            String voucherCode,
            OffsetDateTime expiresAt
    ) {}

    record PromotionCommitRequest(Long orderId) {}

    @PostMapping("/internal/promotions/preview")
    PromotionPreviewResponse preview(@RequestBody PromotionPreviewRequest req);

    @PostMapping("/internal/promotions/reserve")
    PromotionReserveResponse reserve(@RequestBody PromotionReserveRequest req);

    @PostMapping("/internal/promotions/{reservationId}/commit")
    void commit(@PathVariable("reservationId") String reservationId, @RequestBody PromotionCommitRequest req);

    @PostMapping("/internal/promotions/{reservationId}/release")
    void release(@PathVariable("reservationId") String reservationId);
}
