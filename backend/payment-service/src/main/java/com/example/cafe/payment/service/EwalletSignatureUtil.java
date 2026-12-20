package com.example.cafe.payment.service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Tính và kiểm tra chữ ký HMAC-SHA256 thời gian cố định cho webhook ví điện tử giả lập (B5.7).
 */
public final class EwalletSignatureUtil {
    private static final String HMAC_SHA256 = "HmacSHA256";

    private EwalletSignatureUtil() {}

    public static String sign(String rawBody, String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("Payment mock secret is not configured");
        }
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256));
            byte[] raw = mac.doFinal((rawBody == null ? "" : rawBody).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot compute HMAC-SHA256 signature", e);
        }
    }

    public static boolean verify(String rawBody, String providedSignature, String secret) {
        if (providedSignature == null || providedSignature.isBlank() || secret == null || secret.isBlank()) {
            return false;
        }
        String expected = sign(rawBody, secret);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                providedSignature.trim().toLowerCase().getBytes(StandardCharsets.UTF_8)
        );
    }
}
