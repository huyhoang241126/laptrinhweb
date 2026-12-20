package com.example.cafe.gateway.filter;

import com.example.cafe.gateway.util.AuthUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Chặn /internal/** và /actuator/** từ ngoài (ngoại trừ /actuator/health/**, /actuator/info, /actuator/metrics)
 * bằng 404 NOT_FOUND.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class FeatureUnavailableFilter implements WebFilter {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (exchange.getRequest().getMethod() == HttpMethod.OPTIONS) {
            return chain.filter(exchange);
        }
        String path = exchange.getRequest().getURI().getPath();
        if (isInternalPath(path) || isBlockedActuatorPath(path)) {
            return AuthUtils.writeError(exchange, HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài nguyên");
        }
        return chain.filter(exchange);
    }

    public static boolean isInternalPath(String path) {
        if (path == null) {
            return false;
        }
        return path.equals("/internal") || path.startsWith("/internal/") || path.contains("/internal/");
    }

    public static boolean isBlockedActuatorPath(String path) {
        if (path == null) {
            return false;
        }
        if (!path.equals("/actuator") && !path.startsWith("/actuator/")) {
            return false;
        }
        if (path.equals("/actuator/health") || path.startsWith("/actuator/health/")) {
            return false;
        }
        if (path.equals("/actuator/info") || path.equals("/actuator/metrics") || path.startsWith("/actuator/metrics/")) {
            return false;
        }
        return true;
    }
}
