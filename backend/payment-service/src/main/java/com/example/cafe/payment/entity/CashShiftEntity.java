package com.example.cafe.payment.entity;

import com.example.cafe.payment.dto.PaymentDtos.ShiftStatus;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "cash_shift")
public class CashShiftEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "branch_id", nullable = false)
    private long branchId = 1L;

    @Column(name = "cashier_id", nullable = false)
    private Long cashierId;

    @Column(name = "cashier_name", length = 150)
    private String cashierName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ShiftStatus status;

    @Column(name = "opened_at", nullable = false)
    private Instant openedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "opening_float", nullable = false)
    private long openingFloat;

    @Column(name = "cash_in", nullable = false)
    private long cashIn;

    @Column(name = "cash_refunded", nullable = false)
    private long cashRefunded;

    @Column(name = "expected_cash", nullable = false)
    private long expectedCash;

    @Column(name = "counted_cash")
    private Long countedCash;

    @Column
    private Long variance;

    @Column(name = "order_count", nullable = false)
    private int orderCount;

    @Column(length = 500)
    private String note;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public long getBranchId() { return branchId; }
    public void setBranchId(long branchId) { this.branchId = branchId; }
    public Long getCashierId() { return cashierId; }
    public void setCashierId(Long cashierId) { this.cashierId = cashierId; }
    public String getCashierName() { return cashierName; }
    public void setCashierName(String cashierName) { this.cashierName = cashierName; }
    public ShiftStatus getStatus() { return status; }
    public void setStatus(ShiftStatus status) { this.status = status; }
    public Instant getOpenedAt() { return openedAt; }
    public void setOpenedAt(Instant openedAt) { this.openedAt = openedAt; }
    public Instant getClosedAt() { return closedAt; }
    public void setClosedAt(Instant closedAt) { this.closedAt = closedAt; }
    public long getOpeningFloat() { return openingFloat; }
    public void setOpeningFloat(long openingFloat) { this.openingFloat = openingFloat; }
    public long getCashIn() { return cashIn; }
    public void setCashIn(long cashIn) { this.cashIn = cashIn; }
    public long getCashRefunded() { return cashRefunded; }
    public void setCashRefunded(long cashRefunded) { this.cashRefunded = cashRefunded; }
    public long getExpectedCash() { return expectedCash; }
    public void setExpectedCash(long expectedCash) { this.expectedCash = expectedCash; }
    public Long getCountedCash() { return countedCash; }
    public void setCountedCash(Long countedCash) { this.countedCash = countedCash; }
    public Long getVariance() { return variance; }
    public void setVariance(Long variance) { this.variance = variance; }
    public int getOrderCount() { return orderCount; }
    public void setOrderCount(int orderCount) { this.orderCount = orderCount; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
}
