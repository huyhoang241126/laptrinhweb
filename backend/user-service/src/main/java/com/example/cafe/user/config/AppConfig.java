package com.example.cafe.user.config;

import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.CorrelationIdFilter;
import com.cafe.common.web.GatewayContextFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;

@Configuration
public class AppConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    Clock clock() {
        return Clock.system(TimeUtil.VN_ZONE);
    }

    @Bean
    CorrelationIdFilter correlationIdFilter(@Value("${eureka.instance.instance-id:}") String instanceId) {
        return new CorrelationIdFilter(instanceId);
    }

    @Bean
    GatewayContextFilter gatewayContextFilter(@Value("${internal.secret:}") String internalSecret,
                                              ObjectMapper objectMapper,
                                              Clock clock) {
        return new GatewayContextFilter(internalSecret, objectMapper, clock);
    }
}
