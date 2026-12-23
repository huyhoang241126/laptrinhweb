package com.example.cafe.inventory.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.inventory.domain.FefoCalculator;
import com.example.cafe.inventory.domain.FefoCalculator.BatchDeduction;
import com.example.cafe.inventory.domain.FefoCalculator.BatchSlice;
import com.example.cafe.inventory.domain.FefoCalculator.FefoResult;
import com.example.cafe.inventory.domain.FefoCalculator.VarianceResult;
import com.example.cafe.inventory.dto.InventoryDtos.*;
import com.example.cafe.inventory.entity.*;
import com.example.cafe.inventory.repository.*;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class InventoryService {

    private static final DateTimeFormatter CODE_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final IngredientRepository ingredientRepo;
    private final IngredientBatchRepository batchRepo;
    private final SupplierRepository supplierRepo;
    private final PurchaseReceiptRepository receiptRepo;
    private final PurchaseReceiptLineRepository receiptLineRepo;
    private final RecipeRepository recipeRepo;
    private final RecipeLineRepository recipeLineRepo;
    private final OptionAdjustmentRepository optionAdjRepo;
    private final StockMovementRepository movementRepo;
    private final StocktakeRepository stocktakeRepo;
    private final StocktakeLineRepository stocktakeLineRepo;
    private final StockAlertRepository alertRepo;
    private final InventoryAlertAndAvailabilityService alertAndAvailabilityService;
    private final OutboxPublisher outboxPublisher;
    private final Clock clock;

    public InventoryService(IngredientRepository ingredientRepo,
                            IngredientBatchRepository batchRepo,
                            SupplierRepository supplierRepo,
                            PurchaseReceiptRepository receiptRepo,
                            PurchaseReceiptLineRepository receiptLineRepo,
                            RecipeRepository recipeRepo,
                            RecipeLineRepository recipeLineRepo,
                            OptionAdjustmentRepository optionAdjRepo,
                            StockMovementRepository movementRepo,
                            StocktakeRepository stocktakeRepo,
                            StocktakeLineRepository stocktakeLineRepo,
                            StockAlertRepository alertRepo,
                            InventoryAlertAndAvailabilityService alertAndAvailabilityService,
                            OutboxPublisher outboxPublisher,
                            Clock clock) {
        this.ingredientRepo = ingredientRepo;
        this.batchRepo = batchRepo;
        this.supplierRepo = supplierRepo;
        this.receiptRepo = receiptRepo;
        this.receiptLineRepo = receiptLineRepo;
        this.recipeRepo = recipeRepo;
        this.recipeLineRepo = recipeLineRepo;
        this.optionAdjRepo = optionAdjRepo;
        this.movementRepo = movementRepo;
        this.stocktakeRepo = stocktakeRepo;
        this.stocktakeLineRepo = stocktakeLineRepo;
        this.alertRepo = alertRepo;
        this.alertAndAvailabilityService = alertAndAvailabilityService;
        this.outboxPublisher = outboxPublisher;
        this.clock = clock;
    }

    // ==================== INGREDIENTS ====================

    @Transactional(readOnly = true)
    public List<IngredientDto> listIngredients(IngredientStatus status, String query) {
        List<IngredientEntity> list = status != null
                ? ingredientRepo.findAllByStatusOrderByNameAsc(status)
                : ingredientRepo.findAllByOrderByNameAsc();

        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        Map<Long, LocalDate> nearestByIng = new HashMap<>();
        for (Object[] row : batchRepo.findNearestExpiryByIngredient()) {
            nearestByIng.put((Long) row[0], (LocalDate) row[1]);
        }

        return list.stream()
                .filter(i -> q.isEmpty() || i.getName().toLowerCase(Locale.ROOT).contains(q))
                .map(i -> toIngredientDto(i, nearestByIng.get(i.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public IngredientDto getIngredient(Long id) {
        IngredientEntity entity = findIngredientOrThrow(id);
        LocalDate nearest = batchRepo.findNearestExpiryForIngredient(id);
        return toIngredientDto(entity, nearest);
    }

    @Transactional
    public IngredientDto createIngredient(CreateIngredientRequest req) {
        String name = req.name().trim();
        if (ingredientRepo.existsByNameIgnoreCase(name)) {
            throw new ApiException(ErrorCode.CONFLICT, "Nguyên liệu '" + name + "' đã tồn tại");
        }
        Instant now = clock.instant();
        IngredientEntity entity = new IngredientEntity();
        entity.setName(name);
        entity.setUnit(req.unit().trim());
        entity.setOnHand(BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP));
        entity.setMinLevel(req.minLevel().setScale(3, RoundingMode.HALF_UP));
        entity.setAvgCost(req.avgCost() == null
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : req.avgCost().setScale(2, RoundingMode.HALF_UP));
        entity.setStatus(FefoCalculator.computeStatus(entity.getOnHand(), entity.getMinLevel()));
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        IngredientEntity saved = ingredientRepo.save(entity);
        return toIngredientDto(saved, null);
    }

    @Transactional
    public IngredientDto updateIngredient(Long id, UpdateIngredientRequest req) {
        IngredientEntity entity = findIngredientOrThrow(id);
        String name = req.name().trim();
        if (ingredientRepo.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new ApiException(ErrorCode.CONFLICT, "Nguyên liệu '" + name + "' đã tồn tại");
        }
        IngredientStatus prev = entity.getStatus();
        entity.setName(name);
        entity.setUnit(req.unit().trim());
        entity.setMinLevel(req.minLevel().setScale(3, RoundingMode.HALF_UP));
        alertAndAvailabilityService.syncStatusAlertsAndAvailability(entity, prev, MDC.get("traceId"));
        LocalDate nearest = batchRepo.findNearestExpiryForIngredient(id);
        return toIngredientDto(entity, nearest);
    }

    @Transactional
    public void deleteIngredient(Long id) {
        IngredientEntity entity = findIngredientOrThrow(id);
        if (recipeLineRepo.existsByIngredientId(id) || optionAdjRepo.existsByIngredientId(id)) {
            throw new ApiException(ErrorCode.CONFLICT, "Không thể xoá nguyên liệu đang được dùng trong công thức");
        }
        ingredientRepo.delete(entity);
    }

    @Transactional(readOnly = true)
    public List<StockBatchDto> listBatches(Long ingredientId) {
        findIngredientOrThrow(ingredientId);
        return batchRepo.findAvailableByIngredientId(ingredientId).stream()
                .map(b -> new StockBatchDto(
                        b.getId(),
                        b.getIngredientId(),
                        b.getReceiptId(),
                        b.getQuantityRemaining(),
                        b.getUnitCost(),
                        b.getExpiryDate()
                ))
                .toList();
    }

    // ==================== SUPPLIERS ====================

    @Transactional(readOnly = true)
    public List<SupplierDto> listSuppliers() {
        return supplierRepo.findAllByOrderByNameAsc().stream()
                .map(this::toSupplierDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public SupplierDto getSupplier(Long id) {
        return toSupplierDto(findSupplierOrThrow(id));
    }

    @Transactional
    public SupplierDto createSupplier(SupplierRequest req) {
        Instant now = clock.instant();
        SupplierEntity entity = new SupplierEntity();
        entity.setName(req.name().trim());
        entity.setPhone(trimToNull(req.phone()));
        entity.setEmail(trimToNull(req.email()));
        entity.setNote(trimToNull(req.note()));
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return toSupplierDto(supplierRepo.save(entity));
    }

    @Transactional
    public SupplierDto updateSupplier(Long id, SupplierRequest req) {
        SupplierEntity entity = findSupplierOrThrow(id);
        entity.setName(req.name().trim());
        entity.setPhone(trimToNull(req.phone()));
        entity.setEmail(trimToNull(req.email()));
        entity.setNote(trimToNull(req.note()));
        entity.setUpdatedAt(clock.instant());
        return toSupplierDto(supplierRepo.save(entity));
    }

    // ==================== RECEIPTS ====================

    @Transactional(readOnly = true)
    public List<StockReceiptDto> listReceipts() {
        List<PurchaseReceiptEntity> receipts = receiptRepo.findAllByOrderByReceivedAtDescIdDesc();
        if (receipts.isEmpty()) {
            return List.of();
        }
        Set<Long> supplierIds = receipts.stream().map(PurchaseReceiptEntity::getSupplierId).collect(Collectors.toSet());
        Map<Long, SupplierEntity> supplierMap = supplierRepo.findAllById(supplierIds).stream()
                .collect(Collectors.toMap(SupplierEntity::getId, Function.identity()));

        List<Long> receiptIds = receipts.stream().map(PurchaseReceiptEntity::getId).toList();
        Map<Long, List<PurchaseReceiptLineEntity>> linesByReceipt = receiptLineRepo
                .findByReceiptIdInOrderByIdAsc(receiptIds).stream()
                .collect(Collectors.groupingBy(PurchaseReceiptLineEntity::getReceiptId));

        return receipts.stream()
                .map(r -> toReceiptDto(r, supplierMap.get(r.getSupplierId()), linesByReceipt.getOrDefault(r.getId(), List.of())))
                .toList();
    }

    @Transactional
    public StockReceiptDto createReceipt(CreateReceiptRequest req, AuthContext auth) {
        SupplierEntity supplier = findSupplierOrThrow(req.supplierId());
        Instant now = clock.instant();
        Instant receivedAt = req.receivedAt() != null ? req.receivedAt().toInstant() : now;

        PurchaseReceiptEntity receipt = new PurchaseReceiptEntity();
        receipt.setCode(generateCode("PN", now));
        receipt.setSupplierId(supplier.getId());
        receipt.setReceivedAt(receivedAt);
        receipt.setNote(trimToNull(req.note()));
        receipt.setCreatedBy(auth != null ? auth.userId() : null);
        receipt.setCreatedAt(now);
        receipt.setTotal(0L);
        receipt = receiptRepo.save(receipt);

        long total = 0L;
        List<PurchaseReceiptLineEntity> savedLines = new ArrayList<>();
        String traceId = MDC.get("traceId");

        for (ReceiptLineDto line : req.lines()) {
            IngredientEntity ingredient = findIngredientOrThrow(line.ingredientId());
            IngredientStatus previousStatus = ingredient.getStatus();

            BigDecimal qty = line.quantity().setScale(3, RoundingMode.HALF_UP);
            BigDecimal unitCost = line.unitCost().setScale(2, RoundingMode.HALF_UP);
            long lineCost = qty.multiply(unitCost).setScale(0, RoundingMode.HALF_UP).longValue();
            total += lineCost;

            PurchaseReceiptLineEntity lineEntity = new PurchaseReceiptLineEntity();
            lineEntity.setReceiptId(receipt.getId());
            lineEntity.setIngredientId(ingredient.getId());
            lineEntity.setQuantity(qty);
            lineEntity.setUnitCost(unitCost);
            lineEntity.setExpiryDate(line.expiryDate());
            savedLines.add(receiptLineRepo.save(lineEntity));

            IngredientBatchEntity batch = new IngredientBatchEntity();
            batch.setIngredientId(ingredient.getId());
            batch.setReceiptId(receipt.getId());
            batch.setQuantityRemaining(qty);
            batch.setUnitCost(unitCost);
            batch.setExpiryDate(line.expiryDate());
            batch.setCreatedAt(now);
            batchRepo.save(batch);

            BigDecimal newAvgCost = FefoCalculator.computeWeightedAvgCost(
                    ingredient.getOnHand(), ingredient.getAvgCost(), qty, unitCost
            );
            ingredient.setOnHand(ingredient.getOnHand().add(qty));
            ingredient.setAvgCost(newAvgCost);

            StockMovementEntity movement = new StockMovementEntity();
            movement.setIngredientId(ingredient.getId());
            movement.setType(MovementType.RECEIPT);
            movement.setQuantity(qty);
            movement.setCost(lineCost);
            movement.setNote("Phiếu nhập " + receipt.getCode());
            movement.setCreatedAt(now);
            movementRepo.save(movement);

            alertAndAvailabilityService.syncStatusAlertsAndAvailability(ingredient, previousStatus, traceId);
        }

        receipt.setTotal(total);
        receiptRepo.save(receipt);
        return toReceiptDto(receipt, supplier, savedLines);
    }

    // ==================== STOCKTAKES ====================

    @Transactional(readOnly = true)
    public List<StocktakeDto> listStocktakes() {
        List<StocktakeEntity> list = stocktakeRepo.findAllByOrderByCountedAtDescIdDesc();
        if (list.isEmpty()) {
            return List.of();
        }
        List<Long> ids = list.stream().map(StocktakeEntity::getId).toList();
        List<StocktakeLineEntity> allLines = stocktakeLineRepo.findByStocktakeIdInOrderByIdAsc(ids);
        Set<Long> ingIds = allLines.stream().map(StocktakeLineEntity::getIngredientId).collect(Collectors.toSet());
        Map<Long, IngredientEntity> ingMap = ingredientRepo.findAllById(ingIds).stream()
                .collect(Collectors.toMap(IngredientEntity::getId, Function.identity()));
        Map<Long, List<StocktakeLineEntity>> linesBySt = allLines.stream()
                .collect(Collectors.groupingBy(StocktakeLineEntity::getStocktakeId));

        return list.stream()
                .map(st -> toStocktakeDto(st, linesBySt.getOrDefault(st.getId(), List.of()), ingMap))
                .toList();
    }

    @Transactional
    public StocktakeDto createStocktake(CreateStocktakeRequest req, AuthContext auth) {
        Instant now = clock.instant();
        Instant countedAt = req.countedAt() != null ? req.countedAt().toInstant() : now;

        StocktakeEntity st = new StocktakeEntity();
        st.setCode(generateCode("KK", now));
        st.setCountedAt(countedAt);
        st.setStatus(StocktakeStatus.DRAFT);
        st.setNote(trimToNull(req.note()));
        st.setCreatedBy(auth != null ? auth.userId() : null);
        st.setCreatedAt(now);
        st = stocktakeRepo.save(st);

        List<StocktakeLineEntity> savedLines = new ArrayList<>();
        Map<Long, IngredientEntity> ingMap = new HashMap<>();
        for (StocktakeLineInput input : req.lines()) {
            IngredientEntity ing = findIngredientOrThrow(input.ingredientId());
            ingMap.put(ing.getId(), ing);

            BigDecimal sysQty = ing.getOnHand().setScale(3, RoundingMode.HALF_UP);
            BigDecimal cntQty = input.countedQty().setScale(3, RoundingMode.HALF_UP);
            BigDecimal variance = cntQty.subtract(sysQty).setScale(3, RoundingMode.HALF_UP);
            long varianceValue = variance.multiply(ing.getAvgCost()).setScale(0, RoundingMode.HALF_UP).longValue();

            StocktakeLineEntity line = new StocktakeLineEntity();
            line.setStocktakeId(st.getId());
            line.setIngredientId(ing.getId());
            line.setSystemQty(sysQty);
            line.setCountedQty(cntQty);
            line.setVariance(variance);
            line.setVarianceValue(varianceValue);
            savedLines.add(stocktakeLineRepo.save(line));
        }

        return toStocktakeDto(st, savedLines, ingMap);
    }

    @Transactional
    public StocktakeDto confirmStocktake(Long id, AuthContext auth) {
        StocktakeEntity st = stocktakeRepo.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy phiếu kiểm kho #" + id));
        if (st.getStatus() != StocktakeStatus.DRAFT) {
            throw new ApiException(ErrorCode.CONFLICT, "Phiếu kiểm kho đã được xác nhận");
        }

        Instant now = clock.instant();
        String traceId = MDC.get("traceId");
        List<StocktakeLineEntity> lines = stocktakeLineRepo.findByStocktakeIdOrderByIdAsc(st.getId());
        Map<Long, IngredientEntity> ingMap = new HashMap<>();
        Map<String, Object> beforeState = Map.of("status", st.getStatus().name());

        for (StocktakeLineEntity line : lines) {
            IngredientEntity ing = findIngredientOrThrow(line.getIngredientId());
            ingMap.put(ing.getId(), ing);
            IngredientStatus previousStatus = ing.getStatus();

            BigDecimal currentSys = ing.getOnHand().setScale(3, RoundingMode.HALF_UP);
            BigDecimal counted = line.getCountedQty().setScale(3, RoundingMode.HALF_UP);
            BigDecimal variance = counted.subtract(currentSys).setScale(3, RoundingMode.HALF_UP);
            long varianceValue = variance.multiply(ing.getAvgCost()).setScale(0, RoundingMode.HALF_UP).longValue();

            line.setSystemQty(currentSys);
            line.setVariance(variance);
            line.setVarianceValue(varianceValue);
            stocktakeLineRepo.save(line);

            int cmp = variance.compareTo(BigDecimal.ZERO);
            if (cmp < 0) {
                BigDecimal shortage = variance.abs();
                List<IngredientBatchEntity> batches = batchRepo.findAvailableByIngredientIdForUpdate(ing.getId());
                Map<Long, IngredientBatchEntity> batchById = batches.stream()
                        .collect(Collectors.toMap(IngredientBatchEntity::getId, Function.identity()));
                List<BatchSlice> slices = batches.stream()
                        .map(b -> new BatchSlice(b.getId(), b.getQuantityRemaining(), b.getUnitCost(), b.getExpiryDate()))
                        .toList();
                FefoResult fefo = FefoCalculator.deduct(slices, shortage, ing.getAvgCost());
                for (BatchDeduction d : fefo.deductions()) {
                    IngredientBatchEntity b = batchById.get(d.batchId());
                    if (b != null) {
                        b.setQuantityRemaining(d.remaining());
                        batchRepo.save(b);
                    }
                }
            } else if (cmp > 0) {
                IngredientBatchEntity adjustBatch = new IngredientBatchEntity();
                adjustBatch.setIngredientId(ing.getId());
                adjustBatch.setReceiptId(null);
                adjustBatch.setQuantityRemaining(variance);
                adjustBatch.setUnitCost(ing.getAvgCost());
                adjustBatch.setExpiryDate(null);
                adjustBatch.setCreatedAt(now);
                batchRepo.save(adjustBatch);
            }

            if (cmp != 0) {
                ing.setOnHand(counted);
                StockMovementEntity movement = new StockMovementEntity();
                movement.setIngredientId(ing.getId());
                movement.setType(MovementType.ADJUST);
                movement.setQuantity(variance);
                movement.setCost(Math.abs(varianceValue));
                movement.setNote("Kiểm kho " + st.getCode());
                movement.setCreatedAt(now);
                movementRepo.save(movement);

                alertAndAvailabilityService.syncStatusAlertsAndAvailability(ing, previousStatus, traceId);
            }
        }

        st.setStatus(StocktakeStatus.CONFIRMED);
        st.setConfirmedBy(auth != null ? auth.userId() : null);
        st.setConfirmedAt(now);
        stocktakeRepo.save(st);

        EventPayloads.AuditEventPayload auditPayload = new EventPayloads.AuditEventPayload(
                auth != null && auth.userId() != null ? auth.userId() : 0L,
                auth != null && auth.userId() != null ? "user#" + auth.userId() : "system",
                auth != null && auth.role() != null ? auth.role() : "SYSTEM",
                "STOCKTAKE_CONFIRM",
                "STOCKTAKE",
                String.valueOf(st.getId()),
                beforeState,
                Map.of("status", StocktakeStatus.CONFIRMED.name(), "code", st.getCode(), "lineCount", lines.size()),
                st.getNote(),
                traceId == null ? "" : traceId,
                OffsetDateTime.ofInstant(now, TimeUtil.VN_ZONE)
        );
        outboxPublisher.enqueue(
                Topics.AUDIT_EVENTS,
                String.valueOf(st.getId()),
                EventPayloads.AUDIT_RECORDED,
                auditPayload,
                traceId
        );

        return toStocktakeDto(st, lines, ingMap);
    }

    // ==================== WASTE ====================

    @Transactional
    public StockMovementDto recordWaste(CreateWasteRequest req) {
        IngredientEntity ing = findIngredientOrThrow(req.ingredientId());
        IngredientStatus previousStatus = ing.getStatus();
        BigDecimal qty = req.quantity().setScale(3, RoundingMode.HALF_UP);

        List<IngredientBatchEntity> batches = batchRepo.findAvailableByIngredientIdForUpdate(ing.getId());
        Map<Long, IngredientBatchEntity> batchById = batches.stream()
                .collect(Collectors.toMap(IngredientBatchEntity::getId, Function.identity()));
        List<BatchSlice> slices = batches.stream()
                .map(b -> new BatchSlice(b.getId(), b.getQuantityRemaining(), b.getUnitCost(), b.getExpiryDate()))
                .toList();

        // Throws 409 INSUFFICIENT_STOCK if qty > onHand
        FefoResult fefo = FefoCalculator.deductStrict(slices, qty, ing.getOnHand(), ing.getAvgCost());
        for (BatchDeduction d : fefo.deductions()) {
            IngredientBatchEntity b = batchById.get(d.batchId());
            if (b != null) {
                b.setQuantityRemaining(d.remaining());
                batchRepo.save(b);
            }
        }

        Instant now = clock.instant();
        ing.setOnHand(ing.getOnHand().subtract(qty));

        String noteText = req.reason().name() + (req.note() != null && !req.note().isBlank() ? ": " + req.note().trim() : "");
        StockMovementEntity movement = new StockMovementEntity();
        movement.setIngredientId(ing.getId());
        movement.setType(MovementType.WASTE);
        movement.setQuantity(qty);
        movement.setCost(fefo.roundedTotalCost());
        movement.setNote(noteText);
        movement.setCreatedAt(now);
        StockMovementEntity saved = movementRepo.save(movement);

        alertAndAvailabilityService.syncStatusAlertsAndAvailability(ing, previousStatus, MDC.get("traceId"));
        return toMovementDto(saved);
    }

    // ==================== RECIPES ====================

    @Transactional(readOnly = true)
    public RecipeDto getRecipe(Long productId) {
        Optional<RecipeEntity> recipeOpt = recipeRepo.findByProductId(productId);
        if (recipeOpt.isEmpty()) {
            return new RecipeDto(productId, List.of(), List.of(), 0L);
        }
        RecipeEntity recipe = recipeOpt.get();
        List<RecipeLineEntity> lines = recipeLineRepo.findByRecipeIdOrderByIdAsc(recipe.getId());
        List<OptionAdjustmentEntity> adjs = optionAdjRepo.findByRecipeIdOrderByIdAsc(recipe.getId());
        return buildRecipeDto(productId, lines, adjs);
    }

    @Transactional
    public RecipeDto upsertRecipe(Long productId, UpdateRecipeRequest req) {
        Instant now = clock.instant();
        RecipeEntity recipe = recipeRepo.findByProductId(productId).orElseGet(() -> {
            RecipeEntity r = new RecipeEntity();
            r.setProductId(productId);
            r.setUpdatedAt(now);
            return recipeRepo.save(r);
        });
        recipe.setUpdatedAt(now);
        recipeRepo.save(recipe);

        // Validate all referenced ingredients exist
        Set<Long> referencedIds = new HashSet<>();
        for (RecipeLineDto l : req.lines()) {
            referencedIds.add(l.ingredientId());
        }
        List<RecipeAdjustmentDto> adjInputs = req.optionAdjustments() == null ? List.of() : req.optionAdjustments();
        for (RecipeAdjustmentDto a : adjInputs) {
            referencedIds.add(a.ingredientId());
        }
        for (Long ingId : referencedIds) {
            findIngredientOrThrow(ingId);
        }

        recipeLineRepo.deleteByRecipeId(recipe.getId());
        optionAdjRepo.deleteByRecipeId(recipe.getId());
        recipeLineRepo.flush();
        optionAdjRepo.flush();

        List<RecipeLineEntity> savedLines = new ArrayList<>();
        for (RecipeLineDto l : req.lines()) {
            RecipeLineEntity entity = new RecipeLineEntity();
            entity.setRecipeId(recipe.getId());
            entity.setIngredientId(l.ingredientId());
            entity.setQuantity(l.quantity().setScale(3, RoundingMode.HALF_UP));
            savedLines.add(recipeLineRepo.save(entity));
        }

        List<OptionAdjustmentEntity> savedAdjs = new ArrayList<>();
        for (RecipeAdjustmentDto a : adjInputs) {
            OptionAdjustmentEntity entity = new OptionAdjustmentEntity();
            entity.setRecipeId(recipe.getId());
            entity.setOptionId(a.optionId());
            entity.setIngredientId(a.ingredientId());
            entity.setDeltaQuantity(a.deltaQuantity().setScale(3, RoundingMode.HALF_UP));
            savedAdjs.add(optionAdjRepo.save(entity));
        }

        return buildRecipeDto(productId, savedLines, savedAdjs);
    }

    // ==================== MOVEMENTS ====================

    @Transactional(readOnly = true)
    public PageResponse<StockMovementDto> listMovements(Long ingredientId,
                                                        MovementType type,
                                                        LocalDate from,
                                                        LocalDate to,
                                                        int page,
                                                        int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(200, Math.max(1, size));
        Instant fromTime = from != null ? from.atStartOfDay(TimeUtil.VN_ZONE).toInstant() : null;
        Instant toTime = to != null ? to.plusDays(1).atStartOfDay(TimeUtil.VN_ZONE).toInstant() : null;

        Page<StockMovementEntity> result = movementRepo.search(
                ingredientId, type, fromTime, toTime, PageRequest.of(safePage, safeSize)
        );
        List<StockMovementDto> content = result.getContent().stream()
                .map(this::toMovementDto)
                .toList();
        return PageResponse.of(content, safePage, safeSize, result.getTotalElements());
    }

    // ==================== ALERTS ====================

    @Transactional(readOnly = true)
    public List<InventoryAlertDto> listAlerts(Boolean acknowledged) {
        List<StockAlertEntity> alerts = acknowledged != null
                ? alertRepo.findByAcknowledgedOrderByCreatedAtDescIdDesc(acknowledged)
                : alertRepo.findAllByOrderByCreatedAtDescIdDesc();
        if (alerts.isEmpty()) {
            return List.of();
        }
        Set<Long> ingIds = alerts.stream().map(StockAlertEntity::getIngredientId).collect(Collectors.toSet());
        Map<Long, IngredientEntity> ingMap = ingredientRepo.findAllById(ingIds).stream()
                .collect(Collectors.toMap(IngredientEntity::getId, Function.identity()));

        return alerts.stream()
                .map(a -> toAlertDto(a, ingMap.get(a.getIngredientId())))
                .toList();
    }

    @Transactional
    public InventoryAlertDto acknowledgeAlert(Long id, AuthContext auth) {
        StockAlertEntity alert = alertRepo.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy cảnh báo kho #" + id));
        if (!alert.isAcknowledged()) {
            alert.setAcknowledged(true);
            alert.setAcknowledgedAt(clock.instant());
            alert.setAcknowledgedBy(auth != null ? auth.userId() : null);
            alertRepo.save(alert);
        }
        IngredientEntity ing = ingredientRepo.findById(alert.getIngredientId()).orElse(null);
        return toAlertDto(alert, ing);
    }

    // ==================== VARIANCE REPORT (H8.2) ====================

    @Transactional(readOnly = true)
    public List<VarianceRowDto> getVarianceReport(LocalDate from, LocalDate to) {
        Instant fromTime = from != null ? from.atStartOfDay(TimeUtil.VN_ZONE).toInstant() : null;
        Instant toTime = to != null ? to.plusDays(1).atStartOfDay(TimeUtil.VN_ZONE).toInstant() : null;

        List<StockMovementEntity> movements = movementRepo.findByPeriod(fromTime, toTime);
        Map<Long, BigDecimal> consumedByIng = new HashMap<>();
        Map<Long, BigDecimal> wastedByIng = new HashMap<>();
        Map<Long, BigDecimal> negAdjustByIng = new HashMap<>();

        for (StockMovementEntity m : movements) {
            if (m.getType() == MovementType.CONSUME) {
                consumedByIng.merge(m.getIngredientId(), m.getQuantity().abs(), BigDecimal::add);
            } else if (m.getType() == MovementType.WASTE) {
                wastedByIng.merge(m.getIngredientId(), m.getQuantity().abs(), BigDecimal::add);
            } else if (m.getType() == MovementType.ADJUST && m.getQuantity().compareTo(BigDecimal.ZERO) < 0) {
                negAdjustByIng.merge(m.getIngredientId(), m.getQuantity().abs(), BigDecimal::add);
            }
        }

        List<IngredientEntity> ingredients = ingredientRepo.findAllByOrderByNameAsc();
        List<VarianceRowDto> rows = new ArrayList<>();
        for (IngredientEntity ing : ingredients) {
            BigDecimal consumed = consumedByIng.getOrDefault(ing.getId(), BigDecimal.ZERO);
            BigDecimal wasted = wastedByIng.getOrDefault(ing.getId(), BigDecimal.ZERO);
            BigDecimal negAdj = negAdjustByIng.getOrDefault(ing.getId(), BigDecimal.ZERO);
            if (consumed.compareTo(BigDecimal.ZERO) == 0
                    && wasted.compareTo(BigDecimal.ZERO) == 0
                    && negAdj.compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }
            VarianceResult v = FefoCalculator.computeVariance(consumed, wasted, negAdj, ing.getAvgCost());
            rows.add(new VarianceRowDto(
                    ing.getId(),
                    ing.getName(),
                    v.theoretical(),
                    v.actual(),
                    v.variance(),
                    v.varianceValue()
            ));
        }
        return rows;
    }

    // ==================== HELPERS ====================

    private IngredientEntity findIngredientOrThrow(Long id) {
        return ingredientRepo.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy nguyên liệu #" + id));
    }

    private SupplierEntity findSupplierOrThrow(Long id) {
        return supplierRepo.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy nhà cung cấp #" + id));
    }

    private IngredientDto toIngredientDto(IngredientEntity e, LocalDate nearestExpiry) {
        return new IngredientDto(
                e.getId(),
                e.getName(),
                e.getUnit(),
                e.getOnHand(),
                e.getMinLevel(),
                e.getAvgCost(),
                e.getStatus(),
                nearestExpiry
        );
    }

    private SupplierDto toSupplierDto(SupplierEntity e) {
        return new SupplierDto(e.getId(), e.getName(), e.getPhone(), e.getEmail(), e.getNote());
    }

    private StockReceiptDto toReceiptDto(PurchaseReceiptEntity r,
                                         SupplierEntity supplier,
                                         List<PurchaseReceiptLineEntity> lines) {
        List<ReceiptLineDto> lineDtos = lines.stream()
                .map(l -> new ReceiptLineDto(l.getIngredientId(), l.getQuantity(), l.getUnitCost(), l.getExpiryDate()))
                .toList();
        return new StockReceiptDto(
                r.getId(),
                r.getCode(),
                r.getSupplierId(),
                supplier != null ? supplier.getName() : "",
                OffsetDateTime.ofInstant(r.getReceivedAt(), TimeUtil.VN_ZONE),
                lineDtos,
                r.getTotal(),
                r.getNote()
        );
    }

    private StocktakeDto toStocktakeDto(StocktakeEntity st,
                                        List<StocktakeLineEntity> lines,
                                        Map<Long, IngredientEntity> ingMap) {
        List<StocktakeLineDto> lineDtos = lines.stream()
                .map(l -> {
                    IngredientEntity ing = ingMap.get(l.getIngredientId());
                    return new StocktakeLineDto(
                            l.getIngredientId(),
                            ing != null ? ing.getName() : "",
                            l.getSystemQty(),
                            l.getCountedQty(),
                            l.getVariance(),
                            l.getVarianceValue()
                    );
                })
                .toList();
        return new StocktakeDto(
                st.getId(),
                st.getCode(),
                OffsetDateTime.ofInstant(st.getCountedAt(), TimeUtil.VN_ZONE),
                st.getStatus(),
                lineDtos,
                st.getNote()
        );
    }

    private RecipeDto buildRecipeDto(Long productId,
                                     List<RecipeLineEntity> lines,
                                     List<OptionAdjustmentEntity> adjs) {
        Set<Long> ingIds = lines.stream().map(RecipeLineEntity::getIngredientId).collect(Collectors.toSet());
        Map<Long, IngredientEntity> ingMap = ingredientRepo.findAllById(ingIds).stream()
                .collect(Collectors.toMap(IngredientEntity::getId, Function.identity()));

        BigDecimal cost = BigDecimal.ZERO;
        List<RecipeLineDto> lineDtos = new ArrayList<>();
        for (RecipeLineEntity l : lines) {
            lineDtos.add(new RecipeLineDto(l.getIngredientId(), l.getQuantity()));
            IngredientEntity ing = ingMap.get(l.getIngredientId());
            if (ing != null) {
                cost = cost.add(l.getQuantity().multiply(ing.getAvgCost()));
            }
        }
        List<RecipeAdjustmentDto> adjDtos = adjs.stream()
                .map(a -> new RecipeAdjustmentDto(a.getOptionId(), a.getIngredientId(), a.getDeltaQuantity()))
                .toList();
        return new RecipeDto(productId, lineDtos, adjDtos, cost.setScale(0, RoundingMode.HALF_UP).longValue());
    }

    private StockMovementDto toMovementDto(StockMovementEntity m) {
        return new StockMovementDto(
                m.getId(),
                m.getIngredientId(),
                m.getType(),
                m.getQuantity(),
                m.getCost(),
                m.getOrderId(),
                OffsetDateTime.ofInstant(m.getCreatedAt(), TimeUtil.VN_ZONE),
                m.getNote()
        );
    }

    private InventoryAlertDto toAlertDto(StockAlertEntity a, IngredientEntity ing) {
        return new InventoryAlertDto(
                a.getId(),
                a.getType(),
                a.getIngredientId(),
                ing != null ? ing.getName() : "",
                a.getMessage(),
                a.isAcknowledged(),
                OffsetDateTime.ofInstant(a.getCreatedAt(), TimeUtil.VN_ZONE)
        );
    }

    private String generateCode(String prefix, Instant now) {
        String datePart = LocalDate.ofInstant(now, TimeUtil.VN_ZONE).format(CODE_DATE_FMT);
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
        return prefix + "-" + datePart + "-" + suffix;
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
