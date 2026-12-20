package com.example.cafe.store.service;

import com.cafe.common.error.ApiException;
import com.example.cafe.store.config.CacheConfig;
import com.example.cafe.store.dto.StoreDtos.CachedBranchConfig;
import com.example.cafe.store.dto.StoreDtos.OpeningHours;
import com.example.cafe.store.dto.StoreDtos.PickupConfig;
import com.example.cafe.store.dto.StoreDtos.ShippingPolicy;
import com.example.cafe.store.dto.StoreDtos.VietQrInfo;
import com.example.cafe.store.entity.Branch;
import com.example.cafe.store.repository.BranchRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class BranchConfigCache {

    private final BranchRepository branchRepository;
    private final ObjectMapper objectMapper;

    public BranchConfigCache(BranchRepository branchRepository, ObjectMapper objectMapper) {
        this.branchRepository = branchRepository;
        this.objectMapper = objectMapper;
    }

    @Cacheable(cacheNames = CacheConfig.BRANCH_CONFIG_CACHE, key = "#id")
    public CachedBranchConfig getBranchConfig(Long id) {
        Branch b = branchRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy chi nhánh"));
        return toCachedConfig(b);
    }

    @CacheEvict(cacheNames = CacheConfig.BRANCH_CONFIG_CACHE, key = "#id")
    public void evict(Long id) {
        // Evicted by Spring Cache
    }

    public CachedBranchConfig toCachedConfig(Branch b) {
        return new CachedBranchConfig(
                b.getId(),
                b.getName(),
                b.getAddress(),
                b.getPhone(),
                b.getLat(),
                b.getLng(),
                parseOpeningHours(b.getOpeningHoursJson()),
                parseVietQr(b.getVietQrJson()),
                parseShipping(b.getShippingJson()),
                parsePickup(b.getPickupJson()),
                b.getAcceptTimeoutMinutes()
        );
    }

    public List<OpeningHours> parseOpeningHours(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<List<OpeningHours>>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    private VietQrInfo parseVietQr(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, VietQrInfo.class);
        } catch (Exception e) {
            return null;
        }
    }

    private ShippingPolicy parseShipping(String json) {
        try {
            return objectMapper.readValue(json, ShippingPolicy.class);
        } catch (Exception e) {
            return new ShippingPolicy(false, 0, List.of(), null, 15, 5);
        }
    }

    private PickupConfig parsePickup(String json) {
        try {
            return objectMapper.readValue(json, PickupConfig.class);
        } catch (Exception e) {
            return new PickupConfig(15, 6, 15);
        }
    }
}
