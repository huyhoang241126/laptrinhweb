package com.example.cafe.payment.entity;

import com.example.cafe.payment.dto.PaymentDtos.PaymentMethod;
import com.example.cafe.payment.dto.PaymentDtos.PaymentState;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "payments")
public class PaymentEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "bill_id")
    private Long billId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentMethod method;

    @Column(nullable = false)
    private long amount;

    @Column
    private Long tendered;

    @Column(name = "change_amount")
    private Long changeAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentState status;

    @Column(length = 120)
    private String reference;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "cashier_id")
    private Long cashierId;

    @Column(name = "cashier_name", length = 150)
    private String cashierName;

    @Column(name = "shift_id")
    private Long shiftId;

    @Column(name = "invoice_number", length = 32, unique = true)
    private String invoiceNumber;

    @Column(name = "payment_version", nullable = false)
    private long paymentVersion = 1L;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public Long getBillId() { return billId; }
    public void setBillId(Long billId) { this.billId = billId; }
    public PaymentMethod getMethod() { return method; }
    public void setMethod(PaymentMethod method) { this.method = method; }
    public long getAmount() { return amount; }
    public void setAmount(long amount) { this.amount = amount; }
    public Long getTendered() { return tendered; }
    public void setTendered(Long tendered) { this.tendered = tendered; }
    public Long getChangeAmount() { return changeAmount; }
    public void setChangeAmount(Long changeAmount) { this.changeAmount = changeAmount; }
    public PaymentState getStatus() { return status; }
    public void setStatus(PaymentState status) { this.status = status; }
    public String getReference() { return reference; }
    public void setReference(String reference) { this.reference = reference; }
    public Instant getPaidAt() { return paidAt; }
    public void setPaidAt(Instant paidAt) { this.paidAt = paidAt; }
    public Long getCashierId() { return cashierId; }
    public void setCashierId(Long cashierId) { this.cashierId = cashierId; }
    public String getCashierName() { return cashierName; }
    public void setCashierName(String cashierName) { this.cashierName = cashierName; }
    public Long getShiftId() { return shiftId; }
    public void setShiftId(Long shiftId) { this.shiftId = shiftId; }
    public String getInvoiceNumber() { return invoiceNumber; }
    public void setInvoiceNumber(String invoiceNumber) { this.invoiceNumber = invoiceNumber; }
    public long getPaymentVersion() { return paymentVersion; }
    public void setPaymentVersion(long paymentVersion) { this.paymentVersion = paymentVersion; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
