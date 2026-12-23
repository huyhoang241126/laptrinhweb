package com.example.cafe.product;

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

import java.time.Duration;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * B13.2c — I11: Cache thực đơn (Spring Cache Redis menu/product), kiểm tra TTL dương và evict khi cập nhật món.
 */
@SpringBootTest(classes = ProductServiceApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MenuCacheAndTtlIT {

    private static final String INTERNAL_SECRET = "it-internal-secret";

    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.4"))
            .withDatabaseName("product_db")
            .withUsername("product_app")
            .withPassword("product_pass");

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
        registry.add("cafe.internal-secret", () -> INTERNAL_SECRET);
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Test
    void i11_productDetailIsCachedWithPositiveTtlAndEvictedOnToggle() {
        HttpHeaders publicHeaders = new HttpHeaders();
        publicHeaders.set(Headers.INTERNAL_SECRET, INTERNAL_SECRET);
        publicHeaders.set(Headers.BRANCH_ID, "1");

        // 1. Gọi GET /api/products/1 lần đầu -> nạp cache vào Redis với TTL > 0
        ResponseEntity<String> first = restTemplate.exchange(
                "/api/products/1", HttpMethod.GET, new HttpEntity<>(publicHeaders), String.class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            Set<String> keys = redisTemplate.keys("*product*");
            assertThat(keys).isNotNull().isNotEmpty();
            Long ttl = redisTemplate.getExpire(keys.iterator().next());
            assertThat(ttl).isNotNull().isGreaterThan(0L);
        });

        // 2. Bật/tắt trạng thái món bằng quyền MENU_TOGGLE -> kích hoạt @CacheEvict
        HttpHeaders staffHeaders = new HttpHeaders();
        staffHeaders.setContentType(MediaType.APPLICATION_JSON);
        staffHeaders.set(Headers.INTERNAL_SECRET, INTERNAL_SECRET);
        staffHeaders.set(Headers.USER_ID, "3");
        staffHeaders.set(Headers.USER_ROLE, "BARISTA");
        staffHeaders.set(Headers.USER_PERMS, "MENU_TOGGLE");
        staffHeaders.set(Headers.BRANCH_ID, "1");

        ResponseEntity<String> toggled = restTemplate.exchange(
                "/api/products/1/availability", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("available", false), staffHeaders), String.class);
        assertThat(toggled.getStatusCode()).isEqualTo(HttpStatus.OK);

        // 3. Đọc lại ngay lập tức -> phản ánh dữ liệu mới (không trả bản cache cũ)
        ResponseEntity<String> afterToggle = restTemplate.exchange(
                "/api/products/1", HttpMethod.GET, new HttpEntity<>(publicHeaders), String.class);
        assertThat(afterToggle.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(afterToggle.getBody()).contains("\"available\":false");
    }
}

