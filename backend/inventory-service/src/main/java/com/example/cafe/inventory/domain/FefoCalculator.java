package com.example.cafe.inventory.domain;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.example.cafe.inventory.dto.InventoryDtos.IngredientStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lớp nghiệp vụ thuần (không phụ thuộc Spring/JPA) cho tính toán FEFO, định lượng công thức,
 * trạng thái tồn kho, giá vốn bình quân và báo cáo hao hụt (U9, H8.2).
 */
public final class FefoCalculator {

    private static final Comparator<BatchSlice> FEFO_COMPARATOR = Comparator
            .comparing(BatchSlice::expiryDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(BatchSlice::batchId, Comparator.nullsLast(Comparator.naturalOrder()));

    private FefoCalculator() {}

    public record BatchSlice(
            Long batchId,
            BigDecimal quantityRemaining,
            BigDecimal unitCost,
            LocalDate expiryDate
    ) {}

    public record BatchDeduction(
            Long batchId,
            BigDecimal deducted,
            BigDecimal remaining,
            BigDecimal unitCost,
            BigDecimal cost
    ) {}

    public record FefoResult(
            List<BatchDeduction> deductions,
            BigDecimal shortfall,
            BigDecimal totalCost
    ) {
        public long roundedTotalCost() {
            return totalCost.setScale(0, RoundingMode.HALF_UP).longValue();
        }
    }

    public record RecipeLineSpec(Long ingredientId, BigDecimal quantity) {}

    public record OptionAdjustmentSpec(Long optionId, Long ingredientId, BigDecimal deltaQuantity) {}

    public record VarianceResult(
            BigDecimal theoretical,
            BigDecimal actual,
            BigDecimal variance,
            long varianceValue
    ) {}

    /**
     * Trừ kho theo thứ tự FEFO (expiryDate tăng dần, NULL sau cùng, id tăng dần).
     * Không chặn khi thiếu kho: trừ hết các lô hiện có, phần thiếu (shortfall) tính theo fallbackAvgCost.
     */
    public static FefoResult deduct(List<BatchSlice> batches,
                                    BigDecimal requiredQty,
                                    BigDecimal fallbackAvgCost) {
        if (requiredQty == null || requiredQty.compareTo(BigDecimal.ZERO) <= 0) {
            return new FefoResult(List.of(), BigDecimal.ZERO, BigDecimal.ZERO);
        }
        BigDecimal safeFallback = fallbackAvgCost == null ? BigDecimal.ZERO : fallbackAvgCost;
        List<BatchSlice> sorted = batches == null
                ? List.of()
                : batches.stream().sorted(FEFO_COMPARATOR).toList();

        BigDecimal remainingNeed = requiredQty;
        BigDecimal totalCost = BigDecimal.ZERO;
        List<BatchDeduction> deductions = new ArrayList<>();

        for (BatchSlice batch : sorted) {
            if (remainingNeed.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }
            if (batch.quantityRemaining() == null || batch.quantityRemaining().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            BigDecimal take = batch.quantityRemaining().min(remainingNeed);
            BigDecimal after = batch.quantityRemaining().subtract(take);
            BigDecimal unitCost = batch.unitCost() == null ? safeFallback : batch.unitCost();
            BigDecimal lineCost = take.multiply(unitCost);
            deductions.add(new BatchDeduction(batch.batchId(), take, after, unitCost, lineCost));
            totalCost = totalCost.add(lineCost);
            remainingNeed = remainingNeed.subtract(take);
        }

        BigDecimal shortfall = remainingNeed.max(BigDecimal.ZERO);
        if (shortfall.compareTo(BigDecimal.ZERO) > 0) {
            totalCost = totalCost.add(shortfall.multiply(safeFallback));
        }

        return new FefoResult(deductions, shortfall, totalCost);
    }

    /**
     * Trừ kho chặt cho nghiệp vụ xuất huỷ (WASTE): vượt tồn -> 409 INSUFFICIENT_STOCK.
     */
    public static FefoResult deductStrict(List<BatchSlice> batches,
                                          BigDecimal requiredQty,
                                          BigDecimal currentOnHand,
                                          BigDecimal fallbackAvgCost) {
        if (requiredQty == null || requiredQty.compareTo(BigDecimal.ZERO) <= 0) {
            throw ApiException.validation("Số lượng xuất huỷ phải lớn hơn 0");
        }
        BigDecimal available = currentOnHand == null ? BigDecimal.ZERO : currentOnHand;
        if (requiredQty.compareTo(available) > 0) {
            throw new ApiException(
                    ErrorCode.INSUFFICIENT_STOCK,
                    "Số lượng xuất huỷ vượt quá tồn kho hiện tại (" + available.stripTrailingZeros().toPlainString() + ")"
            );
        }
        return deduct(batches, requiredQty, fallbackAvgCost);
    }

    /**
     * Tính nhu cầu nguyên liệu cho 1 dòng đơn hàng: (recipe_line + deltaQuantity(option_adjustment)) * itemQuantity.
     * Mỗi nguyên liệu trên 1 đơn vị sản phẩm được chặn dưới ở 0 để không âm khi option giảm lượng (vd: 0% đường).
     */
    public static Map<Long, BigDecimal> calculateIngredientNeeds(
            List<RecipeLineSpec> lines,
            List<OptionAdjustmentSpec> adjustments,
            Collection<Long> chosenOptionIds,
            int itemQuantity) {
        if (itemQuantity <= 0) {
            return Map.of();
        }
        Map<Long, BigDecimal> perUnit = new LinkedHashMap<>();
        if (lines != null) {
            for (RecipeLineSpec line : lines) {
                if (line.ingredientId() != null && line.quantity() != null) {
                    perUnit.merge(line.ingredientId(), line.quantity(), BigDecimal::add);
                }
            }
        }
        if (adjustments != null && chosenOptionIds != null && !chosenOptionIds.isEmpty()) {
            Set<Long> selected = Set.copyOf(chosenOptionIds);
            for (OptionAdjustmentSpec adj : adjustments) {
                if (adj.optionId() != null && selected.contains(adj.optionId())
                        && adj.ingredientId() != null && adj.deltaQuantity() != null) {
                    perUnit.merge(adj.ingredientId(), adj.deltaQuantity(), BigDecimal::add);
                }
            }
        }

        BigDecimal qtyMultiplier = BigDecimal.valueOf(itemQuantity);
        Map<Long, BigDecimal> totalNeeds = new LinkedHashMap<>();
        for (Map.Entry<Long, BigDecimal> entry : perUnit.entrySet()) {
            BigDecimal clamped = entry.getValue().max(BigDecimal.ZERO);
            if (clamped.compareTo(BigDecimal.ZERO) > 0) {
                totalNeeds.put(entry.getKey(), clamped.multiply(qtyMultiplier).setScale(3, RoundingMode.HALF_UP));
            }
        }
        return totalNeeds;
    }

    /**
     * H8.2: OUT khi onHand <= 0, LOW khi onHand <= minLevel, còn lại OK.
     */
    public static IngredientStatus computeStatus(BigDecimal onHand, BigDecimal minLevel) {
        BigDecimal qty = onHand == null ? BigDecimal.ZERO : onHand;
        BigDecimal min = minLevel == null ? BigDecimal.ZERO : minLevel;
        if (qty.compareTo(BigDecimal.ZERO) <= 0) {
            return IngredientStatus.OUT;
        }
        if (qty.compareTo(min) <= 0) {
            return IngredientStatus.LOW;
        }
        return IngredientStatus.OK;
    }

    /**
     * Cập nhật giá vốn bình quân gia quyền khi nhập kho.
     * Nếu tồn trước nhập <= 0, lấy luôn đơn giá lô mới để tránh méo giá vốn.
     */
    public static BigDecimal computeWeightedAvgCost(BigDecimal currentOnHand,
                                                    BigDecimal currentAvgCost,
                                                    BigDecimal addedQty,
                                                    BigDecimal addedUnitCost) {
        if (addedQty == null || addedQty.compareTo(BigDecimal.ZERO) <= 0) {
            return currentAvgCost == null ? BigDecimal.ZERO : currentAvgCost;
        }
        BigDecimal newCost = addedUnitCost == null ? BigDecimal.ZERO : addedUnitCost;
        if (currentOnHand == null || currentOnHand.compareTo(BigDecimal.ZERO) <= 0) {
            return newCost.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal oldCost = currentAvgCost == null ? BigDecimal.ZERO : currentAvgCost;
        BigDecimal totalValue = currentOnHand.multiply(oldCost).add(addedQty.multiply(newCost));
        BigDecimal totalQty = currentOnHand.add(addedQty);
        return totalValue.divide(totalQty, 2, RoundingMode.HALF_UP);
    }

    /**
     * H8.2 Báo cáo hao hụt:
     * theoretical = CONSUME
     * actual = CONSUME + WASTE + negative(ADJUST)
     * variance = actual - theoretical
     * varianceValue = round(variance * avgCost)
     */
    public static VarianceResult computeVariance(BigDecimal consumed,
                                                 BigDecimal wasted,
                                                 BigDecimal negativeAdjustMagnitude,
                                                 BigDecimal avgCost) {
        BigDecimal theo = safeZero(consumed);
        BigDecimal waste = safeZero(wasted);
        BigDecimal negAdj = safeZero(negativeAdjustMagnitude);
        BigDecimal cost = safeZero(avgCost);

        BigDecimal actual = theo.add(waste).add(negAdj);
        BigDecimal variance = actual.subtract(theo);
        long varianceValue = variance.multiply(cost).setScale(0, RoundingMode.HALF_UP).longValue();
        return new VarianceResult(
                theo.setScale(3, RoundingMode.HALF_UP),
                actual.setScale(3, RoundingMode.HALF_UP),
                variance.setScale(3, RoundingMode.HALF_UP),
                varianceValue
        );
    }

    private static BigDecimal safeZero(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
