package com.example.cafe.gateway.filter;

import com.example.cafe.gateway.util.AuthUtils;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.util.List;
import java.util.Set;

/**
 * Kiểm tra trạng thái UP của service đích trong Eureka trước khi chuyển tiếp:
 * - Service tuỳ chọn (inventory-service, marketing-service, hr-service) không có instance UP -> 503 FEATURE_UNAVAILABLE.
 * - Service bắt buộc không có instance UP -> 503 SERVICE_UNAVAILABLE.
 */
@Component
public class ServiceAvailabilityFilter implements GlobalFilter, Ordered {

    public static final Set<String> OPTIONAL_SERVICES = Set.of(
            "inventory-service",
            "marketing-service",
            "hr-service"
    );

    private final DiscoveryClient discoveryClient;

    public ServiceAvailabilityFilter(DiscoveryClient discoveryClient) {
        this.discoveryClient = discoveryClient;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (exchange.getRequest().getMethod() == HttpMethod.OPTIONS) {
            return chain.filter(exchange);
        }
        Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
        if (route == null) {
            return chain.filter(exchange);
        }
        URI uri = route.getUri();
        if (uri == null || !"lb".equalsIgnoreCase(uri.getScheme())) {
            return chain.filter(exchange);
        }
        String serviceId = uri.getHost();
        if (serviceId == null || serviceId.isBlank()) {
            return chain.filter(exchange);
        }

        boolean hasInstance;
        try {
            List<ServiceInstance> instances = discoveryClient.getInstances(serviceId);
            hasInstance = instances != null && !instances.isEmpty();
        } catch (Exception ex) {
            hasInstance = false;
        }

        if (!hasInstance) {
            if (OPTIONAL_SERVICES.contains(serviceId)) {
                return AuthUtils.writeError(exchange, HttpStatus.SERVICE_UNAVAILABLE, "FEATURE_UNAVAILABLE",
                        "Tính năng chưa được kích hoạt trong phiên bản hiện tại");
            }
            return AuthUtils.writeError(exchange, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                    "Dịch vụ tạm thời không khả dụng");
        }

        return chain.filter(exchange);
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }
}
