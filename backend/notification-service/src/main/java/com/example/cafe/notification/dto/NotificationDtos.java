package com.example.cafe.notification.dto;

import java.time.OffsetDateTime;

public final class NotificationDtos {
    private NotificationDtos() {}

    public enum NotificationType {
        ORDER_STATUS, ORDER_NEW, CANCEL_REQUEST, REFUND, LOW_STOCK, PROMO, SHIFT, SWAP, SYSTEM
    }

    public record AppNotificationDto(
            Long id,
            NotificationType type,
            String title,
            String body,
            String link,
            boolean read,
            OffsetDateTime createdAt
    ) {}

    public record UnreadCountResponse(long count) {}
}
