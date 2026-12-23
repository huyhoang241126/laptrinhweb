package com.example.cafe.marketing.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "loyalty_order")
public class LoyaltyOrderEntity {
    @Id
    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "order_code", nullable = false, length = 40)
    private String orderCode;

    @Column(name = "net_amount", nullable = false)
    private long netAmount;

    @Column(name = "total_amount", nullable = false)
    private long totalAmount;

    @Column(name = "points_earned", nullable = false)
    private int pointsEarned;

    @Column(name = "points_used", nullable = false)
    private int pointsUsed;

    @Column(name = "voucher_code", length = 40)
    private String voucherCode;

    @Column(nullable = false, length = 24)
    private String status;

    @Column(name = "completed_at", nullable = false)
    private Instant completedAt;

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getOrderCode() { return orderCode; }
    public void setOrderCode(String orderCode) { this.orderCode = orderCode; }
    public long getNetAmount() { return netAmount; }
    public void setNetAmount(long netAmount) { this.netAmount = netAmount; }
    public long getTotalAmount() { return totalAmount; }
    public void setTotalAmount(long totalAmount) { this.totalAmount = totalAmount; }
    public int getPointsEarned() { return pointsEarned; }
    public void setPointsEarned(int pointsEarned) { this.pointsEarned = pointsEarned; }
    public int getPointsUsed() { return pointsUsed; }
    public void setPointsUsed(int pointsUsed) { this.pointsUsed = pointsUsed; }
    public String getVoucherCode() { return voucherCode; }
    public void setVoucherCode(String voucherCode) { this.voucherCode = voucherCode; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
}
