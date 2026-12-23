package com.example.cafe.inventory.repository;

import com.example.cafe.inventory.entity.SupplierEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SupplierRepository extends JpaRepository<SupplierEntity, Long> {
    List<SupplierEntity> findAllByOrderByNameAsc();
}
