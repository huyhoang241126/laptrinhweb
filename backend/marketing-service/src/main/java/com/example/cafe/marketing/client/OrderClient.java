package com.example.cafe.marketing.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.time.OffsetDateTime;
import java.util.List;

@FeignClient(name = "order-service", url = "${clients.order-service.url:}", configuration = FeignConfig.class)
public interface OrderClient {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record OrderItemInfo(
            Long id,
            Long productId,
            String productName,
            int quantity,
            long unitPrice,
            long lineTotal
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record OrderInfo(
            Long id,
            String code,
            Long branchId,
            String channel,
            String status,
            String paymentStatus,
            Long customerId,
            String customerName,
            String customerPhone,
            List<OrderItemInfo> items,
            long subtotal,
            String voucherCode,
            long voucherDiscount,
            int pointsUsed,
            long pointsDiscount,
            long deliveryFee,
            long total,
            OffsetDateTime createdAt,
            OffsetDateTime completedAt
    ) {}

    @GetMapping("/internal/orders/{id}")
    OrderInfo getOrder(@PathVariable("id") Long id);
}
