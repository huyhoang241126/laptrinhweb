package com.example.cafe.notification;

import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.example.cafe.notification.config.MongoIndexConfig;
import com.example.cafe.notification.document.NotificationDocument;
import com.example.cafe.notification.dto.NotificationDtos.AppNotificationDto;
import com.example.cafe.notification.dto.NotificationDtos.NotificationType;
import com.example.cafe.notification.repository.NotificationRepository;
import com.example.cafe.notification.service.NotificationService;
import com.example.cafe.notification.service.SequenceGeneratorService;
import com.example.cafe.notification.service.SseHub;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexInfo;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lab 8 Integration Test với Testcontainers MongoDB 7.0:
 * - 20 luồng đồng thời sinh ID tăng dần không trùng từ collection `counters`.
 * - Sự kiện trùng (eventId, userId, type) chỉ tạo đúng 1 thông báo nhờ partial unique index.
 * - Phân trang, sắp xếp createdAt DESC, đếm chưa đọc, đánh dấu đã đọc tất cả (updateMulti).
 * - Xác minh sự tồn tại của compound index, TTL index (expireAfterSeconds = 0) và partial unique index.
 */
@SpringBootTest(
        classes = NotificationServiceApplication.class,
        properties = {
                "eureka.client.enabled=false",
                "spring.kafka.listener.auto-startup=false"
        }
)
class NotificationMongoIT {

    static final MongoDBContainer MONGODB = new MongoDBContainer(DockerImageName.parse("mongo:7.0"));

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        if (!MONGODB.isRunning()) MONGODB.start();
        registry.add("spring.data.mongodb.uri", () -> MONGODB.getReplicaSetUrl("notification_db"));
    }

    @MockBean
    private SseHub sseHub;

    @Autowired
    private SequenceGeneratorService sequenceGenerator;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private MongoIndexConfig mongoIndexConfig;

    @BeforeEach
    void cleanCollections() {
        mongoTemplate.dropCollection("notifications");
        mongoTemplate.dropCollection("counters");
        mongoIndexConfig.ensureIndexes();
    }

    @Test
    void concurrentCounterGenerates20UniqueSequentialIds() throws Exception {
        int threads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Callable<Long>> tasks = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                tasks.add(() -> sequenceGenerator.nextSequence(SequenceGeneratorService.NOTIFICATIONS_SEQUENCE));
            }
            List<Future<Long>> futures = pool.invokeAll(tasks);
            Set<Long> ids = new HashSet<>();
            for (Future<Long> f : futures) {
                ids.add(f.get());
            }
            assertThat(ids).hasSize(threads);
            assertThat(ids).containsExactlyInAnyOrder(
                    1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L,
                    11L, 12L, 13L, 14L, 15L, 16L, 17L, 18L, 19L, 20L
            );
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void duplicateEventCreatesOnlyOneNotification() {
        AppNotificationDto first = notificationService.createAndPush(
                101L, NotificationType.ORDER_STATUS, "Cập nhật đơn", "Đơn đã xác nhận",
                "/orders/1", "evt-unique-001", Map.of("orderId", 1L)
        );
        AppNotificationDto duplicate = notificationService.createAndPush(
                101L, NotificationType.ORDER_STATUS, "Cập nhật đơn", "Đơn đã xác nhận",
                "/orders/1", "evt-unique-001", Map.of("orderId", 1L)
        );

        assertThat(first).isNotNull();
        assertThat(duplicate).isNull();
        assertThat(notificationRepository.count()).isEqualTo(1L);
    }

    @Test
    void paginationOrderingUnreadCountAndMarkAllRead() {
        AuthContext user = new AuthContext(202L, "CUSTOMER", Set.of(), 1L, null, null);
        Instant base = Instant.parse("2026-12-23T01:00:00Z");

        for (int i = 1; i <= 5; i++) {
            NotificationDocument doc = new NotificationDocument();
            doc.setId(sequenceGenerator.nextSequence(SequenceGeneratorService.NOTIFICATIONS_SEQUENCE));
            doc.setUserId(202L);
            doc.setType(NotificationType.ORDER_STATUS.name());
            doc.setTitle("Thông báo #" + i);
            doc.setBody("Nội dung " + i);
            doc.setLink("/orders/" + i);
            doc.setRead(false);
            doc.setCreatedAt(base.plusSeconds(i * 60L));
            doc.setExpireAt(base.plusSeconds(i * 60L + 86400L));
            notificationRepository.insert(doc);
        }

        assertThat(notificationService.unreadCount(user)).isEqualTo(5L);

        PageResponse<AppNotificationDto> page0 = notificationService.list(user, false, 0, 2);
        assertThat(page0.totalElements()).isEqualTo(5L);
        assertThat(page0.totalPages()).isEqualTo(3);
        assertThat(page0.content()).extracting(AppNotificationDto::title)
                .containsExactly("Thông báo #5", "Thông báo #4");

        // Đánh dấu 1 thông báo đã đọc
        Long newestId = page0.content().get(0).id();
        AppNotificationDto marked = notificationService.markRead(user, newestId);
        assertThat(marked.read()).isTrue();
        assertThat(notificationService.unreadCount(user)).isEqualTo(4L);

        // Đánh dấu đã đọc tất cả
        notificationService.markAllRead(user);
        assertThat(notificationService.unreadCount(user)).isEqualTo(0L);
        assertThat(notificationService.list(user, true, 0, 10).content()).isEmpty();
    }

    @Test
    void requiredIndexesExistWithTtlAndPartialUniqueFilter() {
        List<IndexInfo> indexes = mongoTemplate.indexOps(NotificationDocument.class).getIndexInfo();

        IndexInfo compoundIdx = indexes.stream()
                .filter(i -> MongoIndexConfig.IDX_USER_READ_CREATED.equals(i.getName()))
                .findFirst()
                .orElseThrow();
        assertThat(compoundIdx.getIndexFields()).hasSize(3);

        IndexInfo ttlIdx = indexes.stream()
                .filter(i -> MongoIndexConfig.IDX_EXPIRE_AT_TTL.equals(i.getName()))
                .findFirst()
                .orElseThrow();
        assertThat(ttlIdx.getExpireAfter()).isPresent();
        assertThat(ttlIdx.getExpireAfter().get().toSeconds()).isZero();

        IndexInfo partialUniqueIdx = indexes.stream()
                .filter(i -> MongoIndexConfig.IDX_EVENT_USER_TYPE_UNIQUE.equals(i.getName()))
                .findFirst()
                .orElseThrow();
        assertThat(partialUniqueIdx.isUnique()).isTrue();
        assertThat(partialUniqueIdx.getPartialFilterExpression()).isNotBlank();
        assertThat(partialUniqueIdx.getPartialFilterExpression()).contains("eventId");
    }
}
