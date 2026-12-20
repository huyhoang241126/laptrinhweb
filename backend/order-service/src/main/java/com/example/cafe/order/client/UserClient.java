package com.example.cafe.order.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "user-service", url = "${clients.user-service.url:}", configuration = FeignConfig.class)
public interface UserClient {
    record UserInfo(Long id, String fullName, String email, String phone, String role, boolean active, Long branchId) {}

    record UserPhoneInfo(Long id, String fullName, String phone) {}

    record ConsumeApprovalRequest(String code, String purpose, Long orderId) {}

    @GetMapping("/internal/users/{id}")
    UserInfo getUser(@PathVariable("id") Long id);

    @GetMapping("/internal/users/by-phone")
    UserPhoneInfo byPhone(@RequestParam("phone") String phone);

    @PostMapping("/internal/approvals/consume")
    void consumeApproval(@RequestBody ConsumeApprovalRequest req);
}
