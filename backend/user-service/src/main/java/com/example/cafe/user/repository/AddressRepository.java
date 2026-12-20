package com.example.cafe.user.repository;

import com.example.cafe.user.entity.AddressEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AddressRepository extends JpaRepository<AddressEntity, Long> {
    List<AddressEntity> findByUserIdOrderByIdAsc(Long userId);
    Optional<AddressEntity> findByIdAndUserId(Long id, Long userId);
}
