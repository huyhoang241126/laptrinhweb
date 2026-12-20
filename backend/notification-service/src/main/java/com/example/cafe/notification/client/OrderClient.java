package com.example.cafe.notification.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;

@FeignClient(name = "order-service", url = "${clients.order-service.url:}", configuration = FeignConfig.class)
public interface OrderClient {

    @GetMapping("/internal/orders/{id}/kds-ticket")
    Map<String, Object> getKdsTicket(@PathVariable("id") Long id);
}
