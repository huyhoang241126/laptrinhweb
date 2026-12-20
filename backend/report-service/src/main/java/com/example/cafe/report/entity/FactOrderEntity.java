package com.example.cafe.report.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "fact_order")
public class FactOrderEntity {

    @Id
    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "order_code", length = 32)
    private String orderCode;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "channel", length = 24)
    private String channel;

    @Column(name = "payment_method", length = 24)
    private String paymentMethod;

    @Column(name = "status", length = 24)
    private String status;

    @Column(name = "payment_status", length = 24)
    private String paymentStatus;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "subtotal", nullable = false)
    private long subtotal;

    @Column(name = "voucher_discount", nullable = false)
    private long voucherDiscount;

    @Column(name = "points_discount", nullable = false)
    private long pointsDiscount;

    @Column(name = "delivery_fee", nullable = false)
    private long deliveryFee;

    @Column(name = "total", nullable = false)
    private long total;

    @Column(name = "refunded_total", nullable = false)
    private long refundedTotal;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "order_date")
    private LocalDate orderDate;

    @Column(name = "order_hour")
    private Integer orderHour;

    @Column(name = "last_event_at", nullable = false)
    private Instant lastEventAt;

    public FactOrderEntity() {}

    public FactOrderEntity(Long orderId, Instant lastEventAt) {
        this.orderId = orderId;
        this.lastEventAt = lastEventAt;
    }

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }

    public String getOrderCode() { return orderCode; }
    public void setOrderCode(String orderCode) { this.orderCode = orderCode; }

    public Long getBranchId() { return branchId; }
    public void setBranchId(Long branchId) { this.branchId = branchId; }

    public String getChannel() { return channel; }
    public void setChannel(String channel) { this.channel = channel; }

    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String paymentStatus) { this.paymentStatus = paymentStatus; }

    public Long getCustomerId() { return customerId; }
    public void setCustomerId(Long customerId) { this.customerId = customerId; }

    public long getSubtotal() { return subtotal; }
    public void setSubtotal(long subtotal) { this.subtotal = subtotal; }

    public long getVoucherDiscount() { return voucherDiscount; }
    public void setVoucherDiscount(long voucherDiscount) { this.voucherDiscount = voucherDiscount; }

    public long getPointsDiscount() { return pointsDiscount; }
    public void setPointsDiscount(long pointsDiscount) { this.pointsDiscount = pointsDiscount; }

    public long getDeliveryFee() { return deliveryFee; }
    public void setDeliveryFee(long deliveryFee) { this.deliveryFee = deliveryFee; }

    public long getTotal() { return total; }
    public void setTotal(long total) { this.total = total; }

    public long getRefundedTotal() { return refundedTotal; }
    public void setRefundedTotal(long refundedTotal) { this.refundedTotal = refundedTotal; }

    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }

    public LocalDate getOrderDate() { return orderDate; }
    public void setOrderDate(LocalDate orderDate) { this.orderDate = orderDate; }

    public Integer getOrderHour() { return orderHour; }
    public void setOrderHour(Integer orderHour) { this.orderHour = orderHour; }

    public Instant getLastEventAt() { return lastEventAt; }
    public void setLastEventAt(Instant lastEventAt) { this.lastEventAt = lastEventAt; }
}
