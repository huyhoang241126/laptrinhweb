package com.example.cafe.hr;

import com.example.cafe.hr.domain.PayrollCalculator;
import com.example.cafe.hr.domain.PayrollCalculator.AttendanceInterval;
import com.example.cafe.hr.domain.PayrollCalculator.PayrollSnapshot;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * U10: Kiểm thử công thức bảng lương H8.7, ranh giới 8 giờ vs 10 giờ,
 * ca qua nửa đêm theo giờ VN và dòng đã finalized không bị tính lại.
 */
class PayrollCalculatorTest {

    private static Instant vn(int year, int month, int day, int hour, int minute) {
        return ZonedDateTime.of(year, month, day, hour, minute, 0, 0, PayrollCalculator.VN_ZONE).toInstant();
    }

    @Test
    void exact8Hours_allRegularNoOvertime() {
        YearMonth ym = YearMonth.of(2026, 5);
        List<AttendanceInterval> intervals = List.of(
                new AttendanceInterval(vn(2026, 5, 10, 8, 0), vn(2026, 5, 10, 16, 0))
        );

        PayrollSnapshot result = PayrollCalculator.calculate(ym, 30_000L, intervals);

        assertEquals(480, result.regularMinutes());
        assertEquals(0, result.overtimeMinutes());
        assertEquals(240_000L, result.gross());
        assertEquals(240_000L, result.net());
        assertFalse(result.finalized());
    }

    @Test
    void tenHoursSingleDay_splits8RegularAnd2Overtime() {
        YearMonth ym = YearMonth.of(2026, 5);
        List<AttendanceInterval> intervals = List.of(
                new AttendanceInterval(vn(2026, 5, 10, 8, 0), vn(2026, 5, 10, 18, 0))
        );

        PayrollSnapshot result = PayrollCalculator.calculate(ym, 30_000L, intervals);

        assertEquals(480, result.regularMinutes());
        assertEquals(120, result.overtimeMinutes());
        // 30_000 * (480 + 1.5 * 120) / 60 = 30_000 * 11 = 330_000
        assertEquals(330_000L, result.gross());
        assertEquals(330_000L, result.net());
    }

    @Test
    void overnightShift_splitsMinutesByVnDate() {
        YearMonth ym = YearMonth.of(2026, 5);
        // 20:00 ngày 10/05 -> 06:00 ngày 11/05 (4h ngày 10 + 6h ngày 11 = 10h, mỗi ngày <= 8h -> 0 OT)
        List<AttendanceInterval> intervals = List.of(
                new AttendanceInterval(vn(2026, 5, 10, 20, 0), vn(2026, 5, 11, 6, 0))
        );

        PayrollSnapshot result = PayrollCalculator.calculate(ym, 40_000L, intervals);

        assertEquals(600, result.regularMinutes());
        assertEquals(0, result.overtimeMinutes());
        assertEquals(400_000L, result.gross());
        assertEquals(400_000L, result.net());
    }

    @Test
    void overnightShift_withOvertimeOnFirstDay() {
        YearMonth ym = YearMonth.of(2026, 5);
        // 14:00 ngày 10/05 -> 02:00 ngày 11/05 (10h ngày 10 = 8h reg + 2h OT; 2h ngày 11 = 2h reg)
        List<AttendanceInterval> intervals = List.of(
                new AttendanceInterval(vn(2026, 5, 10, 14, 0), vn(2026, 5, 11, 2, 0))
        );

        PayrollSnapshot result = PayrollCalculator.calculate(ym, 30_000L, intervals);

        assertEquals(600, result.regularMinutes());
        assertEquals(120, result.overtimeMinutes());
        // 30_000 * (600 + 1.5 * 120) / 60 = 30_000 * 13 = 390_000
        assertEquals(390_000L, result.gross());
    }

    @Test
    void overnightShift_crossingMonthBoundary_countsOnlyTargetMonth() {
        YearMonth may = YearMonth.of(2026, 5);
        // 22:00 ngày 30/04 -> 06:00 ngày 01/05: chỉ tính 6h (360 phút) thuộc tháng 5
        List<AttendanceInterval> intervals = List.of(
                new AttendanceInterval(vn(2026, 4, 30, 22, 0), vn(2026, 5, 1, 6, 0))
        );

        PayrollSnapshot result = PayrollCalculator.calculate(may, 30_000L, intervals);

        assertEquals(360, result.regularMinutes());
        assertEquals(0, result.overtimeMinutes());
        assertEquals(180_000L, result.gross());
    }

    @Test
    void grossUsesFloorRounding() {
        YearMonth ym = YearMonth.of(2026, 5);
        // 25_001 * 30 / 60.0 = 12_500.5 -> floor = 12_500
        List<AttendanceInterval> intervals = List.of(
                new AttendanceInterval(vn(2026, 5, 10, 8, 0), vn(2026, 5, 10, 8, 30))
        );

        PayrollSnapshot result = PayrollCalculator.calculate(ym, 25_001L, intervals);

        assertEquals(12_500L, result.gross());
        assertEquals(12_500L, result.net());
    }

    @Test
    void finalizedLine_isNotRecalculated() {
        YearMonth ym = YearMonth.of(2026, 5);
        PayrollSnapshot locked = new PayrollSnapshot(480, 0, 30_000L, 240_000L, 240_000L, true);
        List<AttendanceInterval> newIntervals = List.of(
                new AttendanceInterval(vn(2026, 5, 10, 8, 0), vn(2026, 5, 10, 20, 0))
        );

        PayrollSnapshot result = PayrollCalculator.calculateOrKeepFinalized(locked, ym, 50_000L, newIntervals);

        assertSame(locked, result);
        assertEquals(240_000L, result.gross());
        assertTrue(result.finalized());
    }
}
