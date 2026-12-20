package com.example.cafe.payment.service;

import com.example.cafe.payment.entity.InvoiceSeqEntity;
import com.example.cafe.payment.repository.InvoiceSeqRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * U7: Kiểm tra số hoá đơn HD-yyMMdd-0001 đặt lại theo ngày múi giờ Asia/Ho_Chi_Minh (+07:00),
 * ví dụ 23:30 UTC hôm trước = 06:30+07 hôm sau.
 */
class InvoiceTimeTest {

    @Test
    void invoiceNumberResetsByVietnamTimezoneMidnight() {
        Map<LocalDate, InvoiceSeqEntity> store = new HashMap<>();
        InvoiceSeqRepository repo = mock(InvoiceSeqRepository.class);
        when(repo.findByDateForUpdate(any(LocalDate.class))).thenAnswer(inv -> {
            LocalDate d = inv.getArgument(0);
            return Optional.ofNullable(store.get(d));
        });
        when(repo.save(any(InvoiceSeqEntity.class))).thenAnswer(inv -> {
            InvoiceSeqEntity e = inv.getArgument(0);
            store.put(e.getSeqDate(), e);
            return e;
        });

        // 2026-12-18T16:59:59Z == 2026-12-18 23:59:59 +07:00 (still Dec 18 in VN)
        Clock lateDec18Utc = Clock.fixed(Instant.parse("2026-12-18T16:59:59Z"), ZoneId.of("UTC"));
        InvoiceNumberGenerator genDec18 = new InvoiceNumberGenerator(repo, lateDec18Utc);
        assertEquals("HD-261218-0001", genDec18.nextNumber());
        assertEquals("HD-261218-0002", genDec18.nextNumber());

        // 2026-12-18T17:00:00Z == 2026-12-19 00:00:00 +07:00 (already Dec 19 in VN -> reset to 0001)
        Clock midnightVnUtc = Clock.fixed(Instant.parse("2026-12-18T17:00:00Z"), ZoneId.of("UTC"));
        InvoiceNumberGenerator genDec19Start = new InvoiceNumberGenerator(repo, midnightVnUtc);
        assertEquals("HD-261219-0001", genDec19Start.nextNumber());

        // 2026-12-18T23:30:00Z == 2026-12-19 06:30:00 +07:00 (still Dec 19 in VN -> 0002)
        Clock dec18LateNightUtc = Clock.fixed(Instant.parse("2026-12-18T23:30:00Z"), ZoneId.of("UTC"));
        InvoiceNumberGenerator genDec19Morning = new InvoiceNumberGenerator(repo, dec18LateNightUtc);
        assertEquals("HD-261219-0002", genDec19Morning.nextNumber());
    }
}
