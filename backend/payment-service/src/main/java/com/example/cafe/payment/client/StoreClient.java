package com.example.cafe.payment.client;

import com.example.cafe.payment.dto.PaymentDtos.VietQrInfo;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "store-service", url = "${clients.store-service.url:}", configuration = FeignConfig.class)
public interface StoreClient {
    @JsonIgnoreProperties(ignoreUnknown = true)
    record BranchPaymentConfig(
            Long branchId,
            String branchName,
            String branchAddress,
            String branchPhone,
            VietQrInfo vietQr
    ) {}

    @GetMapping("/internal/branches/{id}/payment-config")
    BranchPaymentConfig getPaymentConfig(@PathVariable("id") Long id);
}
