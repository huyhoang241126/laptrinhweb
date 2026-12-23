package com.example.cafe.marketing.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "reward")
public class RewardEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(name = "points_cost", nullable = false)
    private int pointsCost;

    @Column(name = "voucher_type", nullable = false, length = 16)
    private String voucherType;

    @Column(name = "voucher_value", nullable = false)
    private long voucherValue;

    @Column(name = "max_discount")
    private Long maxDiscount;

    @Column(name = "min_order", nullable = false)
    private long minOrder;

    @Column(name = "valid_days", nullable = false)
    private int validDays;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public int getPointsCost() { return pointsCost; }
    public void setPointsCost(int pointsCost) { this.pointsCost = pointsCost; }
    public String getVoucherType() { return voucherType; }
    public void setVoucherType(String voucherType) { this.voucherType = voucherType; }
    public long getVoucherValue() { return voucherValue; }
    public void setVoucherValue(long voucherValue) { this.voucherValue = voucherValue; }
    public Long getMaxDiscount() { return maxDiscount; }
    public void setMaxDiscount(Long maxDiscount) { this.maxDiscount = maxDiscount; }
    public long getMinOrder() { return minOrder; }
    public void setMinOrder(long minOrder) { this.minOrder = minOrder; }
    public int getValidDays() { return validDays; }
    public void setValidDays(int validDays) { this.validDays = validDays; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
