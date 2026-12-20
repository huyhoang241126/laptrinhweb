package com.example.cafe.payment.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

@FeignClient(name = "order-service", url = "${clients.order-service.url:}", configuration = FeignConfig.class)
public interface OrderClient {
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ChosenOption(Long groupId, String groupName, Long optionId, String optionName, long extraPrice) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record OrderItem(
            Long id,
            Long productId,
            String productName,
            int quantity,
            long unitPrice,
            long lineTotal,
            List<ChosenOption> chosen,
            String note,
            String prepStatus
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record OrderInfo(
            Long id,
            String code,
            Long branchId,
            String channel,
            String serviceType,
            String status,
            String paymentStatus,
            String paymentMethod,
            Long customerId,
            String customerName,
            String customerPhone,
            String sessionId,
            Long tableId,
            String tableName,
            List<OrderItem> items,
            long subtotal,
            long voucherDiscount,
            long pointsDiscount,
            long deliveryFee,
            long total,
            long refundedTotal
    ) {}

    record UpdatePaymentStatusRequest(
            String paymentStatus,
            Long paidTotal,
            Long refundedTotal,
            String paymentMethod,
            long version
    ) {}

    @GetMapping("/internal/orders/{id}")
    OrderInfo getOrder(@PathVariable("id") Long id);

    @PostMapping("/internal/orders/{id}/payment-status")
    void updatePaymentStatus(@PathVariable("id") Long id, @RequestBody UpdatePaymentStatusRequest req);
}
