package com.example.cafe.payment.service;

import com.cafe.common.util.TimeUtil;
import com.example.cafe.payment.entity.InvoiceSeqEntity;
import com.example.cafe.payment.repository.InvoiceSeqRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

@Component
public class InvoiceNumberGenerator {
    private static final DateTimeFormatter YYMMDD = DateTimeFormatter.ofPattern("yyMMdd");

    private final InvoiceSeqRepository seqRepo;
    private final Clock clock;

    public InvoiceNumberGenerator(InvoiceSeqRepository seqRepo, Clock clock) {
        this.seqRepo = seqRepo;
        this.clock = clock;
    }

    @Transactional
    public String nextNumber() {
        LocalDate today = TimeUtil.todayVn(clock);
        InvoiceSeqEntity seq = seqRepo.findByDateForUpdate(today)
                .orElseGet(() -> new InvoiceSeqEntity(today, 0));
        int next = seq.getLastSeq() + 1;
        seq.setLastSeq(next);
        seqRepo.save(seq);
        return String.format("HD-%s-%04d", today.format(YYMMDD), next);
    }
}
