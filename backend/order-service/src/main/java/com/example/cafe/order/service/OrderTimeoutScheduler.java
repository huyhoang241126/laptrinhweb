package com.example.cafe.order.service;

import com.example.cafe.order.client.StoreClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

/**
 * Tự huỷ đơn PENDING quá acceptTimeoutMinutes với reason = "TIMEOUT" (CI-01 / H5.1).
 * Dùng khoá Redis phân tán lock:order:autocancel (SET NX PX 25000) theo B8.
 */
@Component
public class OrderTimeoutScheduler {
    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutScheduler.class);
    public static final String LOCK_KEY = "lock:order:autocancel";
    public static final Duration LOCK_TTL = Duration.ofMillis(25_000);

    private final OrderService orderService;
    private final StoreClient storeClient;
    private final StringRedisTemplate redis;
    private final int defaultAcceptTimeoutMinutes;

    public OrderTimeoutScheduler(OrderService orderService,
                                 StoreClient storeClient,
                                 StringRedisTemplate redis,
                                 @Value("${order.accept-timeout-minutes:10}") int defaultAcceptTimeoutMinutes) {
        this.orderService = orderService;
        this.storeClient = storeClient;
        this.redis = redis;
        this.defaultAcceptTimeoutMinutes = defaultAcceptTimeoutMinutes;
    }

    @Scheduled(fixedDelayString = "${order.timeout-check-ms:30000}")
    public void cancelExpiredPendingOrders() {
        String lockToken = UUID.randomUUID().toString();
        Boolean acquired;
        try {
            acquired = redis.opsForValue().setIfAbsent(LOCK_KEY, lockToken, LOCK_TTL);
        } catch (Exception e) {
            log.warn("Failed to acquire Redis lock {}: {}", LOCK_KEY, e.getMessage());
            return;
        }
        if (!Boolean.TRUE.equals(acquired)) {
            return;
        }
        try {
            int timeoutMinutes = resolveAcceptTimeoutMinutes();
            int count = orderService.cancelTimedOutOrders(timeoutMinutes);
            if (count > 0) {
                log.info("Auto-cancelled {} timed-out PENDING orders (>{}m, reason=TIMEOUT)", count, timeoutMinutes);
            }
        } catch (Exception e) {
            log.error("Error running order timeout scheduler", e);
        } finally {
            try {
                if (lockToken.equals(redis.opsForValue().get(LOCK_KEY))) {
                    redis.delete(LOCK_KEY);
                }
            } catch (Exception ignored) {
            }
        }
    }

    private int resolveAcceptTimeoutMinutes() {
        try {
            StoreClient.BranchOrderContext ctx = storeClient.getBranchOrderContext(1L);
            if (ctx != null && ctx.acceptTimeoutMinutes() > 0) {
                return ctx.acceptTimeoutMinutes();
            }
        } catch (Exception ignored) {
        }
        return defaultAcceptTimeoutMinutes;
    }
}
