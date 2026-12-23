package com.example.cafe.marketing.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "marketing_settings")
public class MarketingSettingsEntity {
    @Id
    private Long id;

    @Column(name = "points_per_amount", nullable = false)
    private long pointsPerAmount;

    @Column(name = "point_value", nullable = false)
    private long pointValue;

    @Column(name = "silver_threshold", nullable = false)
    private long silverThreshold;

    @Column(name = "gold_threshold", nullable = false)
    private long goldThreshold;

    @Column(name = "diamond_threshold", nullable = false)
    private long diamondThreshold;

    @Column(name = "member_multiplier", nullable = false)
    private double memberMultiplier;

    @Column(name = "silver_multiplier", nullable = false)
    private double silverMultiplier;

    @Column(name = "gold_multiplier", nullable = false)
    private double goldMultiplier;

    @Column(name = "diamond_multiplier", nullable = false)
    private double diamondMultiplier;

    @Column(name = "inactive_days", nullable = false)
    private int inactiveDays;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public long getPointsPerAmount() { return pointsPerAmount; }
    public void setPointsPerAmount(long pointsPerAmount) { this.pointsPerAmount = pointsPerAmount; }
    public long getPointValue() { return pointValue; }
    public void setPointValue(long pointValue) { this.pointValue = pointValue; }
    public long getSilverThreshold() { return silverThreshold; }
    public void setSilverThreshold(long silverThreshold) { this.silverThreshold = silverThreshold; }
    public long getGoldThreshold() { return goldThreshold; }
    public void setGoldThreshold(long goldThreshold) { this.goldThreshold = goldThreshold; }
    public long getDiamondThreshold() { return diamondThreshold; }
    public void setDiamondThreshold(long diamondThreshold) { this.diamondThreshold = diamondThreshold; }
    public double getMemberMultiplier() { return memberMultiplier; }
    public void setMemberMultiplier(double memberMultiplier) { this.memberMultiplier = memberMultiplier; }
    public double getSilverMultiplier() { return silverMultiplier; }
    public void setSilverMultiplier(double silverMultiplier) { this.silverMultiplier = silverMultiplier; }
    public double getGoldMultiplier() { return goldMultiplier; }
    public void setGoldMultiplier(double goldMultiplier) { this.goldMultiplier = goldMultiplier; }
    public double getDiamondMultiplier() { return diamondMultiplier; }
    public void setDiamondMultiplier(double diamondMultiplier) { this.diamondMultiplier = diamondMultiplier; }
    public int getInactiveDays() { return inactiveDays; }
    public void setInactiveDays(int inactiveDays) { this.inactiveDays = inactiveDays; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
