package com.example.cafe.order.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Giữ chỗ khung giờ PICKUP trên Redis bằng script Lua nguyên tử (B8):
 * khoá pickup:slot:{branchId}:{yyyyMMddHHmm}, EXPIRE đến hết khung + 1 giờ.
 */
@Service
public class PickupSlotService {

    private static final DateTimeFormatter SLOT_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmm");

    private static final DefaultRedisScript<Long> RESERVE_SCRIPT = new DefaultRedisScript<>(
            "local current = tonumber(redis.call('GET', KEYS[1]) or '0') " +
            "local max = tonumber(ARGV[1]) " +
            "if current >= max then return -1 end " +
            "local nextVal = redis.call('INCR', KEYS[1]) " +
            "redis.call('EXPIRE', KEYS[1], tonumber(ARGV[2])) " +
            "return nextVal",
            Long.class
    );

    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "local current = tonumber(redis.call('GET', KEYS[1]) or '0') " +
            "if current <= 0 then return 0 end " +
            "return redis.call('DECR', KEYS[1])",
            Long.class
    );

    private final StringRedisTemplate redis;
    private final Clock clock;

    public PickupSlotService(StringRedisTemplate redis, Clock clock) {
        this.redis = redis;
        this.clock = clock;
    }

    public String slotKey(long branchId, OffsetDateTime slotStart) {
        ZonedDateTime vn = slotStart.atZoneSameInstant(TimeUtil.VN_ZONE);
        return "pickup:slot:" + branchId + ":" + vn.format(SLOT_FMT);
    }

    public String slotKey(long branchId, Instant slotStart) {
        ZonedDateTime vn = slotStart.atZone(TimeUtil.VN_ZONE);
        return "pickup:slot:" + branchId + ":" + vn.format(SLOT_FMT);
    }

    public int getCurrentCount(long branchId, OffsetDateTime slotStart) {
        String raw = redis.opsForValue().get(slotKey(branchId, slotStart));
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public String reserve(long branchId, OffsetDateTime slotStart, int slotMinutes, int maxOrdersPerSlot) {
        String key = slotKey(branchId, slotStart);
        Instant expireAt = slotStart.toInstant().plus(Duration.ofMinutes(slotMinutes)).plus(Duration.ofHours(1));
        long ttlSeconds = Math.max(60L, Duration.between(clock.instant(), expireAt).getSeconds());

        Long result = redis.execute(
                RESERVE_SCRIPT,
                List.of(key),
                String.valueOf(maxOrdersPerSlot),
                String.valueOf(ttlSeconds)
        );
        if (result == null || result < 0) {
            throw new ApiException(ErrorCode.SLOT_FULL, "Khung giờ nhận đã đầy");
        }
        return key;
    }

    public void release(String slotKey) {
        if (slotKey == null || slotKey.isBlank()) {
            return;
        }
        try {
            redis.execute(RELEASE_SCRIPT, List.of(slotKey));
        } catch (Exception ignored) {
        }
    }

    public void release(long branchId, Instant pickupAt) {
        if (pickupAt == null) {
            return;
        }
        release(slotKey(branchId, pickupAt));
    }
}
