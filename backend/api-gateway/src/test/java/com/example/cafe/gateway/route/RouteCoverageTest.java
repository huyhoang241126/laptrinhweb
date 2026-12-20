package com.example.cafe.gateway.route;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.context.ActiveProfiles;
import reactor.core.publisher.Mono;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class RouteCoverageTest {

    @Autowired
    private RouteLocator routeLocator;

    @Test
    void everyH6PathGroupMatchesExpectedRoute() {
        List<Route> routes = routeLocator.getRoutes().collectList().block();
        assertNotNull(routes);
        assertFalse(routes.isEmpty());

        Map<String, String> pathToExpectedService = new LinkedHashMap<>();
        // user-service
        pathToExpectedService.put("/api/auth/login", "user-service");
        pathToExpectedService.put("/api/users/me", "user-service");
        pathToExpectedService.put("/api/staff/customers/lookup", "user-service");
        pathToExpectedService.put("/api/admin/staff", "user-service");
        pathToExpectedService.put("/api/admin/permissions", "user-service");
        pathToExpectedService.put("/api/admin/roles/WAITER/permissions", "user-service");
        pathToExpectedService.put("/api/approvals", "user-service");
        // product-service
        pathToExpectedService.put("/api/categories", "product-service");
        pathToExpectedService.put("/api/products/1", "product-service");
        pathToExpectedService.put("/api/option-groups", "product-service");
        pathToExpectedService.put("/api/options/1/availability", "product-service");
        // recommendation-service
        pathToExpectedService.put("/api/recommendations/popular", "recommendation-service");
        pathToExpectedService.put("/api/quiz/questions", "recommendation-service");
        // order-service
        pathToExpectedService.put("/api/cart", "order-service");
        pathToExpectedService.put("/api/orders/me", "order-service");
        pathToExpectedService.put("/api/staff/orders/inbox", "order-service");
        pathToExpectedService.put("/api/kds/tickets", "order-service");
        pathToExpectedService.put("/api/group-orders/ABC123", "order-service");
        pathToExpectedService.put("/api/group-orders/ABC123/stream", "order-service");
        // store-service
        pathToExpectedService.put("/api/store/branches", "store-service");
        pathToExpectedService.put("/api/store/tables", "store-service");
        pathToExpectedService.put("/api/store/pickup-slots", "store-service");
        // payment-service
        pathToExpectedService.put("/api/payments/orders/1/pay", "payment-service");
        pathToExpectedService.put("/api/refunds", "payment-service");
        pathToExpectedService.put("/api/shifts/current", "payment-service");
        // inventory-service
        pathToExpectedService.put("/api/inventory/ingredients", "inventory-service");
        // marketing-service
        pathToExpectedService.put("/api/loyalty/me", "marketing-service");
        pathToExpectedService.put("/api/vouchers/validate", "marketing-service");
        pathToExpectedService.put("/api/reviews", "marketing-service");
        pathToExpectedService.put("/api/crm/segments", "marketing-service");
        pathToExpectedService.put("/api/admin/rewards", "marketing-service");
        pathToExpectedService.put("/api/admin/reviews", "marketing-service");
        pathToExpectedService.put("/api/admin/review-cases", "marketing-service");
        // report-service
        pathToExpectedService.put("/api/reports/overview", "report-service");
        pathToExpectedService.put("/api/audit-logs", "report-service");
        // hr-service
        pathToExpectedService.put("/api/hr/schedules", "hr-service");
        // notification-service
        pathToExpectedService.put("/api/realtime/stream", "notification-service");
        pathToExpectedService.put("/api/notifications", "notification-service");

        for (Map.Entry<String, String> entry : pathToExpectedService.entrySet()) {
            String path = entry.getKey();
            String expectedService = entry.getValue();

            MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get(path).build());
            List<Route> matched = routes.stream()
                    .filter(r -> Boolean.TRUE.equals(Mono.from(r.getPredicate().apply(exchange)).block()))
                    .toList();

            assertFalse(matched.isEmpty(), "No route matched path: " + path);
            Route first = matched.get(0);
            assertEquals(expectedService, first.getUri().getHost(),
                    "Path " + path + " matched wrong service " + first.getUri());

            if (path.endsWith("/stream")) {
                // SSE stream route must be matched first with response-timeout: -1
                assertEquals(-1, first.getMetadata().get("response-timeout"),
                        "SSE route for " + path + " must disable response-timeout");
            } else {
                // Non-SSE paths must match exactly 1 route
                assertEquals(1, matched.size(),
                        "Path " + path + " matched multiple routes: " + matched.stream().map(Route::getId).toList());
            }
        }
    }
}
