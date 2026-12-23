package com.example.cafe.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "consumed_order")
public class ConsumedOrderEntity {

    @Id
    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "total_cost", nullable = false)
    private long totalCost;

    @Column(name = "consumed_at", nullable = false)
    private Instant consumedAt;

    public ConsumedOrderEntity() {}

    public ConsumedOrderEntity(Long orderId, long totalCost, Instant consumedAt) {
        this.orderId = orderId;
        this.totalCost = totalCost;
        this.consumedAt = consumedAt;
    }

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }

    public long getTotalCost() { return totalCost; }
    public void setTotalCost(long totalCost) { this.totalCost = totalCost; }

    public Instant getConsumedAt() { return consumedAt; }
    public void setConsumedAt(Instant consumedAt) { this.consumedAt = consumedAt; }
}
