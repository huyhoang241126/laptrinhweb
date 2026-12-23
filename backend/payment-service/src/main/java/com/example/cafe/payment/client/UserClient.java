package com.example.cafe.payment.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "user-service", url = "${clients.user-service.url:}", configuration = FeignConfig.class)
public interface UserClient {
    record UserInfo(Long id, String fullName, String email, String phone, String role, boolean active) {}

    record ApprovalVerifyRequest(String code, String purpose, Long orderId) {}

    @GetMapping("/internal/users/{id}")
    UserInfo getUser(@PathVariable("id") Long id);

    @PostMapping("/internal/approvals/consume")
    void consumeApproval(@RequestBody ApprovalVerifyRequest req);
}
