package com.example.cafe.notification.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.example.cafe.notification.document.NotificationDocument;
import com.example.cafe.notification.dto.NotificationDtos.AppNotificationDto;
import com.example.cafe.notification.dto.NotificationDtos.NotificationType;
import com.example.cafe.notification.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class NotificationService {
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository repo;
    private final MongoTemplate mongoTemplate;
    private final SequenceGeneratorService sequenceGenerator;
    private final SseHub sseHub;
    private final PermissionHolderLookupService permLookup;
    private final Clock clock;
    private final long retentionDays;

    public NotificationService(NotificationRepository repo,
                               MongoTemplate mongoTemplate,
                               SequenceGeneratorService sequenceGenerator,
                               SseHub sseHub,
                               PermissionHolderLookupService permLookup,
                               Clock clock,
                               @Value("${app.notification.retention-days:90}") long retentionDays) {
        this.repo = repo;
        this.mongoTemplate = mongoTemplate;
        this.sequenceGenerator = sequenceGenerator;
        this.sseHub = sseHub;
        this.permLookup = permLookup;
        this.clock = clock;
        this.retentionDays = retentionDays > 0 ? retentionDays : 90L;
    }

    public PageResponse<AppNotificationDto> list(AuthContext user, boolean unreadOnly, int page, int size) {
        requireNotGuest(user);
        int safeSize = Math.min(Math.max(size, 1), 100);
        PageRequest pr = PageRequest.of(Math.max(page, 0), safeSize);
        Page<NotificationDocument> res = unreadOnly
                ? repo.findByUserIdAndReadFalseOrderByCreatedAtDesc(user.userId(), pr)
                : repo.findByUserIdOrderByCreatedAtDesc(user.userId(), pr);
        return new PageResponse<>(
                res.getContent().stream().map(this::toDto).toList(),
                res.getNumber(),
                res.getSize(),
                res.getTotalElements(),
                res.getTotalPages()
        );
    }

    public long unreadCount(AuthContext user) {
        requireNotGuest(user);
        return repo.countByUserIdAndReadFalse(user.userId());
    }

    public AppNotificationDto markRead(AuthContext user, Long id) {
        requireNotGuest(user);
        NotificationDocument doc = repo.findById(id).orElseThrow(ApiException::notFound);
        if (!user.userId().equals(doc.getUserId())) {
            throw ApiException.notFound();
        }
        if (!doc.isRead()) {
            doc.setRead(true);
            doc = repo.save(doc);
        }
        return toDto(doc);
    }

    public void markAllRead(AuthContext user) {
        requireNotGuest(user);
        Query query = Query.query(Criteria.where("userId").is(user.userId()).and("read").is(false));
        Update update = Update.update("read", true);
        mongoTemplate.updateMulti(query, update, NotificationDocument.class);
    }

    public AppNotificationDto createAndPush(Long userId, NotificationType type, String title, String body, String link) {
        return createAndPush(userId, type, title, body, link, null, null);
    }

    public AppNotificationDto createAndPush(Long userId,
                                            NotificationType type,
                                            String title,
                                            String body,
                                            String link,
                                            String eventId,
                                            Map<String, Object> data) {
        if (userId == null || userId <= 0) return null;

        Instant now = clock.instant();
        NotificationDocument doc = new NotificationDocument();
        doc.setId(sequenceGenerator.nextSequence(SequenceGeneratorService.NOTIFICATIONS_SEQUENCE));
        doc.setUserId(userId);
        doc.setType(type.name());
        doc.setTitle(title);
        doc.setBody(body);
        doc.setLink(link);
        doc.setRead(false);
        doc.setCreatedAt(now);
        doc.setExpireAt(now.plus(Duration.ofDays(retentionDays)));
        if (data != null && !data.isEmpty()) {
            doc.setData(data);
        }
        if (eventId != null && !eventId.isBlank()) {
            doc.setEventId(eventId);
        }

        try {
            doc = repo.insert(doc);
        } catch (DuplicateKeyException ex) {
            log.debug("Duplicate notification skipped (eventId={}, userId={}, type={})", eventId, userId, type);
            return null;
        }

        AppNotificationDto dto = toDto(doc);
        sseHub.publishNotification(userId, dto);
        return dto;
    }

    public void notifyPermissionHolders(String perm, NotificationType type, String title, String body, String link) {
        notifyPermissionHolders(perm, type, title, body, link, null, null);
    }

    public void notifyPermissionHolders(String perm,
                                        NotificationType type,
                                        String title,
                                        String body,
                                        String link,
                                        String eventId,
                                        Map<String, Object> data) {
        Set<Long> targetIds = new LinkedHashSet<>();
        try {
            List<Long> fromUserService = permLookup.getUserIdsByPermission(perm);
            if (fromUserService != null) {
                targetIds.addAll(fromUserService);
            }
        } catch (Exception e) {
            log.warn("Could not query user-service by-permission={} (falling back to connected SSE users): {}",
                    perm, e.getMessage());
            targetIds.addAll(sseHub.connectedUserIdsWithPerm(perm));
        }
        notifyUsers(targetIds, type, title, body, link, eventId, data);
    }

    private void notifyUsers(Collection<Long> userIds,
                             NotificationType type,
                             String title,
                             String body,
                             String link,
                             String eventId,
                             Map<String, Object> data) {
        for (Long uid : userIds) {
            createAndPush(uid, type, title, body, link, eventId, data);
        }
    }

    private void requireNotGuest(AuthContext user) {
        user.requireAuthenticated();
        if (user.isGuest()) {
            throw ApiException.forbidden("Khách vãng lai không có quyền sử dụng thông báo");
        }
    }

    private AppNotificationDto toDto(NotificationDocument doc) {
        NotificationType parsedType;
        try {
            parsedType = NotificationType.valueOf(doc.getType());
        } catch (Exception e) {
            parsedType = NotificationType.SYSTEM;
        }
        return new AppNotificationDto(
                doc.getId(),
                parsedType,
                doc.getTitle(),
                doc.getBody(),
                doc.getLink(),
                doc.isRead(),
                TimeUtil.toVn(doc.getCreatedAt())
        );
    }
}
