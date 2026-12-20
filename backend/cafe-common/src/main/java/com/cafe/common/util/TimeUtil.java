package com.cafe.common.util;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;

public final class TimeUtil {
    public static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private TimeUtil() {}

    public static OffsetDateTime nowVn(Clock clock) {
        return OffsetDateTime.now(clock.withZone(VN_ZONE));
    }

    public static OffsetDateTime toVn(Instant instant) {
        return instant == null ? null : instant.atZone(VN_ZONE).toOffsetDateTime();
    }

    public static LocalDate todayVn(Clock clock) {
        return LocalDate.now(clock.withZone(VN_ZONE));
    }
}

