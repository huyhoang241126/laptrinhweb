package com.example.cafe.gateway.route;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.config.GatewayProperties;
import org.springframework.cloud.gateway.filter.FilterDefinition;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.http.HttpMethod;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.context.ActiveProfiles;
import reactor.core.publisher.Mono;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class GatewayRoutesTest {

    @Autowired
    private RouteLocator routeLocator;

    @Autowired
    private GatewayProperties gatewayProperties;

    private List<Route> matchRoutes(HttpMethod method, String path) {
        List<Route> routes = routeLocator.getRoutes().collectList().block();
        assertThat(routes).isNotNull().isNotEmpty();

        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.method(method, path).build());
        return routes.stream()
                .filter(r -> Boolean.TRUE.equals(Mono.from(r.getPredicate().apply(exchange)).block()))
                .toList();
    }

    @Test
    void productRoutesMatchByHttpMethod() {
        List<Route> getMatches = matchRoutes(HttpMethod.GET, "/api/products");
        assertThat(getMatches).extracting(Route::getId).containsExactly("product-service-read");

        List<Route> postMatches = matchRoutes(HttpMethod.POST, "/api/products");
        assertThat(postMatches).extracting(Route::getId).containsExactly("product-service-write");
    }

    @Test
    void storeRoutesMatchByHttpMethod() {
        List<Route> getMatches = matchRoutes(HttpMethod.GET, "/api/store/branches");
        assertThat(getMatches).extracting(Route::getId).containsExactly("store-service-read");

        List<Route> putMatches = matchRoutes(HttpMethod.PUT, "/api/store/config");
        assertThat(putMatches).extracting(Route::getId).containsExactly("store-service-write");
    }

    @Test
    void traceMethodMatchesNoProductRoute() {
        List<Route> traceMatches = matchRoutes(HttpMethod.TRACE, "/api/products");
        assertThat(traceMatches).isEmpty();
    }

    @Test
    void defaultFiltersIncludeXGatewayResponseHeader() {
        List<FilterDefinition> defaultFilters = gatewayProperties.getDefaultFilters();
        assertThat(defaultFilters)
                .anySatisfy(f -> {
                    assertThat(f.getName()).isEqualTo("AddResponseHeader");
                    assertThat(f.getArgs().values()).contains("X-Gateway", "cafe-api-gateway");
                });
    }

    @Test
    void productRoutesIncludeXRouteGroupCatalogHeader() {
        for (String routeId : List.of("product-service-read", "product-service-write")) {
            RouteDefinition def = gatewayProperties.getRoutes().stream()
                    .filter(r -> routeId.equals(r.getId()))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Missing route definition: " + routeId));

            assertThat(def.getFilters())
                    .as("Route %s must define AddResponseHeader=X-Route-Group, catalog", routeId)
                    .anySatisfy(f -> {
                        assertThat(f.getName()).isEqualTo("AddResponseHeader");
                        assertThat(f.getArgs().values()).contains("X-Route-Group", "catalog");
                    });
        }
    }
}
