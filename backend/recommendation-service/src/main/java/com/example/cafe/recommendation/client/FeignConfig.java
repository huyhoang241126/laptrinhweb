package com.example.cafe.recommendation.client;

import com.cafe.common.feign.CommonFeignConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.RequestInterceptor;
import feign.codec.ErrorDecoder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

public class FeignConfig {

    @Bean
    RequestInterceptor authAndTraceInterceptor(@Value("${internal.secret:}") String secret) {
        return CommonFeignConfig.authAndTraceInterceptor(secret);
    }

    @Bean
    ErrorDecoder errorDecoder(ObjectMapper objectMapper) {
        return CommonFeignConfig.errorDecoder(objectMapper);
    }
}
