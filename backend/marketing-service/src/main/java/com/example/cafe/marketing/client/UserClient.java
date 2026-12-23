package com.example.cafe.marketing.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "user-service", url = "${clients.user-service.url:}", configuration = FeignConfig.class)
public interface UserClient {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record UserInfo(Long id, String fullName, String email, String phone, String role, boolean active, Long branchId) {}

    @GetMapping("/internal/users/{id}")
    UserInfo getUser(@PathVariable("id") Long id);
}
