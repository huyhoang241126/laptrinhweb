package com.example.cafe.inventory;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.web.AuthContext;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.inventory.client.OrderClient;
import com.example.cafe.inventory.dto.InventoryDtos.*;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Kiểm thử các nghiệp vụ quản lý kho: CRUD nguyên liệu/nhà cung cấp,
 * phiếu nhập cập nhật avgCost, kiểm kho DRAFT -> CONFIRMED tạo ADJUST + audit,
 * và báo cáo hao hụt H8.2.
 */
@SpringBootTest
@ActiveProfiles("test")
class InventoryServiceTest {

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

    private final AuthContext managerAuth = new AuthContext(
            10L, "MANAGER", Set.of("INVENTORY_MANAGE"), 1L, null, null
    );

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
    void ingredientAndSupplierCrudAndDeleteConflictWhenUsedInRecipe() {
        SupplierDto sup = inventoryService.createSupplier(
                new SupplierRequest("NCC Trà", "0909111222", "tra@ncc.vn", "Giao sáng")
        );
        SupplierDto updatedSup = inventoryService.updateSupplier(
                sup.id(), new SupplierRequest("NCC Trà Mới", "0909333444", "new@ncc.vn", null)
        );
        assertThat(updatedSup.name()).isEqualTo("NCC Trà Mới");
        assertThat(inventoryService.listSuppliers()).hasSize(1);

        IngredientDto tea = inventoryService.createIngredient(
                new CreateIngredientRequest("Trà ô long", "g", bd("100"), bd("300"))
        );
        IngredientDto milk = inventoryService.createIngredient(
                new CreateIngredientRequest("Sữa đặc", "ml", bd("200"), bd("60"))
        );

        // Update ingredient
        IngredientDto renamed = inventoryService.updateIngredient(
                tea.id(), new UpdateIngredientRequest("Trà ô long đặc biệt", "g", bd("150"))
        );
        assertThat(renamed.name()).isEqualTo("Trà ô long đặc biệt");
        assertThat(renamed.minLevel()).isEqualByComparingTo("150.000");

        // Attach tea to recipe #8 -> delete must return 409 CONFLICT
        RecipeDto recipe = inventoryService.upsertRecipe(8L, new UpdateRecipeRequest(
                List.of(new RecipeLineDto(tea.id(), bd("10"))),
                List.of()
        ));
        assertThat(recipe.costPerUnit()).isEqualTo(3000L);

        assertThatThrownBy(() -> inventoryService.deleteIngredient(tea.id()))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo(ErrorCode.CONFLICT));

