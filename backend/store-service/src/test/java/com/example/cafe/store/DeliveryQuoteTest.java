package com.example.cafe.store;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.web.AuthContext;
import com.example.cafe.store.controller.BranchController;
import com.example.cafe.store.dto.StoreDtos.DeliveryQuote;
import com.example.cafe.store.dto.StoreDtos.DeliveryTier;
import com.example.cafe.store.dto.StoreDtos.ShippingPolicy;
import com.example.cafe.store.service.BranchService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeliveryQuoteTest {

    private ShippingPolicy standardPolicy() {
        return new ShippingPolicy(
                true,
                6.0,
                List.of(
                        new DeliveryTier(2.0, 15_000L),
                        new DeliveryTier(4.0, 25_000L),
                        new DeliveryTier(6.0, 35_000L)
                ),
                200_000L,
                15,
                5
        );
    }

    @Test
    void haversineDistanceWithinOnePercentError() {
        // Mộc Coffee Q1 (10.7731, 106.7009) -> Landmark 81 (10.7950, 106.7218)
        // Khoảng cách thực tế ~ 3.34 km
        double d1 = BranchService.haversineKm(10.7731, 106.7009, 10.7950, 106.7218);
        double expected1 = 3.34;
        assertTrue(Math.abs(d1 - expected1) / expected1 < 0.01,
                "Expected ~3.34km (<1% error), got " + d1);

        // 1 độ vĩ tuyến ~ 111.195 km
        double dLat1Deg = BranchService.haversineKm(10.0, 106.7, 11.0, 106.7);
        assertTrue(Math.abs(dLat1Deg - 111.195) / 111.195 < 0.01,
                "Expected ~111.195km (<1% error), got " + dLat1Deg);

        // Làm tròn lên 0,1 km
        assertEquals(0.0, BranchService.roundUpTenthKm(0.0));
        assertEquals(2.0, BranchService.roundUpTenthKm(2.0));
        assertEquals(2.1, BranchService.roundUpTenthKm(2.001));
        assertEquals(3.4, BranchService.roundUpTenthKm(3.34));
    }

    @Test
    void tierBoundariesAndOutOfRange() {
        ShippingPolicy policy = standardPolicy();

        // Ranh giới <= 2.0 km -> 15.000
        DeliveryQuote q0 = BranchService.calculateDeliveryQuoteForDistance(0.5, policy, true, 100_000L);
        assertTrue(q0.deliverable());
        assertTrue(q0.inRange());
        assertFalse(q0.free());
        assertEquals(15_000L, q0.fee());
        assertNull(q0.reason());

        DeliveryQuote q2 = BranchService.calculateDeliveryQuoteForDistance(2.0, policy, true, 100_000L);
        assertTrue(q2.deliverable());
        assertEquals(15_000L, q2.fee());
        assertEquals(25, q2.etaMinutes()); // 15 + ceil(2.0 * 5)

        // Ranh giới 2.1 .. 4.0 km -> 25.000
        DeliveryQuote q21 = BranchService.calculateDeliveryQuoteForDistance(2.1, policy, true, 100_000L);
        assertEquals(25_000L, q21.fee());

        DeliveryQuote q4 = BranchService.calculateDeliveryQuoteForDistance(4.0, policy, true, 100_000L);
        assertTrue(q4.deliverable());
        assertEquals(25_000L, q4.fee());
        assertEquals(35, q4.etaMinutes());

        // Ranh giới 4.1 .. 6.0 km -> 35.000
        DeliveryQuote q41 = BranchService.calculateDeliveryQuoteForDistance(4.1, policy, true, 100_000L);
        assertEquals(35_000L, q41.fee());

        DeliveryQuote q6 = BranchService.calculateDeliveryQuoteForDistance(6.0, policy, true, 100_000L);
        assertTrue(q6.deliverable());
        assertTrue(q6.inRange());
        assertEquals(35_000L, q6.fee());
        assertEquals(45, q6.etaMinutes());

        // Vượt 6.0 km -> OUT_OF_DELIVERY_RANGE
        DeliveryQuote q61 = BranchService.calculateDeliveryQuoteForDistance(6.1, policy, true, 100_000L);
        assertFalse(q61.deliverable());
        assertFalse(q61.inRange());
        assertFalse(q61.free());
        assertEquals(0L, q61.fee());
        assertEquals("OUT_OF_DELIVERY_RANGE", q61.reason());
    }

    @Test
    void freeShippingAtThresholdAndClosedStore() {
        ShippingPolicy policy = standardPolicy();

        // Subtotal = 199.999 -> chưa miễn phí
        DeliveryQuote below = BranchService.calculateDeliveryQuoteForDistance(3.2, policy, true, 199_999L);
        assertFalse(below.free());
        assertEquals(25_000L, below.fee());

        // Subtotal = 200.000 -> miễn phí
        DeliveryQuote freeAt = BranchService.calculateDeliveryQuoteForDistance(5.5, policy, true, 200_000L);
        assertTrue(freeAt.deliverable());
        assertTrue(freeAt.free());
        assertTrue(freeAt.inRange());
        assertEquals(0L, freeAt.fee());
        assertNull(freeAt.reason());

        // Quán đóng cửa -> deliverable=false, reason=CLOSED
        DeliveryQuote closed = BranchService.calculateDeliveryQuoteForDistance(2.0, policy, false, 100_000L);
        assertFalse(closed.deliverable());
        assertTrue(closed.inRange());
        assertEquals("CLOSED", closed.reason());
    }

    @Test
    void publicDeliveryQuoteGatedByAppTier() {
        BranchService branchService = mock(BranchService.class);
        AuthContext customer = new AuthContext(5L, "CUSTOMER", Set.of(), 1L, null, null);

        // Tier 1 -> 503 FEATURE_UNAVAILABLE
        BranchController tier1Controller = new BranchController(branchService, 1);
        ApiException ex = assertThrows(ApiException.class,
                () -> tier1Controller.deliveryQuote(10.78, 106.71, 100_000L, null, customer));
        assertEquals(503, ex.getStatus());
        assertEquals(ErrorCode.FEATURE_UNAVAILABLE, ex.getCode());
        verifyNoInteractions(branchService);

        // Tier 2 -> gọi cùng hàm Haversine
        DeliveryQuote expected = new DeliveryQuote(true, 1.5, 15_000L, 23, false, true, null);
        when(branchService.getDeliveryQuote(1L, 10.78, 106.71, 100_000L)).thenReturn(expected);
        BranchController tier2Controller = new BranchController(branchService, 2);
        DeliveryQuote actual = tier2Controller.deliveryQuote(10.78, 106.71, 100_000L, null, customer);
        assertEquals(expected, actual);
    }
}
