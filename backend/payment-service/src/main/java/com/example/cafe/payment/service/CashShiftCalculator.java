package com.example.cafe.payment.service;

import com.cafe.common.error.ApiException;

public final class CashShiftCalculator {
    public static final long VARIANCE_NOTE_THRESHOLD = 50_000L;

    private CashShiftCalculator() {}

    public record CloseResult(long expectedCash, long variance, boolean significantVariance) {}

    public static long expectedCash(long openingFloat, long cashIn, long cashRefunded) {
        return openingFloat + cashIn - cashRefunded;
    }

    public static long variance(long countedCash, long expectedCash) {
        return countedCash - expectedCash;
    }

    public static boolean requiresNote(long variance) {
        return Math.abs(variance) > VARIANCE_NOTE_THRESHOLD;
    }

    public static CloseResult calculateClose(long openingFloat, long cashIn, long cashRefunded,
                                             long countedCash, String note) {
        long expected = expectedCash(openingFloat, cashIn, cashRefunded);
        long var = variance(countedCash, expected);
        boolean significant = requiresNote(var);
        if (significant && (note == null || note.isBlank())) {
            throw ApiException.validation("Chênh lệch tiền mặt vượt quá 50.000đ, bắt buộc nhập ghi chú");
        }
        return new CloseResult(expected, var, significant);
    }
}
