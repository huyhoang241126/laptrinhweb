package com.example.cafe.order.service;

import com.cafe.common.util.TimeUtil;
import com.example.cafe.order.entity.OrderCodeSeqEntity;
import com.example.cafe.order.repository.OrderCodeSeqRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

@Component
public class OrderCodeGenerator {
    private static final DateTimeFormatter YYMMDD = DateTimeFormatter.ofPattern("yyMMdd");

    private final OrderCodeSeqRepository seqRepo;
    private final Clock clock;

    public OrderCodeGenerator(OrderCodeSeqRepository seqRepo, Clock clock) {
        this.seqRepo = seqRepo;
        this.clock = clock;
    }

    @Transactional
    public String nextCode() {
        LocalDate today = TimeUtil.todayVn(clock);
        OrderCodeSeqEntity seq = seqRepo.findByDateForUpdate(today)
                .orElseGet(() -> new OrderCodeSeqEntity(today, 0));
        int next = seq.getLastSeq() + 1;
        seq.setLastSeq(next);
        seqRepo.save(seq);
        return String.format("MC-%s-%04d", today.format(YYMMDD), next);
    }
}
