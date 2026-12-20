package com.cafe.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Phong bì chuẩn cho mọi sự kiện Kafka (B9).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EventEnvelope<T>(
        String eventId,
        String eventType,
        int version,
        OffsetDateTime occurredAt,
        String traceId,
        String producer,
        T payload
) {
    public static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    public static <T> EventEnvelope<T> of(String eventType, String producer, String traceId, T payload, Clock clock) {
        return new EventEnvelope<>(
                UUID.randomUUID().toString(),
                eventType,
                1,
                OffsetDateTime.now(clock.withZone(VN_ZONE)),
                traceId == null ? "" : traceId,
                producer,
                payload
        );
    }
}

