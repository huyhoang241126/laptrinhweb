package com.example.cafe.gateway.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import java.net.InetSocketAddress;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterConfigTest {

    private final RateLimiterConfig config = new RateLimiterConfig("172.16.0.0/12,10.0.0.0/8");

    @Test
    void spoofedXForwardedForFromUntrustedSourceIsIgnored() {
        MockServerHttpRequest req = MockServerHttpRequest.get("/api/products")
                .remoteAddress(new InetSocketAddress("203.0.113.50", 54321))
                .header("X-Forwarded-For", "198.51.100.99")
                .build();
        String ip = config.extractClientIp(MockServerWebExchange.from(req));
        assertThat(ip).isEqualTo("203.0.113.50");
    }

    @Test
    void trustedProxyUsesClientIpFromXForwardedFor() {
        MockServerHttpRequest req = MockServerHttpRequest.get("/api/products")
                .remoteAddress(new InetSocketAddress("172.18.0.12", 41234))
                .header("X-Forwarded-For", "203.0.113.77")
                .build();
        String ip = config.extractClientIp(MockServerWebExchange.from(req));
        assertThat(ip).isEqualTo("203.0.113.77");
    }

    @Test
    void missingHeaderFallsBackToDirectRemoteAddress() {
        MockServerHttpRequest req = MockServerHttpRequest.get("/api/products")
                .remoteAddress(new InetSocketAddress("172.18.0.12", 41234))
                .build();
        String ip = config.extractClientIp(MockServerWebExchange.from(req));
        assertThat(ip).isEqualTo("172.18.0.12");
    }

    @Test
    void directLocalhostRequestIgnoresSpoofedXForwardedFor() {
        MockServerHttpRequest req = MockServerHttpRequest.get("/api/auth/login")
                .remoteAddress(new InetSocketAddress("127.0.0.1", 50000))
                .header("X-Forwarded-For", "1.2.3.4")
                .build();
        String ip = config.extractClientIp(MockServerWebExchange.from(req));
        assertThat(ip).isEqualTo("127.0.0.1");
    }
}

