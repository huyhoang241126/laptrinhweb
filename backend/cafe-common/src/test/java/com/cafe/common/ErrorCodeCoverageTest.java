package com.cafe.common;

import com.cafe.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B13.2a: Kiểm thử độ phủ toàn bộ 52 mã lỗi bảng H4.
 * - Mọi mã thuộc TIER1_CODES phải xuất hiện trong ít nhất một tệp *Test.java khác
 *   trong backend/&#42;/src/test/java và có HTTP defaultStatus() khớp bảng H4.
 * - Mọi mã thuộc TIER23_EXEMPT_CODES được miễn có lý do rõ ràng theo tầng (Tầng 2 / Tầng 3).
 */
class ErrorCodeCoverageTest {

    static final Set<ErrorCode> TIER1_CODES = EnumSet.of(
            ErrorCode.VALIDATION_FAILED,
            ErrorCode.UNAUTHORIZED,
            ErrorCode.TOKEN_EXPIRED,
            ErrorCode.TOKEN_INVALID,
            ErrorCode.BAD_CREDENTIALS,
            ErrorCode.PERMISSION_DENIED,
            ErrorCode.ACCOUNT_DISABLED,
            ErrorCode.APPROVAL_REQUIRED,
            ErrorCode.APPROVAL_INVALID,
            ErrorCode.NOT_FOUND,
            ErrorCode.TABLE_TOKEN_INVALID,
            ErrorCode.EMAIL_TAKEN,
            ErrorCode.PHONE_TAKEN,
            ErrorCode.CONFLICT,
            ErrorCode.IDEMPOTENCY_KEY_REUSED,
            ErrorCode.RATE_LIMITED,
            ErrorCode.INTERNAL_ERROR,
            ErrorCode.SERVICE_UNAVAILABLE,
            ErrorCode.FEATURE_UNAVAILABLE,
            ErrorCode.PRODUCT_UNAVAILABLE,
            ErrorCode.OPTION_UNAVAILABLE,
            ErrorCode.OPTION_INVALID,
            ErrorCode.CART_EMPTY,
            ErrorCode.STORE_CLOSED,
            ErrorCode.SLOT_INVALID,
            ErrorCode.SLOT_FULL,
            ErrorCode.DELIVERY_DISABLED,
            ErrorCode.OUT_OF_DELIVERY_RANGE,
            ErrorCode.POINTS_INSUFFICIENT,
            ErrorCode.INVALID_STATUS_TRANSITION,
            ErrorCode.ORDER_CLOSED,
            ErrorCode.ORDER_ALREADY_PAID,
            ErrorCode.ORDER_NOT_PAID,
            ErrorCode.ITEM_NOT_VOIDABLE,
            ErrorCode.TABLE_BUSY,
            ErrorCode.TABLE_HAS_OPEN_ORDERS,
            ErrorCode.PAYMENT_AMOUNT_MISMATCH,
            ErrorCode.TENDERED_TOO_LOW,
            ErrorCode.FILE_TOO_LARGE,
            ErrorCode.UNSUPPORTED_MEDIA_TYPE,
            ErrorCode.VOUCHER_INVALID,
            ErrorCode.SHIFT_NOT_OPEN,
            ErrorCode.SHIFT_ALREADY_OPEN,
            ErrorCode.REFUND_EXCEEDS_PAID,
            ErrorCode.INSUFFICIENT_STOCK,
            ErrorCode.GROUP_ORDER_LOCKED,
            ErrorCode.GROUP_ORDER_EXPIRED,
            ErrorCode.RESERVATION_UNAVAILABLE,
            ErrorCode.ALREADY_CHECKED_IN,
            ErrorCode.NOT_CHECKED_IN
    );

