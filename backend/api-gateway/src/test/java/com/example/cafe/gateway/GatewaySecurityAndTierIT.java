package com.example.cafe.gateway;

import com.example.cafe.gateway.filter.JwtAuthFilter;
import com.example.cafe.gateway.util.AuthUtils;
import com.example.cafe.gateway.util.Headers;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B13.2c — Kiểm thử tích hợp api-gateway:
 * - I8: Từ chối JWT trong blacklist Redis (jwt:bl:{jti}), chặn giả mạo X-User-*, chặn phiên GUEST đã đóng.
 * - I12: GET /api/system/features phản ánh đúng tầng Tầng 1 và endpoint Tầng 2/3 trả 503 FEATURE_UNAVAILABLE.
 */
@SpringBootTest(classes = ApiGatewayApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GatewaySecurityAndTierIT {

    private static final String JWT_SECRET = Base64.getEncoder()
            .encodeToString("gateway-it-secret-key-at-least-32-bytes-moc-coffee-2026".getBytes(StandardCharsets.UTF_8));

    @SuppressWarnings("resource")
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"))
            .withExposedPorts(6379);

    private static WireMockServer wireMock;

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private ReactiveStringRedisTemplate redisTemplate;

    @BeforeAll
    static void startWireMock() {
        wireMock = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        wireMock.start();
    }

    @AfterAll
    static void stopWireMock() {
        if (wireMock != null) {
            wireMock.stop();
        }
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        if (!REDIS.isRunning()) {
            REDIS.start();
        }
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("jwt.secret", () -> JWT_SECRET);
        registry.add("gateway.internal-secret", () -> "it-internal-secret");
        registry.add("eureka.client.enabled", () -> "false");
    }

    @Test
    void i8_gatewayRejectsBlacklistedJwtAndClosedGuestSessionWithRealRedis() {
        SecretKey key = AuthUtils.getSigningKey(JWT_SECRET);

        // 1. Đưa jti vào Redis blacklist thật -> 401 TOKEN_INVALID
        String revokedJti = "jti-it-revoked-01";
        redisTemplate.opsForValue().set(JwtAuthFilter.BLACKLIST_PREFIX + revokedJti, "1", Duration.ofMinutes(5)).block();

        String revokedJwt = Jwts.builder()
                .subject("10")
                .id(revokedJti)
                .claim("role", "CUSTOMER")
                .claim("perms", List.of())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        webTestClient.get()
                .uri("/api/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + revokedJwt)
                .header(Headers.USER_ROLE, "OWNER") // giả mạo header
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("TOKEN_INVALID"));

        // 2. GUEST với sessionId không tồn tại trong Redis -> 401 TOKEN_INVALID
        String closedGuestJwt = Jwts.builder()
                .subject("0")
                .id("jti-guest-closed")
                .claim("role", "GUEST")
                .claim("perms", List.of())
                .claim("tableId", 1)
                .claim("sessionId", "sess-nonexistent")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        webTestClient.get()
                .uri("/api/cart")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + closedGuestJwt)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("TOKEN_INVALID"));
    }

    @Test
    void i12_systemFeaturesReportsTier1AndUnavailableTier23Returns503() {
        webTestClient.get()
                .uri("/api/system/features")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> {
                    assertThat(body).contains("\"features\"");
                    assertThat(body).contains("\"tier\"");
                });

        SecretKey key = AuthUtils.getSigningKey(JWT_SECRET);
        String ownerJwt = Jwts.builder()
                .subject("1")
                .id("jti-owner-i12")
                .claim("role", "OWNER")
                .claim("perms", List.of("INVENTORY_MANAGE", "HR_MANAGE"))
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        webTestClient.get()
                .uri("/api/inventory/ingredients")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerJwt)
                .exchange()
                .expectStatus().isEqualTo(503)
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("FEATURE_UNAVAILABLE"));
    }
}

