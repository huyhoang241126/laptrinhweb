package com.example.cafe.inventory;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.events.EventPayloads;
import com.example.cafe.inventory.client.OrderClient;
import com.example.cafe.inventory.domain.FefoCalculator;
import com.example.cafe.inventory.domain.FefoCalculator.BatchSlice;
import com.example.cafe.inventory.domain.FefoCalculator.FefoResult;
import com.example.cafe.inventory.domain.FefoCalculator.OptionAdjustmentSpec;
import com.example.cafe.inventory.domain.FefoCalculator.RecipeLineSpec;
import com.example.cafe.inventory.dto.InventoryDtos.*;
import com.example.cafe.inventory.entity.IngredientBatchEntity;
import com.example.cafe.inventory.entity.IngredientEntity;
import com.example.cafe.inventory.entity.OutboxEventEntity;
import com.example.cafe.inventory.repository.*;
import com.example.cafe.inventory.service.InventoryConsumptionService;
import com.example.cafe.inventory.service.InventoryService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * U9: Kiểm thử trừ kho FEFO, option_adjustment âm/dương, INSUFFICIENT_STOCK,
 * chống trừ kho 2 lần theo consumed_order, và kích hoạt/mở lại AVAILABILITY_CHANGE.
 */
@SpringBootTest
@ActiveProfiles("test")
class InventoryFefoTest {

    @Autowired private InventoryService inventoryService;
    @Autowired private InventoryConsumptionService consumptionService;
    @Autowired private IngredientRepository ingredientRepo;
    @Autowired private IngredientBatchRepository batchRepo;
    @Autowired private SupplierRepository supplierRepo;
    @Autowired private PurchaseReceiptRepository receiptRepo;
    @Autowired private PurchaseReceiptLineRepository receiptLineRepo;
    @Autowired private RecipeRepository recipeRepo;
    @Autowired private RecipeLineRepository recipeLineRepo;
    @Autowired private OptionAdjustmentRepository optionAdjRepo;
    @Autowired private StockMovementRepository movementRepo;
    @Autowired private StocktakeRepository stocktakeRepo;
    @Autowired private StocktakeLineRepository stocktakeLineRepo;
    @Autowired private StockAlertRepository alertRepo;
    @Autowired private ConsumedOrderRepository consumedOrderRepo;
    @Autowired private OutboxEventRepository outboxRepo;
    @Autowired private ProcessedEventRepository processedEventRepo;
    @Autowired private ObjectMapper objectMapper;

    @MockBean private OrderClient orderClient;

    @BeforeEach
    void cleanDb() {
        outboxRepo.deleteAll();
        processedEventRepo.deleteAll();
        consumedOrderRepo.deleteAll();
        alertRepo.deleteAll();
        stocktakeLineRepo.deleteAll();
        stocktakeRepo.deleteAll();
        movementRepo.deleteAll();
        optionAdjRepo.deleteAll();
        recipeLineRepo.deleteAll();
        recipeRepo.deleteAll();
        batchRepo.deleteAll();
        receiptLineRepo.deleteAll();
        receiptRepo.deleteAll();
        supplierRepo.deleteAll();
        ingredientRepo.deleteAll();
    }

    @Test
    void fefoDeductsEarliestExpiryFirstAndNullExpiryLast() {
        List<BatchSlice> batches = List.of(
                new BatchSlice(3L, bd("100"), bd("300"), null),
                new BatchSlice(2L, bd("50"), bd("260"), LocalDate.of(2026, 6, 15)),
                new BatchSlice(1L, bd("40"), bd("240"), LocalDate.of(2026, 5, 1))
        );

        FefoResult result = FefoCalculator.deduct(batches, bd("110"), bd("250"));

        assertThat(result.deductions()).hasSize(3);
        assertThat(result.deductions().get(0).batchId()).isEqualTo(1L);
        assertThat(result.deductions().get(0).deducted()).isEqualByComparingTo("40");
        assertThat(result.deductions().get(0).remaining()).isEqualByComparingTo("0");

        assertThat(result.deductions().get(1).batchId()).isEqualTo(2L);
        assertThat(result.deductions().get(1).deducted()).isEqualByComparingTo("50");
        assertThat(result.deductions().get(1).remaining()).isEqualByComparingTo("0");

        assertThat(result.deductions().get(2).batchId()).isEqualTo(3L);
        assertThat(result.deductions().get(2).deducted()).isEqualByComparingTo("20");
        assertThat(result.deductions().get(2).remaining()).isEqualByComparingTo("80");

        assertThat(result.shortfall()).isEqualByComparingTo("0");
        // 40*240 + 50*260 + 20*300 = 9600 + 13000 + 6000 = 28600
        assertThat(result.roundedTotalCost()).isEqualTo(28600L);
    }

