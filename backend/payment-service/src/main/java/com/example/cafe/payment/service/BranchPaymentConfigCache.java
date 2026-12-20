package com.example.cafe.payment.service;

import com.cafe.common.error.ApiException;
import com.example.cafe.payment.client.StoreClient;
import com.example.cafe.payment.client.StoreClient.BranchPaymentConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bộ nhớ đệm cấu hình thanh toán của chi nhánh (TTL 10 phút) để VietQR vẫn dùng được
 * trong 10 phút nếu store-service tạm gián đoạn; thiếu cache thì trả 503 SERVICE_UNAVAILABLE.
 */
@Component
public class BranchPaymentConfigCache {
    private static final Logger log = LoggerFactory.getLogger(BranchPaymentConfigCache.class);
    public static final Duration TTL = Duration.ofMinutes(10);

    private record CachedEntry(BranchPaymentConfig config, Instant cachedAt) {}

    private final StoreClient storeClient;
    private final Clock clock;
    private final Map<Long, CachedEntry> cache = new ConcurrentHashMap<>();

    public BranchPaymentConfigCache(StoreClient storeClient, Clock clock) {
        this.storeClient = storeClient;
        this.clock = clock;
    }

    public BranchPaymentConfig getRequired(Long branchId) {
        return getOptional(branchId)
                .orElseThrow(() -> ApiException.serviceUnavailable("Không thể lấy cấu hình ngân hàng từ store-service"));
    }

    public Optional<BranchPaymentConfig> getOptional(Long branchId) {
        long id = branchId != null ? branchId : 1L;
        Instant now = clock.instant();
        CachedEntry existing = cache.get(id);
        if (existing != null && now.isBefore(existing.cachedAt().plus(TTL))) {
            return Optional.of(existing.config());
        }
        try {
            BranchPaymentConfig fresh = storeClient.getPaymentConfig(id);
            if (fresh != null) {
                cache.put(id, new CachedEntry(fresh, now));
                return Optional.of(fresh);
            }
        } catch (Exception e) {
            log.warn("Failed to fetch payment config for branch {} from store-service: {}", id, e.getMessage());
        }
        return Optional.empty();
    }
}
