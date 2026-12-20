package com.example.cafe.product.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "products")
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "name_search", nullable = false, length = 160)
    private String nameSearch;

    @Column(nullable = false, unique = true, length = 140)
    private String slug;

    @Column(name = "short_description", nullable = false, length = 255)
    private String shortDescription = "";

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description = "";

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    @Column(name = "category_id", nullable = false)
    private Long categoryId;

    @Column(name = "base_price", nullable = false)
    private long basePrice;

    @Column(name = "dietary_tags", nullable = false, length = 255)
    private String dietaryTags = "";

    @Column(name = "flavor_tags", nullable = false, length = 255)
    private String flavorTags = "";

    @Column(name = "caffeine_mg")
    private Integer caffeineMg;

    @Column(name = "prep_seconds", nullable = false)
    private int prepSeconds = 120;

    @Column(name = "manual_available", nullable = false)
    private boolean manualAvailable = true;

    @Column(name = "out_of_stock", nullable = false)
    private boolean outOfStock = false;

    @Column(name = "rating_avg", nullable = false)
    private double ratingAvg = 0.0;

    @Column(name = "rating_count", nullable = false)
    private int ratingCount = 0;

    @Column(name = "popularity_score", nullable = false)
    private int popularityScore = 0;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getNameSearch() { return nameSearch; }
    public void setNameSearch(String nameSearch) { this.nameSearch = nameSearch; }
    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }
    public String getShortDescription() { return shortDescription; }
    public void setShortDescription(String shortDescription) { this.shortDescription = shortDescription; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
    public Long getCategoryId() { return categoryId; }
    public void setCategoryId(Long categoryId) { this.categoryId = categoryId; }
    public long getBasePrice() { return basePrice; }
    public void setBasePrice(long basePrice) { this.basePrice = basePrice; }
    public String getDietaryTags() { return dietaryTags; }
    public void setDietaryTags(String dietaryTags) { this.dietaryTags = dietaryTags; }
    public String getFlavorTags() { return flavorTags; }
    public void setFlavorTags(String flavorTags) { this.flavorTags = flavorTags; }
    public Integer getCaffeineMg() { return caffeineMg; }
    public void setCaffeineMg(Integer caffeineMg) { this.caffeineMg = caffeineMg; }
    public int getPrepSeconds() { return prepSeconds; }
    public void setPrepSeconds(int prepSeconds) { this.prepSeconds = prepSeconds; }
    public boolean isManualAvailable() { return manualAvailable; }
    public void setManualAvailable(boolean manualAvailable) { this.manualAvailable = manualAvailable; }
    public boolean isOutOfStock() { return outOfStock; }
    public void setOutOfStock(boolean outOfStock) { this.outOfStock = outOfStock; }
    public double getRatingAvg() { return ratingAvg; }
    public void setRatingAvg(double ratingAvg) { this.ratingAvg = ratingAvg; }
    public int getRatingCount() { return ratingCount; }
    public void setRatingCount(int ratingCount) { this.ratingCount = ratingCount; }
    public int getPopularityScore() { return popularityScore; }
    public void setPopularityScore(int popularityScore) { this.popularityScore = popularityScore; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
