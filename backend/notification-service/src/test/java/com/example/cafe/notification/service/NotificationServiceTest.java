package com.example.cafe.notification.service;

import com.cafe.common.error.ErrorCode;
import com.cafe.common.error.ErrorResponse;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.example.cafe.notification.config.NotificationExceptionHandler;
import com.example.cafe.notification.document.NotificationDocument;
import com.example.cafe.notification.dto.NotificationDtos.AppNotificationDto;
import com.example.cafe.notification.dto.NotificationDtos.NotificationType;
import com.example.cafe.notification.repository.NotificationRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.ResponseEntity;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class NotificationServiceTest {

    private NotificationRepository repo;
    private MongoTemplate mongoTemplate;
    private SequenceGeneratorService sequenceGenerator;
    private SseHub sseHub;
    private PermissionHolderLookupService permLookup;
    private Clock clock;
    private NotificationService service;

    @BeforeEach
    void setUp() {
        repo = mock(NotificationRepository.class);
        mongoTemplate = mock(MongoTemplate.class);
        sequenceGenerator = mock(SequenceGeneratorService.class);
        sseHub = mock(SseHub.class);
        permLookup = mock(PermissionHolderLookupService.class);
        clock = Clock.fixed(Instant.parse("2026-12-23T02:00:00Z"), TimeUtil.VN_ZONE);

        service = new NotificationService(repo, mongoTemplate, sequenceGenerator, sseHub, permLookup, clock, 90L);
    }

    @Test
    void createAndPushAssignsSequenceIdExpireAtAndPublishesSse() {
        when(sequenceGenerator.nextSequence(SequenceGeneratorService.NOTIFICATIONS_SEQUENCE)).thenReturn(42L);
        when(repo.insert(any(NotificationDocument.class))).thenAnswer(inv -> inv.getArgument(0));

        AppNotificationDto dto = service.createAndPush(
                10L, NotificationType.ORDER_STATUS, "Đơn mới", "Đơn #1 đã xác nhận", "/orders/1",
                "evt-100", Map.of("orderId", 1L)
        );

        assertThat(dto).isNotNull();
        assertThat(dto.id()).isEqualTo(42L);
        assertThat(dto.type()).isEqualTo(NotificationType.ORDER_STATUS);
        assertThat(dto.read()).isFalse();

        ArgumentCaptor<NotificationDocument> captor = ArgumentCaptor.forClass(NotificationDocument.class);
        verify(repo).insert(captor.capture());
        NotificationDocument saved = captor.getValue();
        assertThat(saved.getId()).isEqualTo(42L);
        assertThat(saved.getEventId()).isEqualTo("evt-100");
        assertThat(saved.getData()).containsEntry("orderId", 1L);
        assertThat(saved.getExpireAt()).isEqualTo(clock.instant().plus(Duration.ofDays(90)));

        verify(sseHub).publishNotification(eq(10L), eq(dto));
    }

    @Test
    void createAndPushSkipsDuplicateKeyExceptionWithoutPublishingSse() {
        when(sequenceGenerator.nextSequence(SequenceGeneratorService.NOTIFICATIONS_SEQUENCE)).thenReturn(43L);
        when(repo.insert(any(NotificationDocument.class)))
                .thenThrow(new DuplicateKeyException("E11000 duplicate key error uq_event_user_type"));

        AppNotificationDto dto = service.createAndPush(
                10L, NotificationType.ORDER_STATUS, "Đơn mới", "Trùng sự kiện", "/orders/1",
                "evt-dup", Map.of("orderId", 1L)
        );

        assertThat(dto).isNull();
        verify(sseHub, never()).publishNotification(any(), any());
    }

    @Test
    void markAllReadUsesMongoTemplateUpdateMulti() {
        AuthContext customer = new AuthContext(15L, "CUSTOMER", Set.of(), 1L, null, null);

        service.markAllRead(customer);

        verify(mongoTemplate).updateMulti(any(Query.class), any(Update.class), eq(NotificationDocument.class));
    }

    @Test
    void exceptionHandlerMapsDataAccessExceptionTo503ServiceUnavailable() {
        NotificationExceptionHandler handler = new NotificationExceptionHandler(clock);
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getRequestURI()).thenReturn("/api/notifications");

        ResponseEntity<ErrorResponse> res = handler.handleMongoUnavailable(
                new DataAccessResourceFailureException("Timed out after 3000 ms while waiting for a server"), req);

        assertThat(res.getStatusCode().value()).isEqualTo(503);
        assertThat(res.getBody()).isNotNull();
        assertThat(res.getBody().code()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE.name());
        assertThat(res.getBody().status()).isEqualTo(503);
    }
}
