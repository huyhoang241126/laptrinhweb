package com.example.cafe.inventory.service;

import com.cafe.common.util.TimeUtil;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.inventory.domain.FefoCalculator;
import com.example.cafe.inventory.dto.InventoryDtos.AlertType;
import com.example.cafe.inventory.dto.InventoryDtos.IngredientStatus;
import com.example.cafe.inventory.entity.IngredientEntity;
import com.example.cafe.inventory.entity.OptionAdjustmentEntity;
import com.example.cafe.inventory.entity.RecipeEntity;
import com.example.cafe.inventory.entity.RecipeLineEntity;
import com.example.cafe.inventory.entity.StockAlertEntity;
import com.example.cafe.inventory.repository.IngredientRepository;
import com.example.cafe.inventory.repository.OptionAdjustmentRepository;
import com.example.cafe.inventory.repository.RecipeLineRepository;
import com.example.cafe.inventory.repository.RecipeRepository;
import com.example.cafe.inventory.repository.StockAlertRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class InventoryAlertAndAvailabilityService {

    private final IngredientRepository ingredientRepo;
    private final RecipeRepository recipeRepo;
    private final RecipeLineRepository recipeLineRepo;
    private final OptionAdjustmentRepository optionAdjRepo;
    private final StockAlertRepository alertRepo;
    private final OutboxPublisher outboxPublisher;
    private final Clock clock;

    public InventoryAlertAndAvailabilityService(IngredientRepository ingredientRepo,
                                                RecipeRepository recipeRepo,
                                                RecipeLineRepository recipeLineRepo,
                                                OptionAdjustmentRepository optionAdjRepo,
                                                StockAlertRepository alertRepo,
                                                OutboxPublisher outboxPublisher,
                                                Clock clock) {
        this.ingredientRepo = ingredientRepo;
        this.recipeRepo = recipeRepo;
        this.recipeLineRepo = recipeLineRepo;
        this.optionAdjRepo = optionAdjRepo;
        this.alertRepo = alertRepo;
        this.outboxPublisher = outboxPublisher;
        this.clock = clock;
    }

    /**
     * Cập nhật status của nguyên liệu; nếu chuyển vào/ra khỏi OUT thì phát AVAILABILITY_CHANGE;
     * nếu ở trạng thái OUT hoặc LOW thì tạo cảnh báo STOCK_ALERT (chống trùng theo (ingredientId, type)).
     */
    public void syncStatusAlertsAndAvailability(IngredientEntity ingredient, IngredientStatus previousStatus, String traceId) {
        IngredientStatus newStatus = FefoCalculator.computeStatus(ingredient.getOnHand(), ingredient.getMinLevel());
        ingredient.setStatus(newStatus);
        ingredient.setUpdatedAt(clock.instant());
        ingredientRepo.save(ingredient);

        if (newStatus == IngredientStatus.OUT) {
            createAlertIfAbsent(
                    ingredient,
                    AlertType.OUT_OF_STOCK,
                    "Nguyên liệu '" + ingredient.getName() + "' đã hết tồn kho (tồn: "
                            + ingredient.getOnHand().stripTrailingZeros().toPlainString() + " " + ingredient.getUnit() + ")",
                    traceId
            );
        } else if (newStatus == IngredientStatus.LOW) {
            createAlertIfAbsent(
                    ingredient,
                    AlertType.LOW_STOCK,
                    "Nguyên liệu '" + ingredient.getName() + "' dưới ngưỡng tối thiểu (tồn: "
                            + ingredient.getOnHand().stripTrailingZeros().toPlainString() + "/"
                            + ingredient.getMinLevel().stripTrailingZeros().toPlainString() + " " + ingredient.getUnit() + ")",
                    traceId
            );
        }

        if (previousStatus != IngredientStatus.OUT && newStatus == IngredientStatus.OUT) {
            emitUnavailableForIngredient(ingredient.getId(), traceId);
        } else if (previousStatus == IngredientStatus.OUT && newStatus != IngredientStatus.OUT) {
            emitReopenedForIngredient(ingredient.getId(), traceId);
        }
    }

    public StockAlertEntity createAlertIfAbsent(IngredientEntity ingredient,
                                                AlertType type,
                                                String message,
                                                String traceId) {
        if (alertRepo.existsByIngredientIdAndTypeAndAcknowledgedFalse(ingredient.getId(), type)) {
            return null;
        }
        Instant now = clock.instant();
        StockAlertEntity alert = new StockAlertEntity();
        alert.setIngredientId(ingredient.getId());
        alert.setType(type);
        alert.setMessage(message);
        alert.setAcknowledged(false);
        alert.setCreatedAt(now);
        StockAlertEntity saved = alertRepo.save(alert);

        EventPayloads.StockAlertPayload payload = new EventPayloads.StockAlertPayload(
                saved.getId(),
                saved.getType().name(),
                ingredient.getId(),
                ingredient.getName(),
                saved.getMessage(),
                OffsetDateTime.ofInstant(now, TimeUtil.VN_ZONE)
        );
        outboxPublisher.enqueue(
                Topics.INVENTORY_EVENTS,
                String.valueOf(ingredient.getId()),
                EventPayloads.STOCK_ALERT,
                payload,
                traceId
        );
        return saved;
    }

    private void emitUnavailableForIngredient(Long ingredientId, String traceId) {
        List<Long> productIds = findAffectedProductIds(ingredientId);
        List<Long> optionIds = findAffectedOptionIds(ingredientId);
        if (productIds.isEmpty() && optionIds.isEmpty()) {
            return;
        }
        outboxPublisher.enqueue(
                Topics.INVENTORY_EVENTS,
                String.valueOf(ingredientId),
                EventPayloads.AVAILABILITY_CHANGE,
                new EventPayloads.AvailabilityChangePayload(productIds, optionIds, false),
                traceId
        );
    }

    private void emitReopenedForIngredient(Long ingredientId, String traceId) {
        List<RecipeLineEntity> linesUsing = recipeLineRepo.findByIngredientId(ingredientId).stream()
                .filter(l -> l.getQuantity().compareTo(BigDecimal.ZERO) > 0)
                .toList();
        List<Long> reopenedProductIds = new ArrayList<>();
        if (!linesUsing.isEmpty()) {
            Set<Long> recipeIds = linesUsing.stream().map(RecipeLineEntity::getRecipeId).collect(Collectors.toSet());
            List<RecipeLineEntity> allLinesForRecipes = recipeLineRepo.findByRecipeIdIn(recipeIds);
            Set<Long> allIngredientIds = allLinesForRecipes.stream()
                    .map(RecipeLineEntity::getIngredientId)
                    .collect(Collectors.toSet());
            Map<Long, IngredientEntity> ingMap = ingredientRepo.findAllById(allIngredientIds).stream()
                    .collect(Collectors.toMap(IngredientEntity::getId, Function.identity()));
            Map<Long, List<RecipeLineEntity>> linesByRecipe = allLinesForRecipes.stream()
                    .collect(Collectors.groupingBy(RecipeLineEntity::getRecipeId));
            Map<Long, RecipeEntity> recipeMap = recipeRepo.findByIdIn(recipeIds).stream()
                    .collect(Collectors.toMap(RecipeEntity::getId, Function.identity()));

            for (Long recipeId : recipeIds) {
                List<RecipeLineEntity> rLines = linesByRecipe.getOrDefault(recipeId, List.of());
                boolean allAvailable = rLines.stream()
                        .filter(l -> l.getQuantity().compareTo(BigDecimal.ZERO) > 0)
                        .allMatch(l -> {
                            IngredientEntity ing = ingMap.get(l.getIngredientId());
                            return ing != null && ing.getOnHand().compareTo(BigDecimal.ZERO) > 0;
                        });
                if (allAvailable) {
                    RecipeEntity recipe = recipeMap.get(recipeId);
                    if (recipe != null) {
                        reopenedProductIds.add(recipe.getProductId());
                    }
                }
            }
        }

        List<Long> candidateOptionIds = findAffectedOptionIds(ingredientId);
        List<Long> reopenedOptionIds = new ArrayList<>();
        if (!candidateOptionIds.isEmpty()) {
            List<OptionAdjustmentEntity> allAdjs = optionAdjRepo.findByOptionIdIn(candidateOptionIds);
            Set<Long> optIngIds = allAdjs.stream()
                    .filter(a -> a.getDeltaQuantity().compareTo(BigDecimal.ZERO) > 0)
                    .map(OptionAdjustmentEntity::getIngredientId)
                    .collect(Collectors.toSet());
            Map<Long, IngredientEntity> ingMap = ingredientRepo.findAllById(optIngIds).stream()
                    .collect(Collectors.toMap(IngredientEntity::getId, Function.identity()));
            Map<Long, List<OptionAdjustmentEntity>> adjsByOption = allAdjs.stream()
                    .collect(Collectors.groupingBy(OptionAdjustmentEntity::getOptionId));

            for (Long optionId : candidateOptionIds) {
                boolean allAvailable = adjsByOption.getOrDefault(optionId, List.of()).stream()
                        .filter(a -> a.getDeltaQuantity().compareTo(BigDecimal.ZERO) > 0)
                        .allMatch(a -> {
                            IngredientEntity ing = ingMap.get(a.getIngredientId());
                            return ing != null && ing.getOnHand().compareTo(BigDecimal.ZERO) > 0;
                        });
                if (allAvailable) {
                    reopenedOptionIds.add(optionId);
                }
            }
        }

        if (!reopenedProductIds.isEmpty() || !reopenedOptionIds.isEmpty()) {
            outboxPublisher.enqueue(
                    Topics.INVENTORY_EVENTS,
                    String.valueOf(ingredientId),
                    EventPayloads.AVAILABILITY_CHANGE,
                    new EventPayloads.AvailabilityChangePayload(reopenedProductIds, reopenedOptionIds, true),
                    traceId
            );
        }
    }

    private List<Long> findAffectedProductIds(Long ingredientId) {
        List<RecipeLineEntity> lines = recipeLineRepo.findByIngredientId(ingredientId).stream()
                .filter(l -> l.getQuantity().compareTo(BigDecimal.ZERO) > 0)
                .toList();
        if (lines.isEmpty()) {
            return List.of();
        }
        Set<Long> recipeIds = lines.stream().map(RecipeLineEntity::getRecipeId).collect(Collectors.toSet());
        return recipeRepo.findByIdIn(recipeIds).stream()
                .map(RecipeEntity::getProductId)
                .distinct()
                .sorted()
                .toList();
    }

    private List<Long> findAffectedOptionIds(Long ingredientId) {
        Set<Long> optionIds = optionAdjRepo.findByIngredientId(ingredientId).stream()
                .filter(a -> a.getDeltaQuantity().compareTo(BigDecimal.ZERO) > 0)
                .map(OptionAdjustmentEntity::getOptionId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return optionIds.stream().sorted().toList();
    }
}
