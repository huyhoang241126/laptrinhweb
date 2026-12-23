package com.example.cafe.inventory.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;

@Entity
@Table(name = "option_adjustment")
public class OptionAdjustmentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "recipe_id", nullable = false)
    private Long recipeId;

    @Column(name = "option_id", nullable = false)
    private Long optionId;

    @Column(name = "ingredient_id", nullable = false)
    private Long ingredientId;

    @Column(name = "delta_quantity", nullable = false, precision = 14, scale = 3)
    private BigDecimal deltaQuantity;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getRecipeId() { return recipeId; }
    public void setRecipeId(Long recipeId) { this.recipeId = recipeId; }

    public Long getOptionId() { return optionId; }
    public void setOptionId(Long optionId) { this.optionId = optionId; }

    public Long getIngredientId() { return ingredientId; }
    public void setIngredientId(Long ingredientId) { this.ingredientId = ingredientId; }

    public BigDecimal getDeltaQuantity() { return deltaQuantity; }
    public void setDeltaQuantity(BigDecimal deltaQuantity) { this.deltaQuantity = deltaQuantity; }
}
