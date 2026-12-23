package com.example.cafe.payment.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VietQrGeneratorTest {

    @Test
    void crc16StandardTestVectorMatches29B1() {
        assertEquals("29B1", VietQrGenerator.crc16("123456789"));
    }

    @Test
    void generatesValidEmvCoNapasVietQrString() {
        String qr = VietQrGenerator.generate("970436", "0123456789", 115400L, "MC-261218-0007");

        // Header tags
        assertTrue(qr.startsWith("000201010212"), "Must start with Payload Format 01 and Dynamic QR 12");
        // NAPAS GUID + bankBin + accountNo + QRIBFTTA inside tag 38
        assertTrue(qr.contains("0010A000000727"), "Must contain NAPAS GUID A000000727");
        assertTrue(qr.contains("000697043601100123456789"), "Must contain bankBin and accountNo");
        assertTrue(qr.contains("0208QRIBFTTA"), "Must contain service code QRIBFTTA");
        // Currency VND (704), Amount (115400), Country (VN), Additional Data 62->08 (orderCode)
        assertTrue(qr.contains("5303704"), "Must contain currency 704 (VND)");
        assertTrue(qr.contains("5406115400"), "Must contain amount 115400");
        assertTrue(qr.contains("5802VN"), "Must contain country VN");
        assertTrue(qr.contains("62180814MC-261218-0007"), "Must contain orderCode in 62->08");

        // Verify trailing CRC16 tag 6304XXXX
        String withoutCrc = qr.substring(0, qr.length() - 4);
        String actualCrc = qr.substring(qr.length() - 4);
        assertTrue(withoutCrc.endsWith("6304"), "Must end with 6304 before CRC");
        assertEquals(VietQrGenerator.crc16(withoutCrc), actualCrc, "CRC16 checksum must match payload");
    }

    @Test
    void stripsVietnameseDiacriticsAndMatchesRecomputedCrc() {
        String qr = VietQrGenerator.generate("970436", "0123456789", 55000L, "Đơn cà phê sữa đá #07");

        assertEquals("Don ca phe sua da #07", VietQrGenerator.stripDiacritics("Đơn cà phê sữa đá #07"));
        assertTrue(qr.contains("62250821Don ca phe sua da #07"), "Must strip diacritics in tag 62->08");

        String withoutCrc = qr.substring(0, qr.length() - 4);
        String actualCrc = qr.substring(qr.length() - 4);
        assertEquals(VietQrGenerator.crc16(withoutCrc), actualCrc, "CRC16 checksum must match 100%");
    }

    @Test
    void handlesNullAndZeroAmountGracefully() {
        assertEquals("", VietQrGenerator.stripDiacritics(null));
        assertEquals("0000", VietQrGenerator.tlv("00", null));
        String qr = VietQrGenerator.generate("970436", "0123456789", 0L, "");
        assertFalse(qr.contains("5401"), "Zero amount should omit tag 54");
        assertFalse(qr.contains("6204"), "Blank orderCode should omit tag 62");
        String withoutCrc = qr.substring(0, qr.length() - 4);
        assertEquals(VietQrGenerator.crc16(withoutCrc), qr.substring(qr.length() - 4));
    }
}
