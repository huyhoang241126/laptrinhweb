package com.example.cafe.notification.service;

import com.example.cafe.notification.client.UserClient;
import com.example.cafe.notification.config.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Tra cứu danh sách userId có quyền cụ thể từ user-service, cache 60s (permHolders, fail-open).
 */
@Service
public class PermissionHolderLookupService {

    private final UserClient userClient;

    public PermissionHolderLookupService(UserClient userClient) {
        this.userClient = userClient;
    }

    @Cacheable(cacheNames = CacheConfig.PERM_HOLDERS_CACHE, key = "#perm")
    public List<Long> getUserIdsByPermission(String perm) {
        UserClient.UserIdsResponse res = userClient.getUserIdsByPermission(perm);
        if (res == null || res.userIds() == null) {
            return List.of();
        }
        return List.copyOf(res.userIds());
    }
}
