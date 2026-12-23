package com.example.cafe.store.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;

public final class StoreDtos {
    private StoreDtos() {}

    public record OpeningHours(int weekday, String open, String close, boolean closed) {}
    public record DeliveryTier(double uptoKm, long fee) {}
    public record ShippingPolicy(boolean enabled, double maxRadiusKm, List<DeliveryTier> tiers,
                                 Long freeShipThreshold, int etaBaseMinutes, int etaPerKmMinutes) {}
    public record VietQrInfo(String bankBin, String bankName, String accountNo, String accountName) {}
    public record PickupConfig(int slotMinutes, int maxOrdersPerSlot, int leadMinutes) {}

    public record CachedBranchConfig(
            Long id,
            String name,
            String address,
            String phone,
            double lat,
            double lng,
            List<OpeningHours> openingHours,
            VietQrInfo vietQr,
            ShippingPolicy shipping,
            PickupConfig pickup,
            int acceptTimeoutMinutes
    ) {}

    public record BranchDto(
            Long id,
            String name,
            String address,
            String phone,
            double lat,
            double lng,
            List<OpeningHours> openingHours,
            boolean isOpenNow,
            VietQrInfo vietQr,
            ShippingPolicy shipping,
            PickupConfig pickup,
            int acceptTimeoutMinutes
    ) {}

    public record BranchInput(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 255) String address,
            @NotBlank @Size(max = 30) String phone,
            double lat,
            double lng,
            @NotNull List<OpeningHours> openingHours,
            VietQrInfo vietQr,
            @NotNull ShippingPolicy shipping,
            @NotNull PickupConfig pickup,
            @Min(1) int acceptTimeoutMinutes
    ) {}

    public record PickupSlot(OffsetDateTime start, OffsetDateTime end, int remaining, boolean available) {}

    public record DeliveryQuote(
            boolean deliverable,
            double distanceKm,
            long fee,
            int etaMinutes,
            boolean free,
            boolean inRange,
            String reason
    ) {}

    public record DiningTableDto(
            Long id,
            String name,
            String zone,
            int seats,
            String status,
            int x,
            int y,
            Long mergedIntoId,
            List<Long> mergedWithIds,
            String sessionId,
            List<Long> openOrderIds,
            long amountDue,
            OffsetDateTime openedAt
    ) {}

    public record TableInput(
            @NotBlank @Size(max = 50) String name,
            @NotBlank @Size(max = 60) String zone,
            @Min(1) int seats,
            int x,
            int y
    ) {}

    public record TablePosition(@NotNull Long id, int x, int y) {}
    public record LayoutRequest(@NotNull @Valid List<TablePosition> positions) {}

    public record TableQr(Long tableId, String qrToken, String url) {}

    public record TableLanding(TableBrief table, BranchBrief branch) {
        public record TableBrief(Long id, String name, String zone) {}
        public record BranchBrief(Long id, String name, boolean isOpenNow) {}
    }

    public record MoveTableRequest(@NotNull Long toTableId) {}
    public record MergeTableRequest(@NotEmpty List<Long> withTableIds) {}

    // Internal contracts (B5.11 & B6.6)
    public record TableSessionRequest(@NotBlank String tableToken) {}
    public record TableSession(Long tableId, String tableName, Long branchId, String sessionId) {}
    public record InternalTableInfo(Long tableId, String tableName, Long branchId, String status, String sessionId, Long mergedIntoId) {}
    public record BranchOrderContext(
            Long branchId,
            List<OpeningHours> openingHours,
            boolean isOpenNow,
            PickupConfig pickup,
            ShippingPolicy shipping,
            int acceptTimeoutMinutes
    ) {}
    public record BranchPaymentConfig(
            Long branchId,
            String branchName,
            String branchAddress,
            String branchPhone,
            VietQrInfo vietQr
    ) {}

    // Backward-compatible internal table order hooks
    public record OrderAttachedRequest(@NotNull Long orderId, String sessionId, long amountDelta) {}
    public record OrderAttachedResponse(Long tableId, String tableName, String sessionId) {}
    public record OrderUpdatedRequest(@NotNull Long orderId, long amountDueDelta, boolean closed) {}

    // Order-service internal Feign DTOs (B5.11)
    public record ReassignTableRequest(Long fromTableId, Long toTableId, String toTableName) {}
    public record TableOrderSummary(
            Long tableId,
            List<Long> openOrderIds,
            int openOrders,
            int unpaidOrders,
            long amountDue
    ) {}
    public record PickupSlotLoad(OffsetDateTime slotStart, int bookedCount) {}

    // Reservations (Tier 3 - H6.6)
    public record ReservationDto(
            Long id,
            String code,
            Long branchId,
            Long tableId,
            String customerName,
            String phone,
            int partySize,
            OffsetDateTime startAt,
            int durationMinutes,
            String status,
            String note,
            OffsetDateTime createdAt
    ) {}

    public record ReservationSlot(
            OffsetDateTime start,
            boolean available,
            int tablesLeft
    ) {}

    public record ReservationCreateRequest(
            Long branchId,
            @NotBlank @Size(max = 120) String customerName,
            @NotBlank @Size(max = 30) String phone,
            @Min(1) int partySize,
            @NotNull OffsetDateTime startAt,
            Integer durationMinutes,
            @Size(max = 500) String note
    ) {}

    public record ReservationTableAssignRequest(Long tableId) {}
}
