package com.example.cafe.order.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "store-service", url = "${clients.store-service.url:}", configuration = FeignConfig.class)
public interface StoreClient {

    record TableTokenInfo(Long tableId, String tableName, Long branchId, String sessionId) {}

    record TableInfo(Long tableId, String tableName, Long branchId, String status, String sessionId, Long mergedIntoId) {}

    record OrderAttachedRequest(Long orderId, String sessionId, long amountDelta) {}

    record OrderAttachedResponse(Long tableId, String tableName, String sessionId) {}

    record OrderUpdatedRequest(Long orderId, long amountDueDelta, boolean closed) {}

    record OpeningHours(int weekday, String open, String close, boolean closed) {}

    record PickupConfig(int slotMinutes, int maxOrdersPerSlot, int leadMinutes) {}

    record DeliveryTier(double uptoKm, long fee) {}

    record ShippingPolicy(boolean enabled, double maxRadiusKm, List<DeliveryTier> tiers,
                          Long freeShipThreshold, int etaBaseMinutes, int etaPerKmMinutes) {}

    record BranchOrderContext(
            Long branchId,
            List<OpeningHours> openingHours,
            boolean isOpenNow,
            PickupConfig pickup,
            ShippingPolicy shipping,
            int acceptTimeoutMinutes
    ) {}

    record DeliveryQuote(
            boolean deliverable,
            double distanceKm,
            long fee,
            int etaMinutes,
            boolean free,
            boolean inRange,
            String reason
    ) {}

    @GetMapping("/internal/branches/{id}/order-context")
    BranchOrderContext getBranchOrderContext(@PathVariable("id") Long id);

    @GetMapping("/internal/delivery/quote")
    DeliveryQuote getDeliveryQuote(@RequestParam("branchId") long branchId,
                                   @RequestParam("lat") double lat,
                                   @RequestParam("lng") double lng,
                                   @RequestParam("subtotal") long subtotal);

    @GetMapping("/internal/tables/by-token/{qrToken}")
    TableTokenInfo byToken(@PathVariable("qrToken") String qrToken);

    @GetMapping("/internal/tables/{id}")
    TableInfo getTable(@PathVariable("id") Long id);

    @PostMapping("/internal/tables/{id}/order-attached")
    OrderAttachedResponse orderAttached(@PathVariable("id") Long id, @RequestBody OrderAttachedRequest req);

    @PostMapping("/internal/tables/{id}/order-updated")
    void orderUpdated(@PathVariable("id") Long id, @RequestBody OrderUpdatedRequest req);
}
