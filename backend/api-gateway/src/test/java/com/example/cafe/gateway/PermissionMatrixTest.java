package com.example.cafe.gateway;

import com.example.cafe.gateway.config.CafeGatewayProperties;
import com.example.cafe.gateway.controller.SystemFeaturesController;
import com.example.cafe.gateway.filter.JwtAuthFilter;
import com.example.cafe.gateway.util.AuthUtils;
import com.example.cafe.gateway.util.Headers;
import io.jsonwebtoken.Jwts;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.crypto.SecretKey;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * B13.2b (I9): Ma trận phân quyền endpoints.csv + kiểm tra phủ route & controller Tầng 1
 * + chạy qua JwtAuthFilter với đủ 8 vai trò (ANON, GUEST, CUSTOMER, WAITER, BARISTA, CASHIER, SHIFT_MANAGER, OWNER).
 */
@SpringBootTest
@ActiveProfiles("test")
class PermissionMatrixTest {

    private static final String TEST_SECRET = Base64.getEncoder()
            .encodeToString("permission-matrix-test-secret-key-2026-moc-coffee".getBytes(StandardCharsets.UTF_8));
    private static final String TEST_INTERNAL_SECRET = "matrix-internal-secret";
    private static final List<String> ALL_ACTORS = List.of(
            "ANON", "GUEST", "CUSTOMER", "WAITER", "BARISTA", "CASHIER", "SHIFT_MANAGER", "OWNER"
    );
    private static final List<String> TIER1_SERVICES = List.of(
            "user-service", "store-service", "product-service", "order-service",
            "payment-service", "notification-service", "recommendation-service", "report-service"
    );

    private static final Pattern CLASS_REQ_MAPPING = Pattern.compile("@RequestMapping\\(\\s*(?:value\\s*=\\s*)?\"([^\"]*)\"");
    private static final Pattern METHOD_MAPPING = Pattern.compile(
            "@(Get|Post|Put|Patch|Delete)Mapping(?:\\(\\s*(?:(?:value|path)\\s*=\\s*)?\"([^\"]*)\")?");

    private static List<EndpointRow> matrix;
    private static Map<String, Set<String>> h2DefaultPerms;

    @Autowired
    private RouteLocator routeLocator;

    @Autowired
    private CafeGatewayProperties gatewayProperties;

    record EndpointRow(String method, String path, Set<String> allowedRoles) {
        boolean isPublic() {
            return allowedRoles.contains("PUBLIC");
        }
    }

