package com.example.cafe.order.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;

@Entity
@Table(name = "order_code_seq")
public class OrderCodeSeqEntity {
    @Id
    @Column(name = "seq_date")
    private LocalDate seqDate;

    @Column(name = "last_seq", nullable = false)
    private int lastSeq;

    public OrderCodeSeqEntity() {}

    public OrderCodeSeqEntity(LocalDate seqDate, int lastSeq) {
        this.seqDate = seqDate;
        this.lastSeq = lastSeq;
    }

    public LocalDate getSeqDate() { return seqDate; }
    public void setSeqDate(LocalDate seqDate) { this.seqDate = seqDate; }
    public int getLastSeq() { return lastSeq; }
    public void setLastSeq(int lastSeq) { this.lastSeq = lastSeq; }
}
