package com.example.cafe.payment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;

@Entity
@Table(name = "invoice_seq")
public class InvoiceSeqEntity {
    @Id
    @Column(name = "seq_date")
    private LocalDate seqDate;

    @Column(name = "last_seq", nullable = false)
    private int lastSeq;

    public InvoiceSeqEntity() {}

    public InvoiceSeqEntity(LocalDate seqDate, int lastSeq) {
        this.seqDate = seqDate;
        this.lastSeq = lastSeq;
    }

    public LocalDate getSeqDate() { return seqDate; }
    public void setSeqDate(LocalDate seqDate) { this.seqDate = seqDate; }
    public int getLastSeq() { return lastSeq; }
    public void setLastSeq(int lastSeq) { this.lastSeq = lastSeq; }
}
