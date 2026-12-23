package com.example.cafe.marketing.entity;

import com.example.cafe.marketing.dto.MarketingDtos.MemberTier;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "loyalty_account")
public class LoyaltyAccountEntity {
    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "customer_name", length = 120)
    private String customerName;

    @Column(name = "customer_phone", length = 30)
    private String customerPhone;

    @Column(nullable = false)
    private int points;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MemberTier tier = MemberTier.MEMBER;

    @Column(name = "spend_12m", nullable = false)
    private long spend12m;

    @Column(name = "order_count", nullable = false)
    private int orderCount;

    @Column(name = "total_spend", nullable = false)
    private long totalSpend;

    @Column(name = "last_order_at")
    private Instant lastOrderAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getCustomerPhone() { return customerPhone; }
    public void setCustomerPhone(String customerPhone) { this.customerPhone = customerPhone; }
    public int getPoints() { return points; }
    public void setPoints(int points) { this.points = points; }
    public MemberTier getTier() { return tier; }
    public void setTier(MemberTier tier) { this.tier = tier; }
    public long getSpend12m() { return spend12m; }
    public void setSpend12m(long spend12m) { this.spend12m = spend12m; }
    public int getOrderCount() { return orderCount; }
    public void setOrderCount(int orderCount) { this.orderCount = orderCount; }
    public long getTotalSpend() { return totalSpend; }
    public void setTotalSpend(long totalSpend) { this.totalSpend = totalSpend; }
    public Instant getLastOrderAt() { return lastOrderAt; }
    public void setLastOrderAt(Instant lastOrderAt) { this.lastOrderAt = lastOrderAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
