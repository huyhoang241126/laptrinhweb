package com.example.cafe.inventory.service;

import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.inventory.client.OrderClient;
import com.example.cafe.inventory.domain.FefoCalculator;
import com.example.cafe.inventory.domain.FefoCalculator.BatchDeduction;
import com.example.cafe.inventory.domain.FefoCalculator.BatchSlice;
import com.example.cafe.inventory.domain.FefoCalculator.FefoResult;
import com.example.cafe.inventory.domain.FefoCalculator.OptionAdjustmentSpec;
import com.example.cafe.inventory.domain.FefoCalculator.RecipeLineSpec;
import com.example.cafe.inventory.dto.InventoryDtos.IngredientStatus;
import com.example.cafe.inventory.dto.InventoryDtos.MovementType;
import com.example.cafe.inventory.entity.ConsumedOrderEntity;
import com.example.cafe.inventory.entity.IngredientBatchEntity;
import com.example.cafe.inventory.entity.IngredientEntity;
import com.example.cafe.inventory.entity.ProcessedEventEntity;
import com.example.cafe.inventory.entity.ProcessedEventId;
import com.example.cafe.inventory.entity.RecipeEntity;
import com.example.cafe.inventory.entity.StockMovementEntity;
import com.example.cafe.inventory.repository.ConsumedOrderRepository;
import com.example.cafe.inventory.repository.IngredientBatchRepository;
import com.example.cafe.inventory.repository.IngredientRepository;
import com.example.cafe.inventory.repository.OptionAdjustmentRepository;
import com.example.cafe.inventory.repository.ProcessedEventRepository;
import com.example.cafe.inventory.repository.RecipeLineRepository;
import com.example.cafe.inventory.repository.RecipeRepository;
import com.example.cafe.inventory.repository.StockMovementRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class InventoryConsumptionService {

    private static final Logger log = LoggerFactory.getLogger(InventoryConsumptionService.class);
    private static final String CONSUMER_NAME = "inventory-service";

    private final ObjectMapper objectMapper;
    private final OrderClient orderClient;
    private final IngredientRepository ingredientRepo;
    private final IngredientBatchRepository batchRepo;
    private final RecipeRepository recipeRepo;
    private final RecipeLineRepository recipeLineRepo;
    private final OptionAdjustmentRepository optionAdjRepo;
    private final StockMovementRepository movementRepo;
    private final ConsumedOrderRepository consumedOrderRepo;
    private final ProcessedEventRepository processedEventRepo;
    private final InventoryAlertAndAvailabilityService alertAndAvailabilityService;
    private final OutboxPublisher outboxPublisher;
    private final Clock clock;

    public InventoryConsumptionService(ObjectMapper objectMapper,
                                       OrderClient orderClient,
                                       IngredientRepository ingredientRepo,
                                       IngredientBatchRepository batchRepo,
                                       RecipeRepository recipeRepo,
                                       RecipeLineRepository recipeLineRepo,
                                       OptionAdjustmentRepository optionAdjRepo,
                                       StockMovementRepository movementRepo,
                                       ConsumedOrderRepository consumedOrderRepo,
                                       ProcessedEventRepository processedEventRepo,
                                       InventoryAlertAndAvailabilityService alertAndAvailabilityService,
                                       OutboxPublisher outboxPublisher,
                                       Clock clock) {
        this.objectMapper = objectMapper;
        this.orderClient = orderClient;
        this.ingredientRepo = ingredientRepo;
        this.batchRepo = batchRepo;
        this.recipeRepo = recipeRepo;
        this.recipeLineRepo = recipeLineRepo;
        this.optionAdjRepo = optionAdjRepo;
        this.movementRepo = movementRepo;
        this.consumedOrderRepo = consumedOrderRepo;
        this.processedEventRepo = processedEventRepo;
        this.alertAndAvailabilityService = alertAndAvailabilityService;
        this.outboxPublisher = outboxPublisher;
        this.clock = clock;
    }

    @Transactional
    public void handleOrderEventMessage(String message) throws Exception {
        EventEnvelope<JsonNode> envelope = objectMapper.readValue(
                message, new TypeReference<EventEnvelope<JsonNode>>() {}
        );
        if (envelope.eventId() != null
                && processedEventRepo.existsById(new ProcessedEventId(envelope.eventId(), CONSUMER_NAME))) {
            return;
        }

        if (EventPayloads.ORDER_STATUS_CHANGED.equals(envelope.eventType()) && envelope.payload() != null) {
            EventPayloads.OrderStatusChangedPayload payload =
                    objectMapper.treeToValue(envelope.payload(), EventPayloads.OrderStatusChangedPayload.class);
            if ("PREPARING".equals(payload.to())) {
                consumeForOrder(payload.orderId(), envelope.traceId());
            }
        }

        if (envelope.eventId() != null) {
            processedEventRepo.save(new ProcessedEventEntity(envelope.eventId(), CONSUMER_NAME, clock.instant()));
        }
    }

    /**
     * Trừ kho FEFO cho đơn hàng chuyển sang PREPARING (idempotent theo consumed_order.order_id).
     */
    @Transactional
    public boolean consumeForOrder(long orderId, String traceId) {
        if (consumedOrderRepo.existsById(orderId)) {
            log.info("Order {} already consumed, skipping duplicate deduction", orderId);
            return false;
        }

        OrderClient.OrderDto order = orderClient.getOrder(orderId);
        if (order == null || order.items() == null || order.items().isEmpty()) {
            consumedOrderRepo.save(new ConsumedOrderEntity(orderId, 0L, clock.instant()));
            outboxPublisher.enqueue(
                    Topics.INVENTORY_EVENTS,
                    String.valueOf(orderId),
                    EventPayloads.CONSUMED,
                    new EventPayloads.InventoryConsumedPayload(orderId, 0L, List.of()),
                    traceId
            );
            return true;
        }

        Instant now = clock.instant();
        List<EventPayloads.ItemCost> itemCosts = new ArrayList<>();
        long totalOrderCost = 0L;

        // Track previous status per ingredient so we emit AVAILABILITY_CHANGE once per ingredient
        Map<Long, IngredientStatus> initialStatusByIngredient = new HashMap<>();
        Map<Long, IngredientEntity> touchedIngredients = new HashMap<>();

        for (OrderClient.OrderItemDto item : order.items()) {
            if (item.productId() == null || item.quantity() <= 0) {
                continue;
            }
            Optional<RecipeEntity> recipeOpt = recipeRepo.findByProductId(item.productId());
            if (recipeOpt.isEmpty()) {
                itemCosts.add(new EventPayloads.ItemCost(item.productId(), 0L));
                continue;
            }
            RecipeEntity recipe = recipeOpt.get();
            List<RecipeLineSpec> lineSpecs = recipeLineRepo.findByRecipeIdOrderByIdAsc(recipe.getId()).stream()
                    .map(l -> new RecipeLineSpec(l.getIngredientId(), l.getQuantity()))
                    .toList();
            List<OptionAdjustmentSpec> adjSpecs = optionAdjRepo.findByRecipeIdOrderByIdAsc(recipe.getId()).stream()
                    .map(a -> new OptionAdjustmentSpec(a.getOptionId(), a.getIngredientId(), a.getDeltaQuantity()))
                    .toList();
            List<Long> chosenOptionIds = item.chosen() == null
                    ? List.of()
                    : item.chosen().stream()
                            .map(OrderClient.ChosenOptionDto::optionId)
                            .filter(id -> id != null)
                            .toList();

            Map<Long, BigDecimal> needs = FefoCalculator.calculateIngredientNeeds(
                    lineSpecs, adjSpecs, chosenOptionIds, item.quantity()
            );

            BigDecimal itemCostDecimal = BigDecimal.ZERO;
            for (Map.Entry<Long, BigDecimal> need : needs.entrySet()) {
                Long ingredientId = need.getKey();
                BigDecimal requiredQty = need.getValue();
                if (requiredQty.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }

                IngredientEntity ingredient = touchedIngredients.computeIfAbsent(
                        ingredientId,
                        id -> ingredientRepo.findById(id).orElse(null)
                );
                if (ingredient == null) {
                    continue;
                }
                initialStatusByIngredient.putIfAbsent(ingredientId, ingredient.getStatus());

                List<IngredientBatchEntity> batches = batchRepo.findAvailableByIngredientIdForUpdate(ingredientId);
                Map<Long, IngredientBatchEntity> batchById = batches.stream()
                        .collect(Collectors.toMap(IngredientBatchEntity::getId, Function.identity()));
                List<BatchSlice> slices = batches.stream()
                        .map(b -> new BatchSlice(b.getId(), b.getQuantityRemaining(), b.getUnitCost(), b.getExpiryDate()))
                        .toList();

                FefoResult fefo = FefoCalculator.deduct(slices, requiredQty, ingredient.getAvgCost());
                for (BatchDeduction d : fefo.deductions()) {
                    IngredientBatchEntity batch = batchById.get(d.batchId());
                    if (batch != null) {
                        batch.setQuantityRemaining(d.remaining());
                        batchRepo.save(batch);
                    }
                }

                ingredient.setOnHand(ingredient.getOnHand().subtract(requiredQty));
                long movementCost = fefo.roundedTotalCost();
                itemCostDecimal = itemCostDecimal.add(fefo.totalCost());

                StockMovementEntity movement = new StockMovementEntity();
                movement.setIngredientId(ingredientId);
                movement.setType(MovementType.CONSUME);
                movement.setQuantity(requiredQty);
                movement.setCost(movementCost);
                movement.setOrderId(orderId);
                movement.setNote("Đơn #" + (order.code() != null ? order.code() : orderId));
                movement.setCreatedAt(now);
                movementRepo.save(movement);
            }

            long roundedItemCost = itemCostDecimal.setScale(0, RoundingMode.HALF_UP).longValue();
            itemCosts.add(new EventPayloads.ItemCost(item.productId(), roundedItemCost));
            totalOrderCost += roundedItemCost;
        }

        for (Map.Entry<Long, IngredientEntity> entry : touchedIngredients.entrySet()) {
            IngredientStatus previousStatus = initialStatusByIngredient.get(entry.getKey());
            alertAndAvailabilityService.syncStatusAlertsAndAvailability(entry.getValue(), previousStatus, traceId);
        }

        consumedOrderRepo.save(new ConsumedOrderEntity(orderId, totalOrderCost, now));

        outboxPublisher.enqueue(
                Topics.INVENTORY_EVENTS,
                String.valueOf(orderId),
                EventPayloads.CONSUMED,
                new EventPayloads.InventoryConsumedPayload(orderId, totalOrderCost, itemCosts),
                traceId
        );
        return true;
    }
}
