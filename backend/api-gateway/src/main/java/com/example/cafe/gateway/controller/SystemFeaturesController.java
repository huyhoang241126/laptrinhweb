package com.example.cafe.gateway.controller;

import com.example.cafe.gateway.util.AuthUtils;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

@RestController
public class SystemFeaturesController {
    private static final long CACHE_MILLIS = 10_000L;

    public static final List<String> ALL_SERVICES = List.of(
            "eureka-server",
            "api-gateway",
            "user-service",
            "store-service",
            "product-service",
            "order-service",
            "payment-service",
            "notification-service",
            "recommendation-service",
            "report-service",
            "inventory-service",
            "marketing-service",
            "hr-service"
    );

    public static final List<String> ALL_FEATURE_FLAGS = List.of(
            "kds",
            "payments",
            "refunds",
            "shifts",
            "delivery",
            "inventory",
            "loyalty",
            "vouchers",
            "reviews",
            "crm",
            "reports",
            "finance",
            "audit",
            "hr",
            "groupOrder",
            "quiz",
            "reservations",
            "multiBranch"
    );

    public record SystemFeatures(Map<String, String> services, Map<String, Boolean> features, String time) {}
    private record Cached(SystemFeatures value, Instant expiresAt) {}

    private final DiscoveryClient discoveryClient;
    private final AtomicReference<Cached> cache = new AtomicReference<>();

    public SystemFeaturesController(DiscoveryClient discoveryClient) {
        this.discoveryClient = discoveryClient;
    }

    @GetMapping("/api/system/features")
    public Mono<SystemFeatures> features() {
        return Mono.just(getCachedOrCompute());
    }

    public SystemFeatures getCachedOrCompute() {
        Instant now = Instant.now();
        Cached current = cache.get();
        if (current != null && now.isBefore(current.expiresAt())) {
            return current.value();
        }
        SystemFeatures fresh = compute();
        cache.set(new Cached(fresh, now.plusMillis(CACHE_MILLIS)));
        return fresh;
    }

    public boolean isMultiBranchEnabled() {
        Boolean flag = getCachedOrCompute().features().get("multiBranch");
        return Boolean.TRUE.equals(flag);
    }

    private SystemFeatures compute() {
        Map<String, String> services = new LinkedHashMap<>();
        Set<String> advertised = new HashSet<>();
        Set<String> reportAdvertised = new HashSet<>();
        boolean anyDownstreamUp = false;

        for (String svc : ALL_SERVICES) {
            if ("api-gateway".equals(svc)) {
                services.put(svc, "UP");
                continue;
            }
            if ("eureka-server".equals(svc)) {
                // Placeholder; resolved after checking registry
                services.put(svc, "DOWN");
                continue;
            }

            List<ServiceInstance> instances = safeGetInstances(svc);
            boolean up = !instances.isEmpty();
            services.put(svc, up ? "UP" : "DOWN");
            if (up) {
                anyDownstreamUp = true;
                for (ServiceInstance inst : instances) {
                    collectFeatures(inst, advertised);
                    if ("report-service".equals(svc)) {
                        collectFeatures(inst, reportAdvertised);
                    }
                }
            }
        }

        boolean eurekaUp = !safeGetInstances("eureka-server").isEmpty()
                || anyDownstreamUp
                || !safeGetServices().isEmpty();
        services.put("eureka-server", eurekaUp ? "UP" : "DOWN");

        boolean inventoryUp = "UP".equals(services.get("inventory-service"));
        Map<String, Boolean> features = new LinkedHashMap<>();
        for (String flag : ALL_FEATURE_FLAGS) {
            if ("finance".equals(flag)) {
                features.put(flag, reportAdvertised.contains("finance") && inventoryUp);
            } else {
                features.put(flag, advertised.contains(flag));
            }
        }

        String time = OffsetDateTime.now(AuthUtils.VN).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        return new SystemFeatures(services, features, time);
    }

    private void collectFeatures(ServiceInstance inst, Set<String> target) {
        Map<String, String> meta = inst.getMetadata();
        if (meta == null) {
            return;
        }
        String csv = meta.get("features");
        if (csv == null || csv.isBlank()) {
            return;
        }
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                target.add(trimmed);
            }
        }
    }

    private List<ServiceInstance> safeGetInstances(String serviceId) {
        try {
            List<ServiceInstance> list = discoveryClient.getInstances(serviceId);
            return list != null ? list : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private List<String> safeGetServices() {
        try {
            List<String> list = discoveryClient.getServices();
            return list != null ? list : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }
}
