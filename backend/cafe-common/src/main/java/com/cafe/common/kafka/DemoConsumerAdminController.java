package com.cafe.common.kafka;

import com.cafe.common.error.ApiException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Endpoint nội bộ phục vụ demo Lab 3 (B9): pause/resume Kafka consumer khi DEMO_ENDPOINTS=true.
 */
@RestController
@RequestMapping("/internal/admin/consumers")
@ConditionalOnProperty(name = "app.demo-endpoints", havingValue = "true")
@ConditionalOnBean(KafkaListenerEndpointRegistry.class)
public class DemoConsumerAdminController {

    private final KafkaListenerEndpointRegistry registry;

    public DemoConsumerAdminController(KafkaListenerEndpointRegistry registry) {
        this.registry = registry;
    }

    @PostMapping("/{listenerId}/pause")
    public Map<String, Object> pause(@PathVariable String listenerId) {
        MessageListenerContainer container = registry.getListenerContainer(listenerId);
        if (container == null) {
            throw ApiException.notFound("Không tìm thấy listener: " + listenerId);
        }
        container.pause();
        return Map.of("listenerId", listenerId, "paused", true);
    }

    @PostMapping("/{listenerId}/resume")
    public Map<String, Object> resume(@PathVariable String listenerId) {
        MessageListenerContainer container = registry.getListenerContainer(listenerId);
        if (container == null) {
            throw ApiException.notFound("Không tìm thấy listener: " + listenerId);
        }
        container.resume();
        return Map.of("listenerId", listenerId, "paused", false);
    }
}