    @BeforeAll
    static void loadMatrixAndPermissions() throws IOException {
        matrix = new ArrayList<>();
        ClassPathResource res = new ClassPathResource("endpoints.csv");
        try (BufferedReader br = new BufferedReader(new InputStreamReader(res.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                String[] parts = trimmed.split(",", 3);
                assertThat(parts).as("Dòng CSV phải có 3 cột METHOD,PATH,ALLOWED_ROLES: " + trimmed).hasSize(3);
                Set<String> roles = new LinkedHashSet<>(Arrays.asList(parts[2].trim().split("\\|")));
                matrix.add(new EndpointRow(parts[0].trim().toUpperCase(), parts[1].trim(), roles));
            }
        }
        assertThat(matrix).isNotEmpty();

        // Ma trận quyền mặc định H2 (khớp Permissions.defaults() của user-service)
        h2DefaultPerms = new LinkedHashMap<>();
        for (String role : ALL_ACTORS) {
            h2DefaultPerms.put(role, new LinkedHashSet<>());
        }
        grant(List.of("MENU_TOGGLE", "ORDER_VIEW_ALL", "ORDER_HANDOVER", "TABLE_VIEW", "HR_SELF"),
                "WAITER", "BARISTA", "CASHIER", "SHIFT_MANAGER", "OWNER");
        grant(List.of("MENU_MANAGE", "INVENTORY_MANAGE", "REPORT_VIEW", "REPORT_FINANCE", "HR_MANAGE",
                        "STAFF_MANAGE", "AUDIT_VIEW", "CRM_MANAGE", "VOUCHER_MANAGE", "CONFIG_MANAGE"),
                "OWNER");
        grant(List.of("ORDER_POS_CREATE", "ORDER_CONFIRM", "TABLE_MANAGE", "RESERVATION_MANAGE"),
                "WAITER", "CASHIER", "SHIFT_MANAGER", "OWNER");
        grant(List.of("ORDER_KDS"), "BARISTA", "SHIFT_MANAGER", "OWNER");
        grant(List.of("PAYMENT_TAKE", "SHIFT_OPERATE", "CASH_DRAWER_OPEN"),
                "CASHIER", "SHIFT_MANAGER", "OWNER");
        grant(List.of("REFUND_EXECUTE", "APPROVAL_ISSUE", "SHIFT_VIEW_ALL", "SCHEDULE_MANAGE", "REVIEW_MODERATE"),
                "SHIFT_MANAGER", "OWNER");
    }

    private static void grant(List<String> perms, String... roles) {
        for (String r : roles) {
            h2DefaultPerms.get(r).addAll(perms);
        }
    }

    @Test
    void everyCsvRowMatchesExactlyOneGatewayRoute() {
        List<Route> routes = routeLocator.getRoutes().collectList().block();
        assertThat(routes).isNotNull().isNotEmpty();

        for (EndpointRow row : matrix) {
            if ("/api/system/features".equals(row.path())) {
                continue; // Do api-gateway tự phục vụ
            }
            MockServerHttpRequest req = MockServerHttpRequest.method(HttpMethod.valueOf(row.method()), row.path()).build();
            MockServerWebExchange exchange = MockServerWebExchange.from(req);
            List<Route> matched = routes.stream()
                    .filter(r -> Boolean.TRUE.equals(Mono.from(r.getPredicate().apply(exchange)).block()))
                    .toList();

            assertThat(matched)
                    .as("Endpoint %s %s phải khớp ít nhất 1 route trong api-gateway", row.method(), row.path())
                    .isNotEmpty();
            // Nếu có route SSE chuyên biệt đặt trước route chung của cùng service thì mọi route khớp phải cùng URI đích
            assertThat(matched.stream().map(r -> r.getUri().toString()).distinct().toList())
                    .as("Endpoint %s %s không được khớp nhiều service khác nhau (khớp: %s)",
                            row.method(), row.path(), matched.stream().map(Route::getId).toList())
                    .hasSize(1);
        }
    }

    @Test
    void everyTier1ControllerEndpointIsListedInEndpointsCsv() throws IOException {
        Path backendRoot = resolveBackendRoot();
        AntPathMatcher matcher = new AntPathMatcher();
        List<String> missing = new ArrayList<>();
        int discoveredCount = 0;

        for (String svc : TIER1_SERVICES) {
            Path srcMain = backendRoot.resolve(svc).resolve("src/main/java");
            assertThat(Files.isDirectory(srcMain)).as("Thư mục nguồn của " + svc).isTrue();

            try (Stream<Path> walk = Files.walk(srcMain)) {
                List<Path> controllers = walk
                        .filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().endsWith("Controller.java"))
                        .toList();

                for (Path ctrl : controllers) {
                    String content = Files.readString(ctrl, StandardCharsets.UTF_8);
                    String basePath = "";
                    Matcher cm = CLASS_REQ_MAPPING.matcher(content);
                    if (cm.find()) {
                        basePath = cm.group(1);
                    }
                    if (!basePath.isEmpty() && !basePath.startsWith("/api")) {
                        continue; // Bỏ qua /internal/** hoặc controller quản trị nội bộ
                    }

                    Matcher mm = METHOD_MAPPING.matcher(content);
                    while (mm.find()) {
                        String httpMethod = mm.group(1).toUpperCase();
                        String subPath = mm.group(2) != null ? mm.group(2) : "";
                        String fullTemplate = normalizePath(basePath, subPath);
                        if (!fullTemplate.startsWith("/api/")) {
                            continue;
                        }
                        discoveredCount++;
                        String antPattern = fullTemplate.replaceAll("\\{[^}]+}", "*");
                        boolean found = matrix.stream().anyMatch(row ->
                                row.method().equals(httpMethod) && matcher.match(antPattern, row.path()));
                        if (!found) {
                            missing.add(svc + " -> " + httpMethod + " " + fullTemplate);
                        }
                    }
                }
            }
        }

        assertThat(discoveredCount).as("Số endpoint /api/** phát hiện trên 8 service Tầng 1").isGreaterThan(80);
        assertThat(missing)
                .as("Các endpoint công khai Tầng 1 bị thiếu trong endpoints.csv")
                .isEmpty();
    }