    static final Map<ErrorCode, String> TIER23_EXEMPT_CODES = new LinkedHashMap<>();
    static {
        TIER23_EXEMPT_CODES.put(ErrorCode.REVIEW_NOT_ALLOWED, "Tầng 2: đã cài ở marketing-service ReviewService; sẽ bổ sung unit test riêng cho nhánh lỗi đánh giá");
        TIER23_EXEMPT_CODES.put(ErrorCode.REVIEW_ALREADY_EXISTS, "Tầng 2: đã cài ở marketing-service ReviewService; sẽ bổ sung unit test riêng cho nhánh lỗi đánh giá");
    }

    private static final Map<ErrorCode, Integer> EXPECTED_H4_STATUS = new EnumMap<>(ErrorCode.class);
    static {
        EXPECTED_H4_STATUS.put(ErrorCode.VALIDATION_FAILED, 400);
        EXPECTED_H4_STATUS.put(ErrorCode.UNAUTHORIZED, 401);
        EXPECTED_H4_STATUS.put(ErrorCode.TOKEN_EXPIRED, 401);
        EXPECTED_H4_STATUS.put(ErrorCode.TOKEN_INVALID, 401);
        EXPECTED_H4_STATUS.put(ErrorCode.BAD_CREDENTIALS, 401);
        EXPECTED_H4_STATUS.put(ErrorCode.PERMISSION_DENIED, 403);
        EXPECTED_H4_STATUS.put(ErrorCode.ACCOUNT_DISABLED, 403);
        EXPECTED_H4_STATUS.put(ErrorCode.APPROVAL_REQUIRED, 403);
        EXPECTED_H4_STATUS.put(ErrorCode.APPROVAL_INVALID, 403);
        EXPECTED_H4_STATUS.put(ErrorCode.NOT_FOUND, 404);
        EXPECTED_H4_STATUS.put(ErrorCode.TABLE_TOKEN_INVALID, 404);
        EXPECTED_H4_STATUS.put(ErrorCode.EMAIL_TAKEN, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.PHONE_TAKEN, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.CONFLICT, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.IDEMPOTENCY_KEY_REUSED, 422);
        EXPECTED_H4_STATUS.put(ErrorCode.RATE_LIMITED, 429);
        EXPECTED_H4_STATUS.put(ErrorCode.INTERNAL_ERROR, 500);
        EXPECTED_H4_STATUS.put(ErrorCode.SERVICE_UNAVAILABLE, 503);
        EXPECTED_H4_STATUS.put(ErrorCode.FEATURE_UNAVAILABLE, 503);
        EXPECTED_H4_STATUS.put(ErrorCode.PRODUCT_UNAVAILABLE, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.OPTION_UNAVAILABLE, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.OPTION_INVALID, 422);
        EXPECTED_H4_STATUS.put(ErrorCode.CART_EMPTY, 422);
        EXPECTED_H4_STATUS.put(ErrorCode.STORE_CLOSED, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.SLOT_INVALID, 422);
        EXPECTED_H4_STATUS.put(ErrorCode.SLOT_FULL, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.DELIVERY_DISABLED, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.OUT_OF_DELIVERY_RANGE, 422);
        EXPECTED_H4_STATUS.put(ErrorCode.VOUCHER_INVALID, 422);
        EXPECTED_H4_STATUS.put(ErrorCode.POINTS_INSUFFICIENT, 422);
        EXPECTED_H4_STATUS.put(ErrorCode.INVALID_STATUS_TRANSITION, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.ORDER_CLOSED, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.ORDER_ALREADY_PAID, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.ORDER_NOT_PAID, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.ITEM_NOT_VOIDABLE, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.TABLE_BUSY, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.TABLE_HAS_OPEN_ORDERS, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.PAYMENT_AMOUNT_MISMATCH, 422);
        EXPECTED_H4_STATUS.put(ErrorCode.TENDERED_TOO_LOW, 422);
        EXPECTED_H4_STATUS.put(ErrorCode.SHIFT_NOT_OPEN, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.SHIFT_ALREADY_OPEN, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.REFUND_EXCEEDS_PAID, 422);
        EXPECTED_H4_STATUS.put(ErrorCode.INSUFFICIENT_STOCK, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.GROUP_ORDER_LOCKED, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.GROUP_ORDER_EXPIRED, 410);
        EXPECTED_H4_STATUS.put(ErrorCode.RESERVATION_UNAVAILABLE, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.REVIEW_NOT_ALLOWED, 422);
        EXPECTED_H4_STATUS.put(ErrorCode.REVIEW_ALREADY_EXISTS, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.ALREADY_CHECKED_IN, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.NOT_CHECKED_IN, 409);
        EXPECTED_H4_STATUS.put(ErrorCode.FILE_TOO_LARGE, 413);
        EXPECTED_H4_STATUS.put(ErrorCode.UNSUPPORTED_MEDIA_TYPE, 415);
    }

