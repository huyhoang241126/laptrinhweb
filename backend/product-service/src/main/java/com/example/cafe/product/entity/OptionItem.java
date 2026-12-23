package com.example.cafe.product.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "options")
public class OptionItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id", nullable = false)
    private OptionGroup group;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(name = "extra_price", nullable = false)
    private long extraPrice = 0;

    @Column(name = "available", nullable = false)
    private boolean manualAvailable = true;

    @Column(name = "stock_unavailable", nullable = false)
    private boolean stockUnavailable = false;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault = false;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 0;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public OptionGroup getGroup() { return group; }
    public void setGroup(OptionGroup group) { this.group = group; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public long getExtraPrice() { return extraPrice; }
    public void setExtraPrice(long extraPrice) { this.extraPrice = extraPrice; }
    public boolean isAvailable() { return manualAvailable && !stockUnavailable; }
    public void setAvailable(boolean available) { this.manualAvailable = available; }
    public boolean isManualAvailable() { return manualAvailable; }
    public void setManualAvailable(boolean manualAvailable) { this.manualAvailable = manualAvailable; }
    public boolean isStockUnavailable() { return stockUnavailable; }
    public void setStockUnavailable(boolean stockUnavailable) { this.stockUnavailable = stockUnavailable; }
    public boolean isDefault() { return isDefault; }
    public void setDefault(boolean aDefault) { isDefault = aDefault; }
    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }
}
