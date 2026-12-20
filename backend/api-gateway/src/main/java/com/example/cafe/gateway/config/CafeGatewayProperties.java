package com.example.cafe.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@ConfigurationProperties(prefix = "gateway")
public class CafeGatewayProperties {

    public static final List<String> DEFAULT_PUBLIC_PATHS = List.of(
            "GET /api/system/features",
            "POST /api/auth/register",
            "POST /api/auth/login",
            "POST /api/auth/guest",
            "POST /api/auth/refresh",
            "GET /api/categories",
            "GET /api/categories/**",
            "GET /api/products",
            "GET /api/products/**",
            "GET /api/recommendations/popular",
            "GET /api/recommendations/similar/**",
            "GET /api/quiz/questions",
            "POST /api/quiz/evaluate",
            "GET /api/store/branches",
            "GET /api/store/branches/**",
            "GET /api/store/pickup-slots",
            "GET /api/store/delivery-quote",
            "GET /api/store/tables/by-token/**",
            "POST /api/payments/ewallet/callback",
            "POST /api/payments/mock/vietqr/**",
            "POST /api/payments/mock/ewallet/**",
            "GET /api/reviews",
            "GET /api/reviews/**",
            "GET /api/group-orders/*",
            "POST /api/group-orders/*/join",
            "POST /api/group-orders/*/items",
            "PUT /api/group-orders/*/items/*",
            "DELETE /api/group-orders/*/items/*",
            "GET /api/group-orders/*/stream"
    );

    private String internalSecret = "dev-internal-secret-change-me";
    private List<String> publicPaths = new ArrayList<>(DEFAULT_PUBLIC_PATHS);

    public String getInternalSecret() {
        return internalSecret;
    }

    public void setInternalSecret(String internalSecret) {
        this.internalSecret = internalSecret;
    }

    public List<String> getPublicPaths() {
        return publicPaths;
    }

    public void setPublicPaths(List<String> publicPaths) {
        this.publicPaths = publicPaths;
    }
}
