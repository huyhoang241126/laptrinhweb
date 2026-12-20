package com.example.cafe.product.repository;

import com.example.cafe.product.entity.ProductOptionGroup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProductOptionGroupRepository extends JpaRepository<ProductOptionGroup, ProductOptionGroup.Key> {
    List<ProductOptionGroup> findByProductIdOrderBySortOrderAsc(Long productId);
    List<ProductOptionGroup> findByProductIdInOrderBySortOrderAsc(List<Long> productIds);
    List<ProductOptionGroup> findByGroupId(Long groupId);
    boolean existsByGroupId(Long groupId);
    void deleteByProductId(Long productId);
}