    @Test
    void optionAdjustmentsApplyPositiveAndNegativeDeltasAndClampAtZero() {
        List<RecipeLineSpec> lines = List.of(
                new RecipeLineSpec(1L, bd("25")),  // Robusta
                new RecipeLineSpec(3L, bd("30")),  // Sữa đặc
                new RecipeLineSpec(7L, bd("10"))   // Đường
        );
        List<OptionAdjustmentSpec> adjustments = List.of(
                new OptionAdjustmentSpec(2L, 1L, bd("10")),   // Size L: +10g Robusta
                new OptionAdjustmentSpec(3L, 7L, bd("-15")),  // 0% đường: -15g -> clamped to 0
                new OptionAdjustmentSpec(12L, 3L, bd("-30")), // Đổi sữa yến mạch: -30ml sữa đặc
                new OptionAdjustmentSpec(12L, 5L, bd("60"))   // Đổi sữa yến mạch: +60ml sữa yến mạch
        );

        Map<Long, BigDecimal> needs = FefoCalculator.calculateIngredientNeeds(
                lines, adjustments, List.of(2L, 3L, 12L), 2
        );

        assertThat(needs).containsOnlyKeys(1L, 5L);
        assertThat(needs.get(1L)).isEqualByComparingTo("70.000");  // (25 + 10) * 2
        assertThat(needs.get(5L)).isEqualByComparingTo("120.000"); // 60 * 2
    }

