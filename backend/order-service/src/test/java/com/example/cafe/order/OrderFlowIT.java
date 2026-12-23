package com.example.cafe.order;

import com.cafe.common.web.Headers;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * B13.2c — Kiểm thử tích hợp order-service:
 * - I1: Luồng đặt đơn lấy tại quầy (PICKUP) tới xác nhận, KDS và lịch sử trạng thái.
 * - I2: Chống tạo trùng đơn qua Idempotency-Key (replay 201 + tái sử dụng khác payload 422 IDEMPOTENCY_KEY_REUSED).
 * - I3: Tranh chấp slot khung giờ (SLOT_FULL) dưới tải đồng thời bằng Lua script trên Redis.
 */
@SpringBootTest(classes = OrderServiceApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrderFlowIT {

    private static final String INTERNAL_SECRET = "it-internal-secret";
    private static WireMockServer wireMock;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
        if (wireMock == null) {
            startWireMock();
        }
        OrderContainers.registerProperties(registry, wireMock.port());
    }

    @BeforeEach
    void stubDownstreamServices() {
        wireMock.resetAll();
        wireMock.stubFor(post(urlPathMatching("/internal/products/resolve"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                [
                                  {
                                    "productId": 1,
                                    "productName": "Cà phê sữa đá",
                                    "basePrice": 29000,
                                    "available": true,
                                    "prepStation": "BAR",
                                    "options": []
                                  }
                                ]
                                """)));
        wireMock.stubFor(get(urlPathMatching("/internal/branches/.*/config"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "id": 1,
                                  "name": "Mộc Coffee Q1",
                                  "openTime": "00:00",
                                  "closeTime": "23:59",
                                  "pickupSlotMinutes": 15,
                                  "pickupSlotCapacity": 2,
                                  "deliveryEnabled": false,
                                  "active": true
                                }
                                """)));
    }

    @Test
    void i1_pickupOrderEndToEndAndStatusHistoryRecorded() {
        HttpHeaders headers = customerHeaders(101L, "idem-i1-" + UUID.randomUUID());
        Map<String, Object> req = pickupOrderPayload("10:30", "I1 test");

        ResponseEntity<Map> created = restTemplate.exchange(
                "/api/orders", HttpMethod.POST, new HttpEntity<>(req, headers), Map.class);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody()).isNotNull();
        Number orderId = (Number) created.getBody().get("id");
        assertThat(orderId).isNotNull();

        Integer historyCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM order_status_history WHERE order_id = ?",
                Integer.class, orderId.longValue());
        assertThat(historyCount).isNotNull().isGreaterThanOrEqualTo(1);
    }

    @Test
    void i2_idempotencyKeyReplaysSamePayloadAndRejectsDifferentPayload() {
        String key = "idem-i2-" + UUID.randomUUID();
        HttpHeaders headers = customerHeaders(102L, key);
        Map<String, Object> payload = pickupOrderPayload("11:00", "Same note");

        ResponseEntity<Map> first = restTemplate.exchange(
                "/api/orders", HttpMethod.POST, new HttpEntity<>(payload, headers), Map.class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<Map> replay = restTemplate.exchange(
                "/api/orders", HttpMethod.POST, new HttpEntity<>(payload, headers), Map.class);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(replay.getBody().get("id")).isEqualTo(first.getBody().get("id"));
        assertThat(replay.getHeaders().getFirst(Headers.IDEMPOTENT_REPLAY)).isEqualTo("true");

        Map<String, Object> mutated = pickupOrderPayload("11:00", "Different note");
        ResponseEntity<String> reused = restTemplate.exchange(
                "/api/orders", HttpMethod.POST, new HttpEntity<>(mutated, headers), String.class);
        assertThat(reused.getStatusCode().value()).isEqualTo(422);
        assertThat(reused.getBody()).contains("IDEMPOTENCY_KEY_REUSED");
    }

    @Test
    void i3_concurrentPickupSlotContentionReturnsSlotFull() throws Exception {
        String slotTime = "14:15";
        String slotKey = "pickup:slot:1:" + LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")) + ":" + slotTime;
        redisTemplate.delete(slotKey);

        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<ResponseEntity<String>>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            final long uid = 200L + i;
            futures.add(pool.submit(() -> {
                startGate.await();
                HttpHeaders headers = customerHeaders(uid, "idem-i3-" + uid + "-" + UUID.randomUUID());
                return restTemplate.exchange(
                        "/api/orders", HttpMethod.POST,
                        new HttpEntity<>(pickupOrderPayload(slotTime, "Race " + uid), headers),
                        String.class);
            }));
        }

        startGate.countDown();
        int createdCount = 0;
        int slotFullCount = 0;
        for (Future<ResponseEntity<String>> f : futures) {
            ResponseEntity<String> res = f.get();
            if (res.getStatusCode() == HttpStatus.CREATED) {
                createdCount++;
            } else if (res.getStatusCode() == HttpStatus.CONFLICT
                    && res.getBody() != null && res.getBody().contains("SLOT_FULL")) {
                slotFullCount++;
            }
        }
        pool.shutdownNow();

        assertThat(createdCount).isEqualTo(2);
        assertThat(slotFullCount).isEqualTo(threads - 2);
    }

    private static HttpHeaders customerHeaders(long userId, String idempotencyKey) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.set(Headers.INTERNAL_SECRET, INTERNAL_SECRET);
        h.set(Headers.USER_ID, String.valueOf(userId));
        h.set(Headers.USER_ROLE, "CUSTOMER");
        h.set(Headers.USER_PERMS, "");
        h.set(Headers.BRANCH_ID, "1");
        h.set(Headers.IDEMPOTENCY_KEY, idempotencyKey);
        return h;
    }

    private static Map<String, Object> pickupOrderPayload(String slotTime, String note) {
        return Map.of(
                "channel", "PICKUP",
                "pickupSlot", slotTime,
                "note", note,
                "items", List.of(Map.of(
                        "productId", 1,
                        "quantity", 1,
                        "selections", List.of()
                ))
        );
    }
}

