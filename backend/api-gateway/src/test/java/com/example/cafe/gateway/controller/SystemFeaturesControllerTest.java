package com.example.cafe.gateway.controller;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.client.DefaultServiceInstance;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SystemFeaturesControllerTest {

    private ServiceInstance instanceWithFeatures(String serviceId, String featuresCsv) {
        Map<String, String> meta = featuresCsv == null ? Map.of() : Map.of("features", featuresCsv);
        return new DefaultServiceInstance(serviceId + "-1", serviceId, "localhost", 8080, false, meta);
    }

    @Test
    void listsAll13ServicesAggregatesMetadataFeaturesAndCaches10s() {
        DiscoveryClient dc = mock(DiscoveryClient.class);
        when(dc.getInstances(anyString())).thenReturn(List.of());
        when(dc.getInstances("user-service")).thenReturn(List.of(instanceWithFeatures("user-service", null)));
        when(dc.getInstances("store-service")).thenReturn(List.of(instanceWithFeatures("store-service", "delivery,reservations,multiBranch")));
        when(dc.getInstances("product-service")).thenReturn(List.of(instanceWithFeatures("product-service", null)));
        when(dc.getInstances("order-service")).thenReturn(List.of(instanceWithFeatures("order-service", "kds,groupOrder")));
        when(dc.getInstances("payment-service")).thenReturn(List.of(instanceWithFeatures("payment-service", "payments,refunds,shifts")));
        when(dc.getInstances("notification-service")).thenReturn(List.of(instanceWithFeatures("notification-service", null)));
        when(dc.getInstances("recommendation-service")).thenReturn(List.of(instanceWithFeatures("recommendation-service", "quiz")));
        when(dc.getInstances("report-service")).thenReturn(List.of(instanceWithFeatures("report-service", "reports,finance,audit")));
        when(dc.getInstances("inventory-service")).thenReturn(List.of(instanceWithFeatures("inventory-service", "inventory")));
        when(dc.getInstances("marketing-service")).thenReturn(List.of(instanceWithFeatures("marketing-service", "loyalty,vouchers,reviews,crm")));
        when(dc.getInstances("hr-service")).thenReturn(List.of());

        SystemFeaturesController ctrl = new SystemFeaturesController(dc);

        SystemFeaturesController.SystemFeatures first = ctrl.features().block();
        SystemFeaturesController.SystemFeatures second = ctrl.features().block();

        assertNotNull(first);
        assertEquals(13, first.services().size());
        assertEquals("UP", first.services().get("eureka-server"));
        assertEquals("UP", first.services().get("api-gateway"));
        assertEquals("UP", first.services().get("order-service"));
        assertEquals("UP", first.services().get("inventory-service"));
        assertEquals("DOWN", first.services().get("hr-service"));

        assertEquals(18, first.features().size());
        assertEquals(true, first.features().get("kds"));
        assertEquals(true, first.features().get("payments"));
        assertEquals(true, first.features().get("refunds"));
        assertEquals(true, first.features().get("shifts"));
        assertEquals(true, first.features().get("delivery"));
        assertEquals(true, first.features().get("inventory"));
        assertEquals(true, first.features().get("loyalty"));
        assertEquals(true, first.features().get("vouchers"));
        assertEquals(true, first.features().get("reviews"));
        assertEquals(true, first.features().get("crm"));
        assertEquals(true, first.features().get("reports"));
        assertEquals(true, first.features().get("finance"));
        assertEquals(true, first.features().get("audit"));
        assertEquals(false, first.features().get("hr"));
        assertEquals(true, first.features().get("groupOrder"));
        assertEquals(true, first.features().get("quiz"));
        assertEquals(true, first.features().get("reservations"));
        assertEquals(true, first.features().get("multiBranch"));
        assertNotNull(first.time());
        assertSame(first, second);

        verify(dc, times(1)).getInstances("order-service");
    }

    @Test
    void financeFeatureIsFalseWhenInventoryServiceIsDown() {
        DiscoveryClient dc = mock(DiscoveryClient.class);
        when(dc.getInstances(anyString())).thenReturn(List.of());
        when(dc.getInstances("report-service")).thenReturn(List.of(instanceWithFeatures("report-service", "reports,finance,audit")));
        when(dc.getInstances("inventory-service")).thenReturn(List.of());

        SystemFeaturesController ctrl = new SystemFeaturesController(dc);
        SystemFeaturesController.SystemFeatures res = ctrl.features().block();

        assertNotNull(res);
        assertEquals("UP", res.services().get("report-service"));
        assertEquals("DOWN", res.services().get("inventory-service"));
        assertEquals(true, res.features().get("reports"));
        assertEquals(true, res.features().get("audit"));
        assertEquals(false, res.features().get("finance"));
    }
}