        // Unused ingredient can be deleted
        inventoryService.deleteIngredient(milk.id());
        assertThat(inventoryService.listIngredients(null, null)).hasSize(1);
    }

    @Test
    void receiptUpdatesWeightedAvgCostAndNearestExpiry() {
        SupplierDto sup = inventoryService.createSupplier(new SupplierRequest("NCC B", null, null, null));
        IngredientDto ing = inventoryService.createIngredient(
                new CreateIngredientRequest("Bột matcha", "g", bd("50"), bd("1000"))
        );

        // Batch 1: 100g @ 1000 VND/g
        StockReceiptDto r1 = inventoryService.createReceipt(new CreateReceiptRequest(
                sup.id(), null,
                List.of(new ReceiptLineDto(ing.id(), bd("100"), bd("1000"), LocalDate.of(2026, 8, 1))),
                "Lô 1"
        ), managerAuth);
        assertThat(r1.total()).isEqualTo(100000L);

        // Batch 2: 100g @ 1400 VND/g -> weighted avgCost = (100*1000 + 100*1400)/200 = 1200
        StockReceiptDto r2 = inventoryService.createReceipt(new CreateReceiptRequest(
                sup.id(), null,
                List.of(new ReceiptLineDto(ing.id(), bd("100"), bd("1400"), LocalDate.of(2026, 6, 15))),
                "Lô 2"
        ), managerAuth);
        assertThat(r2.total()).isEqualTo(140000L);

        IngredientDto after = inventoryService.getIngredient(ing.id());
        assertThat(after.onHand()).isEqualByComparingTo("200.000");
        assertThat(after.avgCost()).isEqualByComparingTo("1200.00");
        assertThat(after.status()).isEqualTo(IngredientStatus.OK);
        assertThat(after.nearestExpiry()).isEqualTo(LocalDate.of(2026, 6, 15));
    }

    @Test
    void stocktakeDraftToConfirmedCreatesAdjustMovementAndAuditEvent() throws Exception {
        SupplierDto sup = inventoryService.createSupplier(new SupplierRequest("NCC C", null, null, null));
        IngredientDto sugar = inventoryService.createIngredient(
                new CreateIngredientRequest("Đường cát", "g", bd("100"), bd("20"))
        );
        inventoryService.createReceipt(new CreateReceiptRequest(
                sup.id(), null,
                List.of(new ReceiptLineDto(sugar.id(), bd("500"), bd("20"), null)),
                null
        ), managerAuth);
        outboxRepo.deleteAll();

        // Create DRAFT stocktake counting 460g (shortage -40g -> varianceValue = -800)
        StocktakeDto draft = inventoryService.createStocktake(new CreateStocktakeRequest(
                null,
                List.of(new StocktakeLineInput(sugar.id(), bd("460"))),
                "Kiểm kho cuối ngày"
        ), managerAuth);
        assertThat(draft.status()).isEqualTo(StocktakeStatus.DRAFT);
        assertThat(draft.lines().get(0).variance()).isEqualByComparingTo("-40.000");
        assertThat(draft.lines().get(0).varianceValue()).isEqualTo(-800L);

        // Confirm stocktake
        StocktakeDto confirmed = inventoryService.confirmStocktake(draft.id(), managerAuth);
        assertThat(confirmed.status()).isEqualTo(StocktakeStatus.CONFIRMED);
        assertThat(inventoryService.getIngredient(sugar.id()).onHand()).isEqualByComparingTo("460.000");

        // ADJUST movement created
        var movements = inventoryService.listMovements(sugar.id(), MovementType.ADJUST, null, null, 0, 10);
        assertThat(movements.content()).hasSize(1);
        assertThat(movements.content().get(0).quantity()).isEqualByComparingTo("-40.000");

        // Audit event STOCKTAKE_CONFIRM enqueued on audit.events
        OutboxEventEntity audit = outboxRepo.findAll().stream()
                .filter(e -> Topics.AUDIT_EVENTS.equals(e.getTopic()))
                .findFirst().orElseThrow();
        assertThat(audit.getEventType()).isEqualTo(EventPayloads.AUDIT_RECORDED);
        JsonNode envelope = objectMapper.readTree(audit.getPayloadJson());
        if (envelope.isTextual()) {
            envelope = objectMapper.readTree(envelope.asText());
        }
        JsonNode payload = envelope.get("payload");
        assertThat(payload.get("action").asText()).isEqualTo("STOCKTAKE_CONFIRM");

        // Confirming again -> 409 CONFLICT
        assertThatThrownBy(() -> inventoryService.confirmStocktake(draft.id(), managerAuth))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo(ErrorCode.CONFLICT));
    }

    @Test
    void varianceReportFollowsH82Formula() {
        SupplierDto sup = inventoryService.createSupplier(new SupplierRequest("NCC D", null, null, null));
        IngredientDto bean = inventoryService.createIngredient(
                new CreateIngredientRequest("Hạt Arabica", "g", bd("100"), bd("300"))
        );
        inventoryService.createReceipt(new CreateReceiptRequest(
                sup.id(), null,
                List.of(new ReceiptLineDto(bean.id(), bd("1000"), bd("300"), null)),
                null
        ), managerAuth);
        inventoryService.upsertRecipe(6L, new UpdateRecipeRequest(
                List.of(new RecipeLineDto(bean.id(), bd("20"))),
                List.of()
        ));

        // 1. CONSUME 100g (5 cups * 20g)
        when(orderClient.getOrder(202L)).thenReturn(new OrderClient.OrderDto(
                202L, "ORD-202", "PREPARING",
                List.of(new OrderClient.OrderItemDto(1L, 6L, "Latte", 5, 45000L, 225000L, List.of()))
        ));
        consumptionService.consumeForOrder(202L, "trace-v");

        // 2. WASTE 30g
        inventoryService.recordWaste(new CreateWasteRequest(bean.id(), bd("30"), WasteReason.SPILLED, "Đổ"));

        // 3. Stocktake shortage -20g (onHand is 1000 - 100 - 30 = 870 -> counted 850)
        StocktakeDto st = inventoryService.createStocktake(new CreateStocktakeRequest(
                null, List.of(new StocktakeLineInput(bean.id(), bd("850"))), null
        ), managerAuth);
        inventoryService.confirmStocktake(st.id(), managerAuth);

        // H8.2: theoretical = 100, actual = 100 + 30 + 20 = 150, variance = 50, varianceValue = 50 * 300 = 15000
        List<VarianceRowDto> report = inventoryService.getVarianceReport(null, null);
        assertThat(report).hasSize(1);
        VarianceRowDto row = report.get(0);
        assertThat(row.theoretical()).isEqualByComparingTo("100.000");
        assertThat(row.actual()).isEqualByComparingTo("150.000");
        assertThat(row.variance()).isEqualByComparingTo("50.000");
        assertThat(row.varianceValue()).isEqualTo(15000L);
    }

    private static BigDecimal bd(String val) {
        return new BigDecimal(val);
    }
}
