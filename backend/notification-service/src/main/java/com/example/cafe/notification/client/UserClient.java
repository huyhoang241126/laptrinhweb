package com.example.cafe.notification.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "user-service", url = "${clients.user-service.url:}", configuration = FeignConfig.class)
public interface UserClient {

    record UserIdsResponse(List<Long> userIds) {}

    @GetMapping("/internal/users/by-permission")
    UserIdsResponse getUserIdsByPermission(@RequestParam("perm") String perm);
}
