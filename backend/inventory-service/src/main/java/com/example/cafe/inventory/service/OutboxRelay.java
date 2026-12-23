package com.example.cafe.inventory.service;

import com.example.cafe.inventory.entity.OutboxEventEntity;
import com.example.cafe.inventory.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Outbox Relay: đọc tối đa 100 dòng sent_at IS NULL bằng FOR UPDATE SKIP LOCKED mỗi 500ms,
 * gửi Kafka đồng bộ lên inventory.events / audit.events, đánh dấu sent_at, dọn dòng > 3 ngày.
 */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int BATCH_SIZE = 100;
    private static final Duration RETENTION = Duration.ofDays(3);

    private final OutboxEventRepository outboxRepo;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final Clock clock;

    public OutboxRelay(OutboxEventRepository outboxRepo,
                       KafkaTemplate<String, String> kafkaTemplate,
                       Clock clock) {
        this.outboxRepo = outboxRepo;
        this.kafkaTemplate = kafkaTemplate;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 500)
    @Transactional
    public void relayPending() {
        List<OutboxEventEntity> batch = outboxRepo.findPendingForUpdate(BATCH_SIZE);
        if (batch.isEmpty()) {
            return;
        }
        for (OutboxEventEntity event : batch) {
            try {
                kafkaTemplate.send(event.getTopic(), event.getPartitionKey(), event.getPayloadJson())
                        .get(10, TimeUnit.SECONDS);
                event.setSentAt(clock.instant());
                outboxRepo.save(event);
            } catch (Exception e) {
                log.warn("Outbox relay failed for eventId={} topic={}: {}",
                        event.getEventId(), event.getTopic(), e.getMessage());
                break;
            }
        }
    }

    @Scheduled(fixedDelay = 3_600_000)
    @Transactional
    public void cleanupSent() {
        Instant cutoff = clock.instant().minus(RETENTION);
        int deleted = outboxRepo.deleteSentBefore(cutoff);
        if (deleted > 0) {
            log.info("Cleaned up {} sent outbox_event rows older than 3 days", deleted);
        }
    }
}
