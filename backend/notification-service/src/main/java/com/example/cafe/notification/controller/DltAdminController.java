package com.example.cafe.notification.controller;

import com.cafe.events.Topics;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Endpoint nội bộ phục vụ demo Lab 3 (B9): đếm số bản ghi hiện có trong các topic .DLT khi DEMO_ENDPOINTS=true.
 */
@RestController
@RequestMapping("/internal/admin")
@ConditionalOnProperty(name = "app.demo-endpoints", havingValue = "true")
public class DltAdminController {
    private static final Logger log = LoggerFactory.getLogger(DltAdminController.class);
    private static final List<String> MONITORED_DLTS = List.of(
            Topics.dlt(Topics.ORDER_EVENTS),
            Topics.dlt(Topics.TABLE_EVENTS),
            Topics.dlt(Topics.MENU_EVENTS),
            Topics.dlt(Topics.PAYMENT_EVENTS),
            Topics.dlt(Topics.INVENTORY_EVENTS),
            Topics.dlt(Topics.REVIEW_EVENTS)
    );

    private final ConsumerFactory<String, String> consumerFactory;

    public DltAdminController(ConsumerFactory<String, String> consumerFactory) {
        this.consumerFactory = consumerFactory;
    }

    @GetMapping("/dlt")
    public Map<String, Object> getDltCounts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        long total = 0L;
        try (Consumer<String, String> consumer = consumerFactory.createConsumer("notification-dlt-inspector", null)) {
            for (String dltTopic : MONITORED_DLTS) {
                long topicCount = 0L;
                List<PartitionInfo> partitions = consumer.partitionsFor(dltTopic, Duration.ofSeconds(3));
                if (partitions != null && !partitions.isEmpty()) {
                    List<TopicPartition> tps = partitions.stream()
                            .map(p -> new TopicPartition(dltTopic, p.partition()))
                            .toList();
                    Map<TopicPartition, Long> beginning = consumer.beginningOffsets(tps, Duration.ofSeconds(3));
                    Map<TopicPartition, Long> end = consumer.endOffsets(tps, Duration.ofSeconds(3));
                    for (TopicPartition tp : tps) {
                        long beginOffset = beginning.getOrDefault(tp, 0L);
                        long endOffset = end.getOrDefault(tp, 0L);
                        topicCount += Math.max(0L, endOffset - beginOffset);
                    }
                }
                counts.put(dltTopic, topicCount);
                total += topicCount;
            }
        } catch (Exception e) {
            log.warn("Failed to inspect DLT topics: {}", e.getMessage());
            for (String dltTopic : MONITORED_DLTS) {
                counts.putIfAbsent(dltTopic, 0L);
            }
        }
        return Map.of("total", total, "topics", counts);
    }
}
