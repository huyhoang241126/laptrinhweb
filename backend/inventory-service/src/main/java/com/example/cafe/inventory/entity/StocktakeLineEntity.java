package com.example.cafe.inventory.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;

@Entity
@Table(name = "stocktake_line")
public class StocktakeLineEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "stocktake_id", nullable = false)
    private Long stocktakeId;

    @Column(name = "ingredient_id", nullable = false)
    private Long ingredientId;

    @Column(name = "system_qty", nullable = false, precision = 14, scale = 3)
    private BigDecimal systemQty;

    @Column(name = "counted_qty", nullable = false, precision = 14, scale = 3)
    private BigDecimal countedQty;

    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal variance;

    @Column(name = "variance_value", nullable = false)
    private long varianceValue;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getStocktakeId() { return stocktakeId; }
    public void setStocktakeId(Long stocktakeId) { this.stocktakeId = stocktakeId; }

    public Long getIngredientId() { return ingredientId; }
    public void setIngredientId(Long ingredientId) { this.ingredientId = ingredientId; }

    public BigDecimal getSystemQty() { return systemQty; }
    public void setSystemQty(BigDecimal systemQty) { this.systemQty = systemQty; }

    public BigDecimal getCountedQty() { return countedQty; }
    public void setCountedQty(BigDecimal countedQty) { this.countedQty = countedQty; }

    public BigDecimal getVariance() { return variance; }
    public void setVariance(BigDecimal variance) { this.variance = variance; }

    public long getVarianceValue() { return varianceValue; }
    public void setVarianceValue(long varianceValue) { this.varianceValue = varianceValue; }
}
