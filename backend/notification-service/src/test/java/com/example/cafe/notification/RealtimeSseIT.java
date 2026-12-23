package com.example.cafe.notification;

import com.cafe.common.web.Headers;
import com.cafe.events.Topics;
import com.example.cafe.notification.document.NotificationDocument;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * I10: Realtime SSE (X-Accel-Buffering: no), tiêu thụ Kafka order.events idempotent qua MongoDB partial unique index
 * và fan-out Redis Pub/Sub rt:fanout.
 */
@SpringBootTest(classes = NotificationServiceApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RealtimeSseIT {

    private static final String INTERNAL_SECRET = "it-internal-secret";

    static final MongoDBContainer MONGODB = new MongoDBContainer(DockerImageName.parse("mongo:7.0"));

    @SuppressWarnings("resource")
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"))
            .withExposedPorts(6379);

    static final KafkaContainer KAFKA = new KafkaContainer(DockerImageName.parse("apache/kafka:3.8.1"));

    private static WireMockServer wireMock;

    @LocalServerPort
    private int port;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private MongoTemplate mongoTemplate;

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
        if (!MONGODB.isRunning()) MONGODB.start();
        if (!REDIS.isRunning()) REDIS.start();
        if (!KAFKA.isRunning()) KAFKA.start();
        if (wireMock == null) startWireMock();

        registry.add("spring.data.mongodb.uri", () -> MONGODB.getReplicaSetUrl("notification_db"));
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("eureka.client.enabled", () -> "false");
        registry.add("internal.secret", () -> INTERNAL_SECRET);
        registry.add("spring.cloud.openfeign.client.config.order-service.url", () -> "http://localhost:" + wireMock.port());
        registry.add("spring.cloud.openfeign.client.config.user-service.url", () -> "http://localhost:" + wireMock.port());
    }

    @Test
    void i10_sseStreamSetsNoBufferingHeaderAndProcessesKafkaEventIdempotently() throws Exception {
        wireMock.stubFor(get(urlPathMatching("/internal/users/by-permission"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody("{\"userIds\":[1, 2]}")));

        // 1. Mở kết nối SSE -> xác nhận header X-Accel-Buffering: no
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        HttpRequest sseReq = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/realtime/stream"))
                .header(Headers.INTERNAL_SECRET, INTERNAL_SECRET)
                .header(Headers.USER_ID, "10")
                .header(Headers.USER_ROLE, "CUSTOMER")
                .header(Headers.BRANCH_ID, "1")
                .GET()
                .build();
        HttpResponse<java.io.InputStream> sseRes = client.send(sseReq, HttpResponse.BodyHandlers.ofInputStream());
        assertThat(sseRes.statusCode()).isEqualTo(200);
        assertThat(sseRes.headers().firstValue("X-Accel-Buffering")).contains("no");
        sseRes.body().close();

        // 2. Gửi cùng 1 eventId 2 lần lên Kafka order.events -> chỉ tạo 1 document cho mỗi userId (1 và 2)
        String eventId = UUID.randomUUID().toString();
        String payload = """
                {
                  "eventId": "%s",
                  "eventType": "ORDER_CREATED",
                  "occurredAt": "2026-12-21T10:00:00+07:00",
                  "producer": "order-service",
                  "branchId": 1,
                  "payload": {"id": 501, "code": "MC-261221-0001", "customerName": "An", "status": "PENDING"}
                }
                """.formatted(eventId);
        kafkaTemplate.send(Topics.ORDER_EVENTS, "501", payload).get();
        kafkaTemplate.send(Topics.ORDER_EVENTS, "501", payload).get();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            long count = mongoTemplate.count(
                    Query.query(Criteria.where("eventId").is(eventId)),
                    NotificationDocument.class);
            assertThat(count).isEqualTo(2L);
        });
    }
}
