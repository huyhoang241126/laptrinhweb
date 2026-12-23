package com.example.cafe.inventory.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public final class InventoryDtos {
    private InventoryDtos() {}

    public enum IngredientStatus { OK, LOW, OUT }
    public enum MovementType { RECEIPT, CONSUME, WASTE, ADJUST, RETURN }
    public enum WasteReason { EXPIRED, SPILLED, DAMAGED, OTHER }
    public enum StocktakeStatus { DRAFT, CONFIRMED }
    public enum AlertType { LOW_STOCK, EXPIRING, OUT_OF_STOCK }

    // --- Ingredient ---
    public record IngredientDto(
            Long id,
            String name,
            String unit,
            BigDecimal onHand,
            BigDecimal minLevel,
            BigDecimal avgCost,
            IngredientStatus status,
            LocalDate nearestExpiry
    ) {}

    public record CreateIngredientRequest(
            @NotBlank @Size(max = 160) String name,
            @NotBlank @Pattern(regexp = "g|ml|piece", message = "unit must be g, ml, or piece") String unit,
            @NotNull @DecimalMin("0") BigDecimal minLevel,
            @DecimalMin("0") BigDecimal avgCost
    ) {}

    public record UpdateIngredientRequest(
            @NotBlank @Size(max = 160) String name,
            @NotBlank @Pattern(regexp = "g|ml|piece", message = "unit must be g, ml, or piece") String unit,
            @NotNull @DecimalMin("0") BigDecimal minLevel
    ) {}

    public record StockBatchDto(
            Long id,
            Long ingredientId,
            Long receiptId,
            BigDecimal quantityRemaining,
            BigDecimal unitCost,
            LocalDate expiryDate
    ) {}

    // --- Supplier ---
    public record SupplierDto(
            Long id,
            String name,
            String phone,
            String email,
            String note
    ) {}

    public record SupplierRequest(
            @NotBlank @Size(max = 160) String name,
            @Size(max = 32) String phone,
            @Size(max = 160) String email,
            @Size(max = 500) String note
    ) {}

    // --- Receipt ---
    public record ReceiptLineDto(
            @NotNull Long ingredientId,
            @NotNull @DecimalMin(value = "0.001") BigDecimal quantity,
            @NotNull @DecimalMin(value = "0") BigDecimal unitCost,
            LocalDate expiryDate
    ) {}

    public record CreateReceiptRequest(
            @NotNull Long supplierId,
            OffsetDateTime receivedAt,
            @NotEmpty @Valid List<ReceiptLineDto> lines,
            @Size(max = 500) String note
    ) {}

    public record StockReceiptDto(
            Long id,
            String code,
            Long supplierId,
            String supplierName,
            OffsetDateTime receivedAt,
            List<ReceiptLineDto> lines,
            long total,
            String note
    ) {}

    // --- Stocktake ---
    public record StocktakeLineInput(
            @NotNull Long ingredientId,
            @NotNull @DecimalMin("0") BigDecimal countedQty
    ) {}

    public record CreateStocktakeRequest(
            OffsetDateTime countedAt,
            @NotEmpty @Valid List<StocktakeLineInput> lines,
            @Size(max = 500) String note
    ) {}

    public record StocktakeLineDto(
            Long ingredientId,
            String ingredientName,
            BigDecimal systemQty,
            BigDecimal countedQty,
            BigDecimal variance,
            long varianceValue
    ) {}

    public record StocktakeDto(
            Long id,
            String code,
            OffsetDateTime countedAt,
            StocktakeStatus status,
            List<StocktakeLineDto> lines,
            String note
    ) {}

    // --- Waste ---
    public record CreateWasteRequest(
            @NotNull Long ingredientId,
            @NotNull @DecimalMin(value = "0.001") BigDecimal quantity,
            @NotNull WasteReason reason,
            @Size(max = 500) String note
    ) {}

    // --- Recipe ---
    public record RecipeLineDto(
            @NotNull Long ingredientId,
            @NotNull @DecimalMin(value = "0.001") BigDecimal quantity
    ) {}

    public record RecipeAdjustmentDto(
            @NotNull Long optionId,
            @NotNull Long ingredientId,
            @NotNull BigDecimal deltaQuantity
    ) {}

    public record UpdateRecipeRequest(
            @NotNull @Valid List<RecipeLineDto> lines,
            @Valid List<RecipeAdjustmentDto> optionAdjustments
    ) {}

    public record RecipeDto(
            Long productId,
            List<RecipeLineDto> lines,
            List<RecipeAdjustmentDto> optionAdjustments,
            long costPerUnit
    ) {}

    // --- StockMovement ---
    public record StockMovementDto(
            Long id,
            Long ingredientId,
            MovementType type,
            BigDecimal quantity,
            long cost,
            Long orderId,
            OffsetDateTime createdAt,
            String note
    ) {}

    // --- Alert ---
    public record InventoryAlertDto(
            Long id,
            AlertType type,
            Long ingredientId,
            String ingredientName,
            String message,
            boolean acknowledged,
            OffsetDateTime createdAt
    ) {}

    // --- Variance ---
    public record VarianceRowDto(
            Long ingredientId,
            String name,
            BigDecimal theoretical,
            BigDecimal actual,
            BigDecimal variance,
            long varianceValue
    ) {}
}
