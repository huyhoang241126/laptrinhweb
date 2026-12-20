package com.example.cafe.user.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/** store-service (nội bộ): POST /internal/tables/session trả {tableId, tableName, branchId, sessionId} (B5.11). */
@FeignClient(name = "store-service", url = "${clients.store-service.url:}", configuration = FeignConfig.class)
public interface StoreClient {
    record TableSessionRequest(String tableToken) {}
    record TableSessionResponse(Long tableId, String tableName, Long branchId, String sessionId) {}

    @PostMapping("/internal/tables/session")
    TableSessionResponse openSession(@RequestBody TableSessionRequest request);
}
