package com.example.cafe.order;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Bộ singleton Testcontainers dùng chung cho các kiểm thử tích hợp của order-service (B13.2c).
 */
public final class OrderContainers {

    public static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.4"))
            .withDatabaseName("order_db")
            .withUsername("order_app")
            .withPassword("order_pass");

    @SuppressWarnings("resource")
    public static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"))
            .withExposedPorts(6379);

    public static final KafkaContainer KAFKA = new KafkaContainer(DockerImageName.parse("apache/kafka:3.8.1"));

    private OrderContainers() {}

    public static void startAll() {
        if (!MYSQL.isRunning()) {
            MYSQL.start();
        }
        if (!REDIS.isRunning()) {
            REDIS.start();
        }
        if (!KAFKA.isRunning()) {
            KAFKA.start();
        }
    }

    public static void registerProperties(DynamicPropertyRegistry registry, int wireMockPort) {
        startAll();
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("eureka.client.enabled", () -> "false");
        registry.add("cafe.internal-secret", () -> "it-internal-secret");
        registry.add("spring.cloud.openfeign.client.config.product-service.url",
                () -> "http://localhost:" + wireMockPort);
        registry.add("spring.cloud.openfeign.client.config.store-service.url",
                () -> "http://localhost:" + wireMockPort);
    }
}

