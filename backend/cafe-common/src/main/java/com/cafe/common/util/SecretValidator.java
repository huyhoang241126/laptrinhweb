package com.cafe.common.util;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Kiểm tra bí mật lúc khởi động (B10.5, U11): không chấp nhận rỗng, "CHANGE_ME" hoặc ngắn hơn 32 byte.
 * Thông báo lỗi không bao giờ in giá trị bí mật.
 */
public final class SecretValidator {

    private static final int MIN_BYTES = 32;

    private SecretValidator() {}

    public static String requireStrongSecret(String name, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " chưa được cấu hình (bắt buộc thiết lập qua biến môi trường)");
        }
        String trimmed = value.trim();
        if ("CHANGE_ME".equalsIgnoreCase(trimmed)) {
            throw new IllegalStateException(name + " đang là giá trị giữ chỗ CHANGE_ME — hãy chạy scripts/init-env.sh");
        }
        int effectiveLen = decodedOrRawLength(trimmed);
        if (effectiveLen < MIN_BYTES) {
            throw new IllegalStateException(name + " quá ngắn (tối thiểu 32 byte)");
        }
        return trimmed;
    }

    private static int decodedOrRawLength(String value) {
        try {
            byte[] decoded = Base64.getDecoder().decode(value);
            return Math.max(decoded.length, value.getBytes(StandardCharsets.UTF_8).length);
        } catch (IllegalArgumentException e) {
            return value.getBytes(StandardCharsets.UTF_8).length;
        }
    }
}