    @Test
    void all52ErrorCodesAreClassifiedAndMatchH4DefaultStatuses() {
        ErrorCode[] all = ErrorCode.values();
        assertThat(all).hasSize(52);

        // Disjoint and complete partition
        Set<ErrorCode> overlap = EnumSet.copyOf(TIER1_CODES);
        overlap.retainAll(TIER23_EXEMPT_CODES.keySet());
        assertThat(overlap).as("TIER1_CODES và TIER23_EXEMPT_CODES không được trùng nhau").isEmpty();

        Set<ErrorCode> union = EnumSet.copyOf(TIER1_CODES);
        union.addAll(TIER23_EXEMPT_CODES.keySet());
        assertThat(union).containsExactlyInAnyOrder(all);

        // Every exempt code must have a clear Tier 2/3 reason
        TIER23_EXEMPT_CODES.forEach((code, reason) ->
                assertThat(reason).as("Lý do miễn cho " + code).isNotBlank().contains("Tầng "));

        // Every ErrorCode must match H4 HTTP status
        for (ErrorCode code : all) {
            assertThat(EXPECTED_H4_STATUS).containsKey(code);
            assertThat(code.defaultStatus())
                    .as("HTTP defaultStatus của %s theo bảng H4", code)
                    .isEqualTo(EXPECTED_H4_STATUS.get(code));
        }
    }

    @Test
    void everyTier1ErrorCodeIsCoveredByAtLeastOneUnitTest() throws IOException {
        Path backendRoot = resolveBackendRoot();
        StringBuilder allTestSources = new StringBuilder();
        int scannedFiles = 0;

        try (Stream<Path> modules = Files.list(backendRoot)) {
            List<Path> testDirs = modules
                    .filter(Files::isDirectory)
                    .map(m -> m.resolve("src/test/java"))
                    .filter(Files::isDirectory)
                    .toList();

            for (Path testDir : testDirs) {
                try (Stream<Path> walk = Files.walk(testDir)) {
                    List<Path> testFiles = walk
                            .filter(Files::isRegularFile)
                            .filter(p -> p.getFileName().toString().endsWith("Test.java"))
                            .filter(p -> !p.getFileName().toString().equals("ErrorCodeCoverageTest.java"))
                            .toList();
                    for (Path tf : testFiles) {
                        allTestSources.append('\n').append(Files.readString(tf, StandardCharsets.UTF_8));
                        scannedFiles++;
                    }
                }
            }
        }

        assertThat(scannedFiles).as("Phải quét được các tệp *Test.java trong backend").isGreaterThan(10);
        String corpus = allTestSources.toString();

        List<ErrorCode> uncovered = new ArrayList<>();
        for (ErrorCode code : TIER1_CODES) {
            if (!corpus.contains(code.name())) {
                uncovered.add(code);
            }
        }

        assertThat(uncovered)
                .as("Các mã lỗi Tầng 1 chưa được kiểm thử trong bất kỳ *Test.java nào")
                .isEmpty();
    }

    private static Path resolveBackendRoot() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (Files.isDirectory(cwd.resolve("cafe-common"))) {
            return cwd;
        }
        if (cwd.getFileName().toString().equals("cafe-common") && cwd.getParent() != null) {
            return cwd.getParent();
        }
        throw new IllegalStateException("Không xác định được thư mục gốc backend từ: " + cwd);
    }
}

