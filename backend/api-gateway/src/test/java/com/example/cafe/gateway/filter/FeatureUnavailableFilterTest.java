package com.example.cafe.gateway.filter;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FeatureUnavailableFilterTest {

    private final FeatureUnavailableFilter blockFilter = new FeatureUnavailableFilter();

    @Test
    void blocksInternalEndpointsWith404() {
        for (String path : new String[]{"/internal", "/internal/users/1", "/api/orders/internal/sync"}) {
            MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get(path).build());
            blockFilter.filter(exchange, ex -> Mono.empty()).block();
            assertEquals(HttpStatus.NOT_FOUND, exchange.getResponse().getStatusCode(), "Path: " + path);
            String body = exchange.getResponse().getBodyAsString().block();
            assertNotNull(body);
            assertTrue(body.contains("\"code\":\"NOT_FOUND\""), "Path: " + path);
        }
    }

    @Test
    void blocksSensitiveActuatorPathsButAllowsHealthInfoMetrics() {
        for (String blocked : new String[]{"/actuator", "/actuator/env", "/actuator/beans", "/actuator/gateway/routes"}) {
            MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get(blocked).build());
            blockFilter.filter(exchange, ex -> Mono.empty()).block();
            assertEquals(HttpStatus.NOT_FOUND, exchange.getResponse().getStatusCode(), "Blocked: " + blocked);
        }

        for (String allowed : new String[]{"/actuator/health", "/actuator/health/liveness", "/actuator/info", "/actuator/metrics"}) {
            MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get(allowed).build());
            AtomicBoolean called = new AtomicBoolean(false);
            blockFilter.filter(exchange, ex -> {
                called.set(true);
                return Mono.empty();
            }).block();
            assertTrue(called.get(), "Should allow: " + allowed);
        }
    }

    @Test
    void serviceAvailabilityReturns503FeatureUnavailableForOptionalServicesAndServiceUnavailableForRequired() {
        DiscoveryClient dc = mock(DiscoveryClient.class);
        when(dc.getInstances("inventory-service")).thenReturn(List.of());
        when(dc.getInstances("marketing-service")).thenReturn(List.of());
        when(dc.getInstances("hr-service")).thenReturn(List.of());
        when(dc.getInstances("order-service")).thenReturn(List.of());
        when(dc.getInstances("store-service")).thenReturn(List.of(mock(ServiceInstance.class)));

        ServiceAvailabilityFilter availabilityFilter = new ServiceAvailabilityFilter(dc);

        // Optional services -> 503 FEATURE_UNAVAILABLE
        for (String svc : List.of("inventory-service", "marketing-service", "hr-service")) {
            MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/test").build());
            Route route = Route.async().id(svc).uri("lb://" + svc).predicate(ex -> true).build();
            exchange.getAttributes().put(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR, route);

            availabilityFilter.filter(exchange, ex -> Mono.empty()).block();
            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exchange.getResponse().getStatusCode());
            String body = exchange.getResponse().getBodyAsString().block();
            assertNotNull(body);
            assertTrue(body.contains("\"code\":\"FEATURE_UNAVAILABLE\""), "Service: " + svc);
        }

        // Required service DOWN -> 503 SERVICE_UNAVAILABLE
        MockServerWebExchange orderEx = MockServerWebExchange.from(MockServerHttpRequest.get("/api/orders/me").build());
        Route orderRoute = Route.async().id("order-service").uri("lb://order-service").predicate(ex -> true).build();
        orderEx.getAttributes().put(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR, orderRoute);

        availabilityFilter.filter(orderEx, ex -> Mono.empty()).block();
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, orderEx.getResponse().getStatusCode());
        String orderBody = orderEx.getResponse().getBodyAsString().block();
        assertNotNull(orderBody);
        assertTrue(orderBody.contains("\"code\":\"SERVICE_UNAVAILABLE\""));

        // Required service UP -> forwards
        MockServerWebExchange storeEx = MockServerWebExchange.from(MockServerHttpRequest.get("/api/store/tables").build());
        Route storeRoute = Route.async().id("store-service").uri("lb://store-service").predicate(ex -> true).build();
        storeEx.getAttributes().put(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR, storeRoute);
        AtomicBoolean forwarded = new AtomicBoolean(false);

        availabilityFilter.filter(storeEx, ex -> {
            forwarded.set(true);
            return Mono.empty();
        }).block();
        assertTrue(forwarded.get());
    }
}
