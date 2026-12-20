package com.example.cafe.notification.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.example.cafe.notification.dto.NotificationDtos.AppNotificationDto;
import com.example.cafe.notification.dto.NotificationDtos.NotificationType;
import com.example.cafe.notification.entity.NotificationEntity;
import com.example.cafe.notification.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
public class NotificationService {
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository repo;
    private final SseHub sseHub;
    private final PermissionHolderLookupService permLookup;
    private final Clock clock;

    public NotificationService(NotificationRepository repo,
                               SseHub sseHub,
                               PermissionHolderLookupService permLookup,
                               Clock clock) {
        this.repo = repo;
        this.sseHub = sseHub;
        this.permLookup = permLookup;
        this.clock = clock;
    }

    public PageResponse<AppNotificationDto> list(AuthContext user, boolean unreadOnly, int page, int size) {
        requireNotGuest(user);
        int safeSize = Math.min(Math.max(size, 1), 100);
        PageRequest pr = PageRequest.of(Math.max(page, 0), safeSize);
        Page<NotificationEntity> res = unreadOnly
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

    @Transactional
    public AppNotificationDto markRead(AuthContext user, Long id) {
        requireNotGuest(user);
        NotificationEntity entity = repo.findById(id).orElseThrow(ApiException::notFound);
        if (!user.userId().equals(entity.getUserId())) {
            throw ApiException.notFound();
        }
        if (!entity.isRead()) {
            entity.setRead(true);
            entity = repo.save(entity);
        }
        return toDto(entity);
    }

    @Transactional
    public void markAllRead(AuthContext user) {
        requireNotGuest(user);
        repo.markAllReadByUserId(user.userId());
    }

    @Transactional
    public AppNotificationDto createAndPush(Long userId, NotificationType type, String title, String body, String link) {
        if (userId == null || userId <= 0) return null;
        NotificationEntity e = new NotificationEntity();
        e.setUserId(userId);
        e.setType(type);
        e.setTitle(title);
        e.setBody(body);
        e.setLink(link);
        e.setRead(false);
        e.setCreatedAt(clock.instant());
        e = repo.save(e);

        AppNotificationDto dto = toDto(e);
        sseHub.publishNotification(userId, dto);
        return dto;
    }

    @Transactional
    public void notifyPermissionHolders(String perm, NotificationType type, String title, String body, String link) {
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
        notifyUsers(targetIds, type, title, body, link);
    }

    private void notifyUsers(Collection<Long> userIds, NotificationType type, String title, String body, String link) {
        for (Long uid : userIds) {
            createAndPush(uid, type, title, body, link);
        }
    }

    private void requireNotGuest(AuthContext user) {
        user.requireAuthenticated();
        if (user.isGuest()) {
            throw ApiException.forbidden("Khách vãng lai không có quyền sử dụng thông báo");
        }
    }

    private AppNotificationDto toDto(NotificationEntity e) {
        return new AppNotificationDto(
                e.getId(),
                e.getType(),
                e.getTitle(),
                e.getBody(),
                e.getLink(),
                e.isRead(),
                TimeUtil.toVn(e.getCreatedAt())
        );
    }
}
