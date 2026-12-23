package com.example.cafe.user;

import com.cafe.common.web.Headers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B13.2c — I4: Mã phê duyệt 1 lần (GETDEL trên Redis approval:{code}) và khoá đăng nhập sai 5 lần.
 */
@SpringBootTest(classes = UserServiceApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApprovalAndSecurityIT {

    private static final String INTERNAL_SECRET = "it-internal-secret";
    private static final String JWT_SECRET = Base64.getEncoder()
            .encodeToString("user-service-it-jwt-secret-key-at-least-32-bytes-long".getBytes());

    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.4"))
            .withDatabaseName("user_db")
            .withUsername("user_app")
            .withPassword("user_pass");

    @SuppressWarnings("resource")
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        if (!MYSQL.isRunning()) MYSQL.start();
        if (!REDIS.isRunning()) REDIS.start();
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("eureka.client.enabled", () -> "false");
        registry.add("jwt.secret", () -> JWT_SECRET);
        registry.add("cafe.internal-secret", () -> INTERNAL_SECRET);
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Test
    void i4_approvalCodeIsSingleUseViaGetDelAndBruteForceLocksAccount() {
        // 1. Cấp mã phê duyệt bằng quyền APPROVAL_ISSUE (SHIFT_MANAGER)
        HttpHeaders mgrHeaders = new HttpHeaders();
        mgrHeaders.setContentType(MediaType.APPLICATION_JSON);
        mgrHeaders.set(Headers.INTERNAL_SECRET, INTERNAL_SECRET);
        mgrHeaders.set(Headers.USER_ID, "2");
        mgrHeaders.set(Headers.USER_ROLE, "SHIFT_MANAGER");
        mgrHeaders.set(Headers.USER_PERMS, "APPROVAL_ISSUE");
        mgrHeaders.set(Headers.BRANCH_ID, "1");

        ResponseEntity<Map> issued = restTemplate.exchange(
                "/api/approvals", HttpMethod.POST,
                new HttpEntity<>(Map.of("action", "CANCEL_PAID_ORDER", "reason", "Khách đổi ý"), mgrHeaders),
                Map.class);
        assertThat(issued.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String code = (String) issued.getBody().get("code");
        assertThat(code).isNotBlank();
        assertThat(redisTemplate.hasKey("approval:" + code)).isTrue();

        // 2. Xác thực & tiêu thụ lần 1 (GETDEL) -> thành công; lần 2 -> 403 APPROVAL_INVALID
        HttpHeaders internalHeaders = new HttpHeaders();
        internalHeaders.setContentType(MediaType.APPLICATION_JSON);
        internalHeaders.set(Headers.INTERNAL_SECRET, INTERNAL_SECRET);

        ResponseEntity<String> firstConsume = restTemplate.exchange(
                "/internal/approvals/consume", HttpMethod.POST,
                new HttpEntity<>(Map.of("code", code, "action", "CANCEL_PAID_ORDER"), internalHeaders),
                String.class);
        assertThat(firstConsume.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(redisTemplate.hasKey("approval:" + code)).isFalse();

        ResponseEntity<String> secondConsume = restTemplate.exchange(
                "/internal/approvals/consume", HttpMethod.POST,
                new HttpEntity<>(Map.of("code", code, "action", "CANCEL_PAID_ORDER"), internalHeaders),
                String.class);
        assertThat(secondConsume.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(secondConsume.getBody()).contains("APPROVAL_INVALID");

        // 3. Sai mật khẩu 5 lần liên tiếp -> lần 6 trả 429 RATE_LIMITED
        Map<String, Object> badLogin = Map.of("identifier", "owner@moccoffee.vn", "password", "wrong-pass-123");
        for (int i = 0; i < 5; i++) {
            ResponseEntity<String> fail = restTemplate.exchange(
                    "/api/auth/login", HttpMethod.POST, new HttpEntity<>(badLogin, internalHeaders), String.class);
            assertThat(fail.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
        ResponseEntity<String> locked = restTemplate.exchange(
                "/api/auth/login", HttpMethod.POST, new HttpEntity<>(badLogin, internalHeaders), String.class);
        assertThat(locked.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(locked.getBody()).contains("RATE_LIMITED");
    }
}

