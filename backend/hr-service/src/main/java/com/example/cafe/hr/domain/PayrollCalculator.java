package com.example.cafe.hr.domain;

import com.cafe.common.util.TimeUtil;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lớp thuần tính bảng lương theo quy tắc H8.7 (U10):
 * - Tách 8 giờ đầu (480 phút) mỗi ngày theo múi Asia/Ho_Chi_Minh thành regularMinutes, phần vượt là overtimeMinutes.
 * - Hỗ trợ ca qua nửa đêm (tách phút theo từng ngày VN và chỉ tính phần nằm trong tháng yêu cầu).
 * - gross = (long) Math.floor(hourlyRate * (regularMinutes + 1.5 * overtimeMinutes) / 60.0), net = gross.
 * - Dòng đã finalized=true không bị tính lại.
 */
public final class PayrollCalculator {

    public static final int REGULAR_DAILY_LIMIT_MINUTES = 8 * 60; // 480
    public static final double OVERTIME_MULTIPLIER = 1.5;
    public static final ZoneId VN_ZONE = TimeUtil.VN_ZONE;

    private PayrollCalculator() {}

    public record AttendanceInterval(Instant checkIn, Instant checkOut) {}

    public record PayrollSnapshot(
            int regularMinutes,
            int overtimeMinutes,
            long hourlyRate,
            long gross,
            long net,
            boolean finalized
    ) {}

    public static PayrollSnapshot calculate(YearMonth month, long hourlyRate, List<AttendanceInterval> intervals) {
        if (month == null) {
            throw new IllegalArgumentException("month must not be null");
        }
        long effectiveRate = Math.max(0L, hourlyRate);
        Map<LocalDate, Long> secondsByVnDay = new HashMap<>();

        if (intervals != null) {
            for (AttendanceInterval interval : intervals) {
                if (interval == null || interval.checkIn() == null || interval.checkOut() == null) {
                    continue;
                }
                if (!interval.checkOut().isAfter(interval.checkIn())) {
                    continue;
                }
                accumulateByVnDay(interval.checkIn(), interval.checkOut(), month, secondsByVnDay);
            }
        }

        int regularMinutes = 0;
        int overtimeMinutes = 0;
        for (long totalSeconds : secondsByVnDay.values()) {
            long dayMinutes = totalSeconds / 60L;
            long dayRegular = Math.min(REGULAR_DAILY_LIMIT_MINUTES, dayMinutes);
            long dayOvertime = Math.max(0L, dayMinutes - REGULAR_DAILY_LIMIT_MINUTES);
            regularMinutes += (int) dayRegular;
            overtimeMinutes += (int) dayOvertime;
        }

        long gross = computeGross(effectiveRate, regularMinutes, overtimeMinutes);
        return new PayrollSnapshot(regularMinutes, overtimeMinutes, effectiveRate, gross, gross, false);
    }

    /**
     * Nếu dòng hiện tại đã finalized=true thì giữ nguyên không tính lại.
     */
    public static PayrollSnapshot calculateOrKeepFinalized(
            PayrollSnapshot existing,
            YearMonth month,
            long hourlyRate,
            List<AttendanceInterval> intervals) {
        if (existing != null && existing.finalized()) {
            return existing;
        }
        return calculate(month, hourlyRate, intervals);
    }

    public static long computeGross(long hourlyRate, int regularMinutes, int overtimeMinutes) {
        return (long) Math.floor(hourlyRate * (regularMinutes + OVERTIME_MULTIPLIER * overtimeMinutes) / 60.0);
    }

    private static void accumulateByVnDay(
            Instant checkIn,
            Instant checkOut,
            YearMonth targetMonth,
            Map<LocalDate, Long> secondsByVnDay) {
        ZonedDateTime cursor = checkIn.atZone(VN_ZONE);
        ZonedDateTime end = checkOut.atZone(VN_ZONE);

        while (cursor.isBefore(end)) {
            LocalDate day = cursor.toLocalDate();
            ZonedDateTime nextMidnight = day.plusDays(1).atStartOfDay(VN_ZONE);
            ZonedDateTime segmentEnd = end.isBefore(nextMidnight) ? end : nextMidnight;
            long seconds = Duration.between(cursor, segmentEnd).getSeconds();
            if (seconds > 0 && YearMonth.from(day).equals(targetMonth)) {
                secondsByVnDay.merge(day, seconds, Long::sum);
            }
            cursor = segmentEnd;
        }
    }
}
