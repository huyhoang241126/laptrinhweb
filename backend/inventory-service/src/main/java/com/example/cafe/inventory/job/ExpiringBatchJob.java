package com.example.cafe.inventory.job;

import com.cafe.common.util.TimeUtil;
import com.example.cafe.inventory.dto.InventoryDtos.AlertType;
import com.example.cafe.inventory.entity.IngredientBatchEntity;
import com.example.cafe.inventory.entity.IngredientEntity;
import com.example.cafe.inventory.repository.IngredientBatchRepository;
import com.example.cafe.inventory.repository.IngredientRepository;
import com.example.cafe.inventory.service.InventoryAlertAndAvailabilityService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Job 06:00 sáng giờ VN kiểm tra các lô còn <= 3 ngày hạn sử dụng (giữ khoá Redis lock:inventory:expiring),
 * tạo cảnh báo EXPIRING (không trùng theo (ingredientId, EXPIRING)) và phát sự kiện STOCK_ALERT.
 */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class ExpiringBatchJob {

    private static final Logger log = LoggerFactory.getLogger(ExpiringBatchJob.class);
    static final String LOCK_KEY = "lock:inventory:expiring";
    private static final Duration LOCK_TTL = Duration.ofMinutes(10);
    private static final int EXPIRING_DAYS_THRESHOLD = 3;

    private final StringRedisTemplate redisTemplate;
    private final IngredientBatchRepository batchRepo;
    private final IngredientRepository ingredientRepo;
    private final InventoryAlertAndAvailabilityService alertService;
    private final Clock clock;

    public ExpiringBatchJob(StringRedisTemplate redisTemplate,
                            IngredientBatchRepository batchRepo,
                            IngredientRepository ingredientRepo,
                            InventoryAlertAndAvailabilityService alertService,
                            Clock clock) {
        this.redisTemplate = redisTemplate;
        this.batchRepo = batchRepo;
        this.ingredientRepo = ingredientRepo;
        this.alertService = alertService;
        this.clock = clock;
    }

    @Scheduled(cron = "0 0 6 * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public void checkExpiringBatches() {
        Boolean acquired;
        try {
            acquired = redisTemplate.opsForValue().setIfAbsent(LOCK_KEY, "1", LOCK_TTL);
        } catch (Exception e) {
            log.warn("Redis unavailable while acquiring {}: {}", LOCK_KEY, e.getMessage());
            return;
        }
        if (!Boolean.TRUE.equals(acquired)) {
            return;
        }
        try {
            scanAndAlert();
        } finally {
            try {
                redisTemplate.delete(LOCK_KEY);
            } catch (Exception ignored) {
                // lock will expire via TTL
            }
        }
    }

    @Transactional
    public int scanAndAlert() {
        LocalDate today = LocalDate.now(clock.withZone(TimeUtil.VN_ZONE));
        LocalDate threshold = today.plusDays(EXPIRING_DAYS_THRESHOLD);
        List<IngredientBatchEntity> expiring = batchRepo.findExpiringOnOrBefore(threshold);
        if (expiring.isEmpty()) {
            return 0;
        }

        // Earliest expiry per ingredient
        Map<Long, LocalDate> earliestByIngredient = new LinkedHashMap<>();
        for (IngredientBatchEntity batch : expiring) {
            earliestByIngredient.merge(
                    batch.getIngredientId(),
                    batch.getExpiryDate(),
                    (a, b) -> a.isBefore(b) ? a : b
            );
        }

        Map<Long, IngredientEntity> ingredients = ingredientRepo.findAllById(earliestByIngredient.keySet()).stream()
                .collect(Collectors.toMap(IngredientEntity::getId, Function.identity()));

        int created = 0;
        for (Map.Entry<Long, LocalDate> entry : earliestByIngredient.entrySet()) {
            IngredientEntity ing = ingredients.get(entry.getKey());
            if (ing == null) {
                continue;
            }
            String message = "Nguyên liệu '" + ing.getName() + "' có lô sắp hết hạn vào ngày " + entry.getValue();
            if (alertService.createAlertIfAbsent(ing, AlertType.EXPIRING, message, "") != null) {
                created++;
            }
        }
        return created;
    }
}
