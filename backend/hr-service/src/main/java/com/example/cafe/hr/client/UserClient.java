package com.example.cafe.hr.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

@FeignClient(name = "user-service", url = "${clients.user-service.url:}", configuration = FeignConfig.class)
public interface UserClient {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record UserStaffDto(
            long id,
            String fullName,
            String email,
            String phone,
            String role,
            Long hourlyRate,
            boolean active,
            long branchId
    ) {}

    @GetMapping("/internal/users/staff")
    List<UserStaffDto> listStaff();
}
