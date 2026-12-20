package com.example.cafe.notification.controller;

import com.cafe.common.security.Authenticated;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.example.cafe.notification.dto.NotificationDtos.AppNotificationDto;
import com.example.cafe.notification.dto.NotificationDtos.UnreadCountResponse;
import com.example.cafe.notification.service.NotificationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Authenticated
    @GetMapping
    public PageResponse<AppNotificationDto> list(
            AuthContext user,
            @RequestParam(defaultValue = "false") boolean unread,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return notificationService.list(user, unread, page, size);
    }

    @Authenticated
    @GetMapping("/unread-count")
    public UnreadCountResponse unreadCount(AuthContext user) {
        return new UnreadCountResponse(notificationService.unreadCount(user));
    }

    @Authenticated
    @PostMapping("/{id}/read")
    public AppNotificationDto markRead(AuthContext user, @PathVariable Long id) {
        return notificationService.markRead(user, id);
    }

    @Authenticated
    @PostMapping("/read-all")
    public ResponseEntity<Void> markAllRead(AuthContext user) {
        notificationService.markAllRead(user);
        return ResponseEntity.noContent().build();
    }
}
