package com.example.cafe.marketing.entity;

import com.example.cafe.marketing.dto.MarketingDtos.MemberTier;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "voucher")
public class VoucherEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 40)
    private String code;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(nullable = false, length = 16)
    private String type;

    @Column(name = "voucher_value", nullable = false)
    private long voucherValue;

    @Column(name = "max_discount")
    private Long maxDiscount;

    @Column(name = "min_order", nullable = false)
    private long minOrder;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    @Column(name = "time_window_from", length = 5)
    private String timeWindowFrom;

    @Column(name = "time_window_to", length = 5)
    private String timeWindowTo;

    @Column(name = "weekdays_json", length = 64)
    private String weekdaysJson;

    @Column(name = "channels_json", length = 128)
    private String channelsJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "min_tier", length = 16)
    private MemberTier minTier;

    @Column(name = "usage_limit")
    private Integer usageLimit;

    @Column(name = "per_user_limit")
    private Integer perUserLimit;

    @Column(name = "used_count", nullable = false)
    private int usedCount;

    @Column(name = "owner_user_id")
    private Long ownerUserId;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public long getVoucherValue() { return voucherValue; }
    public void setVoucherValue(long voucherValue) { this.voucherValue = voucherValue; }
    public Long getMaxDiscount() { return maxDiscount; }
    public void setMaxDiscount(Long maxDiscount) { this.maxDiscount = maxDiscount; }
    public long getMinOrder() { return minOrder; }
    public void setMinOrder(long minOrder) { this.minOrder = minOrder; }
    public Instant getStartAt() { return startAt; }
    public void setStartAt(Instant startAt) { this.startAt = startAt; }
    public Instant getEndAt() { return endAt; }
    public void setEndAt(Instant endAt) { this.endAt = endAt; }
    public String getTimeWindowFrom() { return timeWindowFrom; }
    public void setTimeWindowFrom(String timeWindowFrom) { this.timeWindowFrom = timeWindowFrom; }
    public String getTimeWindowTo() { return timeWindowTo; }
    public void setTimeWindowTo(String timeWindowTo) { this.timeWindowTo = timeWindowTo; }
    public String getWeekdaysJson() { return weekdaysJson; }
    public void setWeekdaysJson(String weekdaysJson) { this.weekdaysJson = weekdaysJson; }
    public String getChannelsJson() { return channelsJson; }
    public void setChannelsJson(String channelsJson) { this.channelsJson = channelsJson; }
    public MemberTier getMinTier() { return minTier; }
    public void setMinTier(MemberTier minTier) { this.minTier = minTier; }
    public Integer getUsageLimit() { return usageLimit; }
    public void setUsageLimit(Integer usageLimit) { this.usageLimit = usageLimit; }
    public Integer getPerUserLimit() { return perUserLimit; }
    public void setPerUserLimit(Integer perUserLimit) { this.perUserLimit = perUserLimit; }
    public int getUsedCount() { return usedCount; }
    public void setUsedCount(int usedCount) { this.usedCount = usedCount; }
    public Long getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(Long ownerUserId) { this.ownerUserId = ownerUserId; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
