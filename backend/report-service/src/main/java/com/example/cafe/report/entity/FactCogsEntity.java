package com.example.cafe.report.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "fact_cogs")
public class FactCogsEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "cost", nullable = false)
    private long cost;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    public FactCogsEntity() {}

    public FactCogsEntity(Long orderId, Long productId, long cost, Instant consumedAt) {
        this.orderId = orderId;
        this.productId = productId;
        this.cost = cost;
        this.consumedAt = consumedAt;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }

    public Long getProductId() { return productId; }
    public void setProductId(Long productId) { this.productId = productId; }

    public long getCost() { return cost; }
    public void setCost(long cost) { this.cost = cost; }

    public Instant getConsumedAt() { return consumedAt; }
    public void setConsumedAt(Instant consumedAt) { this.consumedAt = consumedAt; }
}
