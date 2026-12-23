package com.example.cafe.notification.config;

import com.example.cafe.notification.document.NotificationDocument;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;
import org.springframework.data.mongodb.core.query.Criteria;

import java.time.Duration;

/**
 * Khởi tạo đầy đủ index MongoDB cho collection `notifications`:
 * 1. Compound index `{ userId: 1, read: 1, createdAt: -1 }` cho truy vấn danh sách & đếm chưa đọc.
 * 2. TTL index `{ expireAt: 1 }` với `expireAfterSeconds = 0` để tự động dọn thông báo hết hạn.
 * 3. Partial unique index `{ eventId: 1, userId: 1, type: 1 }` (chỉ áp dụng khi có `eventId`)
 *    đảm bảo idempotency cho Kafka consumer mà không cần transaction.
 */
@Configuration
public class MongoIndexConfig {
    private static final Logger log = LoggerFactory.getLogger(MongoIndexConfig.class);

    public static final String IDX_USER_READ_CREATED = "idx_user_read_created";
    public static final String IDX_EXPIRE_AT_TTL = "idx_expire_at_ttl";
    public static final String IDX_EVENT_USER_TYPE_UNIQUE = "uq_event_user_type";

    private final MongoTemplate mongoTemplate;

    public MongoIndexConfig(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @PostConstruct
    public void ensureIndexes() {
        try {
            IndexOperations indexOps = mongoTemplate.indexOps(NotificationDocument.class);

            indexOps.ensureIndex(new Index()
                    .named(IDX_USER_READ_CREATED)
                    .on("userId", Sort.Direction.ASC)
                    .on("read", Sort.Direction.ASC)
                    .on("createdAt", Sort.Direction.DESC));

            indexOps.ensureIndex(new Index()
                    .named(IDX_EXPIRE_AT_TTL)
                    .on("expireAt", Sort.Direction.ASC)
                    .expire(Duration.ZERO));

            indexOps.ensureIndex(new Index()
                    .named(IDX_EVENT_USER_TYPE_UNIQUE)
                    .on("eventId", Sort.Direction.ASC)
                    .on("userId", Sort.Direction.ASC)
                    .on("type", Sort.Direction.ASC)
                    .unique()
                    .partial(PartialIndexFilter.of(Criteria.where("eventId").exists(true))));

            log.info("Ensured MongoDB indexes on notifications collection ({}, {}, {})",
                    IDX_USER_READ_CREATED, IDX_EXPIRE_AT_TTL, IDX_EVENT_USER_TYPE_UNIQUE);
        } catch (Exception e) {
            log.warn("Could not ensure MongoDB indexes at startup (will retry on next restart): {}", e.getMessage());
        }
    }
}

