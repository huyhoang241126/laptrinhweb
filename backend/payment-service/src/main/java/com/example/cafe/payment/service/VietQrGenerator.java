package com.example.cafe.payment.service;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;

/**
 * Dựng chuỗi EMVCo/NAPAS VietQR (H8.1 & B5.7):
 * 00(01), 01(12), 38(GUI A000000727 + bankBin + accountNo + QRIBFTTA),
 * 53(704), 54(amount), 58(VN), 62->08(orderCode đã bỏ dấu), 63(CRC16/CCITT-FALSE).
 */
public final class VietQrGenerator {
    private static final String NAPAS_GUID = "A000000727";
    private static final String SERVICE_ACCOUNT = "QRIBFTTA";

    private VietQrGenerator() {}

    public static String tlv(String tag, String value) {
        if (value == null) value = "";
        int len = value.getBytes(StandardCharsets.UTF_8).length;
        return tag + String.format("%02d", len) + value;
    }

    /**
     * Bỏ dấu tiếng Việt và ký tự ngoài ASCII cho nội dung chuyển khoản chuẩn EMVCo.
     */
    public static String stripDiacritics(String input) {
        if (input == null) {
            return "";
        }
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('Đ', 'D')
                .replace('đ', 'd');
        StringBuilder sb = new StringBuilder(normalized.length());
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (c >= 0x20 && c <= 0x7E) {
                sb.append(c);
            }
        }
        return sb.toString().trim();
    }

    /**
     * CRC16/CCITT-FALSE (poly 0x1021, init 0xFFFF, no reflect, xorout 0x0000).
     * Test vector: crc16("123456789") == "29B1".
     */
    public static String crc16(String input) {
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        int crc = 0xFFFF;
        for (byte b : bytes) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                if ((crc & 0x8000) != 0) {
                    crc = ((crc << 1) ^ 0x1021) & 0xFFFF;
                } else {
                    crc = (crc << 1) & 0xFFFF;
                }
            }
        }
        return String.format("%04X", crc & 0xFFFF);
    }

    public static String generate(String bankBin, String accountNo, long amount, String orderCode) {
        String cleanBin = bankBin == null ? "" : bankBin.trim();
        String cleanAcc = accountNo == null ? "" : accountNo.trim();
        String bankAndAccount = tlv("00", cleanBin) + tlv("01", cleanAcc);
        String merchantAccountInfo = tlv("00", NAPAS_GUID)
                + tlv("01", bankAndAccount)
                + tlv("02", SERVICE_ACCOUNT);

        StringBuilder payload = new StringBuilder();
        payload.append(tlv("00", "01"));
        payload.append(tlv("01", "12"));
        payload.append(tlv("38", merchantAccountInfo));
        payload.append(tlv("53", "704"));
        if (amount > 0) {
            payload.append(tlv("54", String.valueOf(amount)));
        }
        payload.append(tlv("58", "VN"));
        String cleanContent = stripDiacritics(orderCode);
        if (!cleanContent.isBlank()) {
            payload.append(tlv("62", tlv("08", cleanContent)));
        }
        payload.append("6304");
        payload.append(crc16(payload.toString()));
        return payload.toString();
    }
}
