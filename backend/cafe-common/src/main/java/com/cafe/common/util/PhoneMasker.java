package com.cafe.common.util;

/**
 * Che số điện thoại trong log, chỉ giữ 3 số cuối (B1, B11.1).
 */
public final class PhoneMasker {

    private PhoneMasker() {}

    public static String mask(String phone) {
        if (phone == null || phone.isBlank()) {
            return "***";
        }
        String trimmed = phone.trim();
        if (trimmed.length() <= 3) {
            return "***";
        }
        return "*".repeat(trimmed.length() - 3) + trimmed.substring(trimmed.length() - 3);
    }
}