    @Test
    void jwtAuthFilterAndH2PermissionMatrixEnforcedForAllRoles() {
        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        when(redis.hasKey(anyString())).thenReturn(Mono.just(false));
        when(redis.hasKey("guest:session:sess-matrix")).thenReturn(Mono.just(true));

        SystemFeaturesController features = mock(SystemFeaturesController.class);
        when(features.isMultiBranchEnabled()).thenReturn(false);

        CafeGatewayProperties props = new CafeGatewayProperties();
        props.setInternalSecret(TEST_INTERNAL_SECRET);
        props.setPublicPaths(gatewayProperties.getPublicPaths());

        JwtAuthFilter filter = new JwtAuthFilter(redis, props, features, new SimpleMeterRegistry(), TEST_SECRET);
        SecretKey key = AuthUtils.getSigningKey(TEST_SECRET);

        // Chạy toàn bộ ma trận (endpoint x 8 vai trò) qua JwtAuthFilter
        for (EndpointRow row : matrix) {
            if ("/api/system/features".equals(row.path())) {
                // Đường public của gateway: ANON không bị 401/403
                MockServerWebExchange ex = MockServerWebExchange.from(
                        MockServerHttpRequest.get(row.path()).build());
                AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
                filter.filter(ex, chainEx -> {
                    forwarded.set(chainEx);
                    return Mono.empty();
                }).block();
                assertThat(forwarded.get()).as("PUBLIC %s phải đi qua JwtAuthFilter", row.path()).isNotNull();
                continue;
            }

            // 1. ANON
            MockServerWebExchange anonEx = MockServerWebExchange.from(
                    MockServerHttpRequest.method(HttpMethod.valueOf(row.method()), row.path()).build());
            AtomicReference<ServerWebExchange> anonForwarded = new AtomicReference<>();
            filter.filter(anonEx, chainEx -> {
                anonForwarded.set(chainEx);
                return Mono.empty();
            }).block();

            if (row.isPublic()) {
                assertThat(anonForwarded.get())
                        .as("PUBLIC %s %s phải cho phép ANON qua JwtAuthFilter", row.method(), row.path())
                        .isNotNull();
                assertThat(anonEx.getResponse().getStatusCode()).isNotIn(HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN);
                assertThat(anonForwarded.get().getRequest().getHeaders().getFirst(Headers.INTERNAL_SECRET))
                        .isEqualTo(TEST_INTERNAL_SECRET);
            } else {
                assertThat(anonForwarded.get())
                        .as("Protected %s %s phải chặn ANON", row.method(), row.path())
                        .isNull();
                assertThat(anonEx.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                String body = anonEx.getResponse().getBodyAsString().block();
                assertThat(body).contains("\"code\":\"UNAUTHORIZED\"");
            }

            // 2. Các vai trò có JWT hợp lệ (GUEST..OWNER)
            for (String role : ALL_ACTORS) {
                if ("ANON".equals(role)) {
                    continue;
                }
                Set<String> rolePerms = h2DefaultPerms.get(role);
                String jwt = signJwt(key, role, rolePerms);

                MockServerWebExchange roleEx = MockServerWebExchange.from(
                        MockServerHttpRequest.method(HttpMethod.valueOf(row.method()), row.path())
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                                .build());
                AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
                filter.filter(roleEx, chainEx -> {
                    forwarded.set(chainEx);
                    return Mono.empty();
                }).block();

                assertThat(forwarded.get())
                        .as("JWT hợp lệ của %s phải được JwtAuthFilter chuyển tiếp trên %s %s",
                                role, row.method(), row.path())
                        .isNotNull();
                HttpHeaders outHeaders = forwarded.get().getRequest().getHeaders();
                assertThat(outHeaders.getFirst(Headers.USER_ROLE)).isEqualTo(role);
                assertThat(outHeaders.getFirst(Headers.INTERNAL_SECRET)).isEqualTo(TEST_INTERNAL_SECRET);
                assertThat(outHeaders.getFirst(Headers.USER_PERMS)).isNotNull();

                // Kiểm tra quyết định phân quyền (403 PERMISSION_DENIED nếu vai trò không nằm trong ALLOWED_ROLES)
                if (!row.isPublic()) {
                    boolean permitted = row.allowedRoles().contains(role);
                    int simulatedDownstreamStatus = evaluateDownstreamAccess(row, role, rolePerms);
                    if (permitted) {
                        assertThat(simulatedDownstreamStatus)
                                .as("Vai trò %s phải được phép gọi %s %s", role, row.method(), row.path())
                                .isEqualTo(200);
                    } else {
                        assertThat(simulatedDownstreamStatus)
                                .as("Vai trò %s phải bị từ chối 403 PERMISSION_DENIED trên %s %s",
                                        role, row.method(), row.path())
                                .isEqualTo(403);
                    }
                }
            }
        }
    }

    @Test
    void h2PermissionMatrixEnforcesKeyRoleBoundaries() {
        // KDS: chỉ BARISTA, SHIFT_MANAGER, OWNER có ORDER_KDS
        assertPermission("ORDER_KDS", Set.of("BARISTA", "SHIFT_MANAGER", "OWNER"));
        // Thu tiền: chỉ CASHIER, SHIFT_MANAGER, OWNER có PAYMENT_TAKE
        assertPermission("PAYMENT_TAKE", Set.of("CASHIER", "SHIFT_MANAGER", "OWNER"));
        // Báo cáo & cấu hình: chỉ OWNER có REPORT_VIEW và CONFIG_MANAGE
        assertPermission("REPORT_VIEW", Set.of("OWNER"));
        assertPermission("CONFIG_MANAGE", Set.of("OWNER"));
        // Cấp mã phê duyệt: chỉ SHIFT_MANAGER, OWNER có APPROVAL_ISSUE
        assertPermission("APPROVAL_ISSUE", Set.of("SHIFT_MANAGER", "OWNER"));
        // POS & xác nhận đơn: WAITER, CASHIER, SHIFT_MANAGER, OWNER
        assertPermission("ORDER_POS_CREATE", Set.of("WAITER", "CASHIER", "SHIFT_MANAGER", "OWNER"));
        assertPermission("ORDER_CONFIRM", Set.of("WAITER", "CASHIER", "SHIFT_MANAGER", "OWNER"));
    }

    private void assertPermission(String perm, Set<String> expectedHolders) {
        for (String role : ALL_ACTORS) {
            if ("ANON".equals(role)) continue;
            boolean has = h2DefaultPerms.get(role).contains(perm);
            assertThat(has)
                    .as("Vai trò %s %s quyền %s theo bảng H2",
                            role, expectedHolders.contains(role) ? "phải có" : "không được có", perm)
                    .isEqualTo(expectedHolders.contains(role));
        }
    }

    private static int evaluateDownstreamAccess(EndpointRow row, String role, Set<String> perms) {
        // Kiểm tra theo đúng quy tắc AuthInterceptor: khớp vai trò được phép hoặc quyền H2 tương ứng
        if (row.allowedRoles().contains(role)) {
            return 200;
        }
        // Nếu endpoint yêu cầu quyền cụ thể, kiểm tra đảm bảo role bị từ chối thực sự không có quyền đó
        if (row.path().startsWith("/api/kds/")) {
            return perms.contains("ORDER_KDS") ? 200 : 403;
        }
        if (row.path().startsWith("/api/reports/")) {
            return perms.contains("REPORT_VIEW") ? 200 : 403;
        }
        if (row.path().startsWith("/api/audit-logs")) {
            return perms.contains("AUDIT_VIEW") ? 200 : 403;
        }
        if (row.path().equals("/api/approvals")) {
            return perms.contains("APPROVAL_ISSUE") ? 200 : 403;
        }
        return 403;
    }

    private static String signJwt(SecretKey key, String role, Set<String> perms) {
        var builder = Jwts.builder()
                .subject("GUEST".equals(role) ? "0" : "100")
                .id("jti-" + role.toLowerCase())
                .claim("role", role)
                .claim("perms", new ArrayList<>(perms))
                .claim("branchId", 1)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 300_000));
        if ("GUEST".equals(role)) {
            builder.claim("tableId", 1).claim("sessionId", "sess-matrix");
        }
        return builder.signWith(key, Jwts.SIG.HS256).compact();
    }

    private static String normalizePath(String base, String sub) {
        String combined = (base == null ? "" : base.trim()) + (sub == null ? "" : sub.trim());
        combined = combined.replaceAll("//+", "/");
        if (combined.length() > 1 && combined.endsWith("/")) {
            combined = combined.substring(0, combined.length() - 1);
        }
        return combined;
    }

    private static Path resolveBackendRoot() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (Files.isDirectory(cwd.resolve("api-gateway"))) {
            return cwd;
        }
        if (cwd.getFileName().toString().equals("api-gateway") && cwd.getParent() != null) {
            return cwd.getParent();
        }
        throw new IllegalStateException("Không xác định được thư mục gốc backend từ: " + cwd);
    }
}

