package com.example.cafe.inventory.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

@FeignClient(name = "order-service", url = "${clients.order-service.url:}", configuration = FeignConfig.class)
public interface OrderClient {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ChosenOptionDto(
            Long groupId,
            String groupName,
            Long optionId,
            String optionName,
            long extraPrice
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record OrderItemDto(
            Long id,
            Long productId,
            String productName,
            int quantity,
            long unitPrice,
            long lineTotal,
            List<ChosenOptionDto> chosen
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record OrderDto(
            Long id,
            String code,
            String status,
            List<OrderItemDto> items
    ) {}

    @GetMapping("/internal/orders/{id}")
    OrderDto getOrder(@PathVariable("id") Long id);
}