    @Test
    void wasteExceedingOnHandThrowsInsufficientStock409() {
        IngredientDto ing = inventoryService.createIngredient(
                new CreateIngredientRequest("Sữa tươi", "ml", bd("500"), bd("35"))
        );
        SupplierDto sup = inventoryService.createSupplier(
                new SupplierRequest("NCC A", "0901", null, null)
        );
        inventoryService.createReceipt(new CreateReceiptRequest(
                sup.id(), null,
                List.of(new ReceiptLineDto(ing.id(), bd("200"), bd("35"), LocalDate.of(2026, 6, 1))),
                null
        ), null);

        assertThatThrownBy(() -> inventoryService.recordWaste(
                new CreateWasteRequest(ing.id(), bd("250"), WasteReason.EXPIRED, "Hết hạn")
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getCode()).isEqualTo(ErrorCode.INSUFFICIENT_STOCK);
                    assertThat(api.getStatus()).isEqualTo(409);
                });
    }

    @Test
    void consumeForOrderIsIdempotentAndEmitsAvailabilityChangeWhenOutAndReopensOnReceipt() throws Exception {
        // Setup 1 ingredient (Robusta) with 40g across 2 batches (expiring soon vs later)
        IngredientDto coffee = inventoryService.createIngredient(
                new CreateIngredientRequest("Cà phê Robusta", "g", bd("30"), bd("250"))
        );
        SupplierDto sup = inventoryService.createSupplier(
                new SupplierRequest("NCC Cà phê", "0902", null, null)
        );
        inventoryService.createReceipt(new CreateReceiptRequest(
                sup.id(), null,
                List.of(
                        new ReceiptLineDto(coffee.id(), bd("20"), bd("200"), LocalDate.of(2026, 5, 10)),
                        new ReceiptLineDto(coffee.id(), bd("20"), bd("300"), LocalDate.of(2026, 7, 10))
                ),
                "Nhập đầu kỳ"
        ), null);

        // Recipe for product #1: 25g Robusta, option #2 (Size L): +10g
        inventoryService.upsertRecipe(1L, new UpdateRecipeRequest(
                List.of(new RecipeLineDto(coffee.id(), bd("25"))),
                List.of(new RecipeAdjustmentDto(2L, coffee.id(), bd("10")))
        ));
        outboxRepo.deleteAll(); // clear initial receipt events

        // Order #101: 2 cups of product #1 Size L -> needs (25 + 10) * 2 = 70g (> 40g onHand -> allows negative -30g)
        OrderClient.OrderDto orderDto = new OrderClient.OrderDto(
                101L, "ORD-101", "PREPARING",
                List.of(new OrderClient.OrderItemDto(
                        1L, 1L, "Cà phê sữa", 2, 35000L, 70000L,
                        List.of(new OrderClient.ChosenOptionDto(1L, "Size", 2L, "L", 6000L))
                ))
        );
        when(orderClient.getOrder(101L)).thenReturn(orderDto);

        boolean firstRun = consumptionService.consumeForOrder(101L, "trace-1");
        boolean secondRun = consumptionService.consumeForOrder(101L, "trace-1");

        assertThat(firstRun).isTrue();
        assertThat(secondRun).isFalse();
        verify(orderClient, times(1)).getOrder(101L);

        // On-hand should be 40 - 70 = -30, status = OUT
        IngredientEntity updated = ingredientRepo.findById(coffee.id()).orElseThrow();
        assertThat(updated.getOnHand()).isEqualByComparingTo("-30.000");
        assertThat(updated.getStatus()).isEqualTo(IngredientStatus.OUT);

        // All batches depleted to 0
        List<IngredientBatchEntity> batches = batchRepo.findAvailableByIngredientId(coffee.id());
        assertThat(batches).isEmpty();

        // Outbox should contain CONSUMED, STOCK_ALERT (OUT_OF_STOCK), AVAILABILITY_CHANGE (available=false)
        List<OutboxEventEntity> events = outboxRepo.findAll();
        assertThat(events).extracting(OutboxEventEntity::getEventType)
                .contains(EventPayloads.CONSUMED, EventPayloads.STOCK_ALERT, EventPayloads.AVAILABILITY_CHANGE);

        OutboxEventEntity availDown = events.stream()
                .filter(e -> EventPayloads.AVAILABILITY_CHANGE.equals(e.getEventType()))
                .findFirst().orElseThrow();
        JsonNode downPayload = parseEnvelope(availDown.getPayloadJson()).get("payload");
        assertThat(downPayload.get("available").asBoolean()).isFalse();
        assertThat(downPayload.get("productIds").get(0).asLong()).isEqualTo(1L);
        assertThat(downPayload.get("optionIds").get(0).asLong()).isEqualTo(2L);

        // Now restock 100g -> onHand becomes 70g (> 0, > minLevel 30g -> OK), should emit AVAILABILITY_CHANGE (available=true)
        outboxRepo.deleteAll();
        inventoryService.createReceipt(new CreateReceiptRequest(
                sup.id(), null,
                List.of(new ReceiptLineDto(coffee.id(), bd("100"), bd("260"), LocalDate.of(2026, 9, 1))),
                "Nhập bổ sung"
        ), null);

        IngredientEntity restocked = ingredientRepo.findById(coffee.id()).orElseThrow();
        assertThat(restocked.getOnHand()).isEqualByComparingTo("70.000");
        assertThat(restocked.getStatus()).isEqualTo(IngredientStatus.OK);

        OutboxEventEntity availUp = outboxRepo.findAll().stream()
                .filter(e -> EventPayloads.AVAILABILITY_CHANGE.equals(e.getEventType()))
                .findFirst().orElseThrow();
        JsonNode upPayload = parseEnvelope(availUp.getPayloadJson()).get("payload");
        assertThat(upPayload.get("available").asBoolean()).isTrue();
        assertThat(upPayload.get("productIds").get(0).asLong()).isEqualTo(1L);
        assertThat(upPayload.get("optionIds").get(0).asLong()).isEqualTo(2L);
    }

    private JsonNode parseEnvelope(String raw) throws Exception {
        JsonNode node = objectMapper.readTree(raw);
        return node.isTextual() ? objectMapper.readTree(node.asText()) : node;
    }

    private static BigDecimal bd(String val) {
        return new BigDecimal(val);
    }
}
