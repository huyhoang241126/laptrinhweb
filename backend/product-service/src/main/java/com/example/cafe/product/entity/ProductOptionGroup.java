package com.example.cafe.product.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.util.Objects;

@Entity
@Table(name = "product_option_groups")
@IdClass(ProductOptionGroup.Key.class)
public class ProductOptionGroup {
    @Id
    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Id
    @Column(name = "group_id", nullable = false)
    private Long groupId;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 0;

    public ProductOptionGroup() {}

    public ProductOptionGroup(Long productId, Long groupId, int sortOrder) {
        this.productId = productId;
        this.groupId = groupId;
        this.sortOrder = sortOrder;
    }

    public Long getProductId() { return productId; }
    public void setProductId(Long productId) { this.productId = productId; }
    public Long getGroupId() { return groupId; }
    public void setGroupId(Long groupId) { this.groupId = groupId; }
    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }

    public static class Key implements Serializable {
        private Long productId;
        private Long groupId;

        public Key() {}
        public Key(Long productId, Long groupId) {
            this.productId = productId;
            this.groupId = groupId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Key k)) return false;
            return Objects.equals(productId, k.productId) && Objects.equals(groupId, k.groupId);
        }

        @Override
        public int hashCode() { return Objects.hash(productId, groupId); }
    }
}
