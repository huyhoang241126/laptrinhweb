package com.example.cafe.order;

import com.cafe.common.web.Headers;
import com.cafe.events.Topics;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * B13.2c — I6: Transactional Outbox (SKIP LOCKED) đẩy sự kiện ORDER_CREATED lên Kafka topic order.events.
 */
@SpringBootTest(classes = OrderServiceApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrderOutboxKafkaIT {

    private static WireMockServer wireMock;

    @Autowired
    private TestRestTemplate restTemplate;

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

    @Test
    void i6_outboxRelayPublishesOrderCreatedToKafkaAndMarksPublished() {
        wireMock.stubFor(post(urlPathMatching("/internal/products/resolve"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                [{"productId":1,"productName":"Trà đào","basePrice":35000,"available":true,"prepStation":"BAR","options":[]}]
                                """)));
        wireMock.stubFor(get(urlPathMatching("/internal/branches/.*/config"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"id":1,"name":"Mộc Coffee Q1","openTime":"00:00","closeTime":"23:59","pickupSlotMinutes":15,"pickupSlotCapacity":10,"deliveryEnabled":false,"active":true}
                                """)));

        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.set(Headers.INTERNAL_SECRET, "it-internal-secret");
        h.set(Headers.USER_ID, "301");
        h.set(Headers.USER_ROLE, "CUSTOMER");
        h.set(Headers.BRANCH_ID, "1");
        h.set(Headers.IDEMPOTENCY_KEY, "idem-i6-" + UUID.randomUUID());

        Map<String, Object> req = Map.of(
                "channel", "PICKUP",
                "pickupSlot", "15:00",
                "items", List.of(Map.of("productId", 1, "quantity", 1, "selections", List.of()))
        );

        ResponseEntity<Map> created = restTemplate.exchange(
                "/api/orders", HttpMethod.POST, new HttpEntity<>(req, h), Map.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // Chờ OutboxRelay đánh dấu published_at không còn NULL
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            Integer published = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM outbox_event WHERE topic = ? AND published_at IS NOT NULL",
                    Integer.class, Topics.ORDER_EVENTS);
            assertThat(published).isNotNull().isGreaterThanOrEqualTo(1);
        });

        // Xác nhận bản ghi thật xuất hiện trên Kafka topic order.events
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, OrderContainers.KAFKA.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "i6-verify-" + UUID.randomUUID());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of(Topics.ORDER_EVENTS));
            await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
                ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(500));
                assertThat(records.count()).isGreaterThanOrEqualTo(1);
            });
        }
    }
}

