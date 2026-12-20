package com.example.cafe.gateway.filter;

import com.example.cafe.gateway.util.Headers;
import com.example.cafe.gateway.config.CafeGatewayProperties;
import com.example.cafe.gateway.controller.SystemFeaturesController;
import com.example.cafe.gateway.util.AuthUtils;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JwtAuthFilterTest {
    private static final String SECRET = Base64.getEncoder()
            .encodeToString("gateway-unit-test-secret-key-2026-moc-cafe-system".getBytes(StandardCharsets.UTF_8));
    private static final String INTERNAL_SECRET = "test-internal-secret";

    private ReactiveStringRedisTemplate redis;
    private SystemFeaturesController featuresController;
    private SimpleMeterRegistry meterRegistry;
    private CafeGatewayProperties properties;
    private JwtAuthFilter filter;
    private SecretKey key;

    @BeforeEach
    void setUp() {
        redis = mock(ReactiveStringRedisTemplate.class);
        when(redis.hasKey(anyString())).thenReturn(Mono.just(false));

        featuresController = mock(SystemFeaturesController.class);
        when(featuresController.isMultiBranchEnabled()).thenReturn(false);

        meterRegistry = new SimpleMeterRegistry();
        properties = new CafeGatewayProperties();
        properties.setInternalSecret(INTERNAL_SECRET);

        filter = new JwtAuthFilter(redis, properties, featuresController, meterRegistry, SECRET);
        key = AuthUtils.getSigningKey(SECRET);
    }

    @Test
    void validatesJwtSecretAtStartup() {
        assertThrows(IllegalStateException.class, () -> AuthUtils.validateAndDecodeSecret(null));
        assertThrows(IllegalStateException.class, () -> AuthUtils.validateAndDecodeSecret("   "));
        assertThrows(IllegalStateException.class, () -> AuthUtils.validateAndDecodeSecret("CHANGE_ME"));
        assertThrows(IllegalStateException.class, () -> AuthUtils.validateAndDecodeSecret("short-secret-123"));
        assertDoesNotThrow(() -> AuthUtils.validateAndDecodeSecret(SECRET));
    }

    @Test
    void stripsSpoofedHeadersAndInjectsClaimsAndInternalSecret() {
        when(featuresController.isMultiBranchEnabled()).thenReturn(true);

        String token = Jwts.builder()
                .subject("15")
                .id("jti-123")
                .claim("role", "CASHIER")
                .claim("perms", List.of("PAYMENT_TAKE", "ORDER_CONFIRM"))
                .claim("branchId", 2)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        MockServerHttpRequest req = MockServerHttpRequest.get("/api/orders/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(Headers.USER_ID, "999")
                .header(Headers.USER_ROLE, "OWNER")
                .header(Headers.USER_PERMS, "CONFIG_MANAGE")
                .header(Headers.TABLE_ID, "88")
                .header(Headers.SESSION_ID, "spoofed")
                .header(Headers.INTERNAL_SECRET, "spoofed-secret")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(req);
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
        GatewayFilterChain chain = ex -> {
            forwarded.set(ex);
            return Mono.empty();
        };

        filter.filter(exchange, chain).block();

        assertNotNull(forwarded.get());
        HttpHeaders h = forwarded.get().getRequest().getHeaders();
        assertEquals("15", h.getFirst(Headers.USER_ID));
        assertEquals("CASHIER", h.getFirst(Headers.USER_ROLE));
        assertEquals("PAYMENT_TAKE,ORDER_CONFIRM", h.getFirst(Headers.USER_PERMS));
        assertEquals("2", h.getFirst(Headers.BRANCH_ID));
        assertEquals(INTERNAL_SECRET, h.getFirst(Headers.INTERNAL_SECRET));
        assertNull(h.getFirst(Headers.TABLE_ID));
        assertNull(h.getFirst(Headers.SESSION_ID));
    }

    @Test
    void forcesBranchIdToOneWhenMultiBranchDisabled() {
        when(featuresController.isMultiBranchEnabled()).thenReturn(false);

        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/products")
                        .header(Headers.BRANCH_ID, "3")
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            forwarded.set(ex);
            return Mono.empty();
        }).block();

        assertNotNull(forwarded.get());
        assertEquals("1", forwarded.get().getRequest().getHeaders().getFirst(Headers.BRANCH_ID));
        assertEquals(INTERNAL_SECRET, forwarded.get().getRequest().getHeaders().getFirst(Headers.INTERNAL_SECRET));
    }

    @Test
    void preservesClientBranchIdWhenMultiBranchEnabled() {
        when(featuresController.isMultiBranchEnabled()).thenReturn(true);

        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/products")
                        .header(Headers.BRANCH_ID, "3")
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            forwarded.set(ex);
            return Mono.empty();
        }).block();

        assertNotNull(forwarded.get());
        assertEquals("3", forwarded.get().getRequest().getHeaders().getFirst(Headers.BRANCH_ID));
    }

    @Test
    void missingBearerOnProtectedPathReturns401Unauthorized() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/users/me").build());

        filter.filter(exchange, ex -> Mono.empty()).block();

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        String body = exchange.getResponse().getBodyAsString().block();
        assertNotNull(body);
        assertTrue(body.contains("\"code\":\"UNAUTHORIZED\""));
    }

    @Test
    void expiredTokenReturns401TokenExpired() {
        String token = Jwts.builder()
                .subject("15")
                .id("jti-exp")
                .claim("role", "CUSTOMER")
                .claim("perms", List.of())
                .expiration(new Date(System.currentTimeMillis() - 10_000))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .build());

        filter.filter(exchange, ex -> Mono.empty()).block();

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        String body = exchange.getResponse().getBodyAsString().block();
        assertNotNull(body);
        assertTrue(body.contains("\"code\":\"TOKEN_EXPIRED\""));
    }

    @Test
    void wrongSignatureReturns401TokenInvalid() {
        SecretKey otherKey = Keys.hmacShaKeyFor(
                "another-completely-different-secret-key-at-least-32-bytes".getBytes(StandardCharsets.UTF_8));
        String token = Jwts.builder()
                .subject("15")
                .id("jti-bad-sig")
                .claim("role", "CUSTOMER")
                .claim("perms", List.of())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(otherKey, Jwts.SIG.HS256)
                .compact();

        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .build());

        filter.filter(exchange, ex -> Mono.empty()).block();

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        String body = exchange.getResponse().getBodyAsString().block();
        assertNotNull(body);
        assertTrue(body.contains("\"code\":\"TOKEN_INVALID\""));
    }

    @Test
    void noneAlgorithmTokenIsRejectedWith401TokenInvalid() {
        String header = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"1\",\"role\":\"OWNER\"}".getBytes(StandardCharsets.UTF_8));
        String unsignedToken = header + "." + payload + ".";

        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + unsignedToken)
                        .build());

        filter.filter(exchange, ex -> Mono.empty()).block();

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        String body = exchange.getResponse().getBodyAsString().block();
        assertNotNull(body);
        assertTrue(body.contains("\"code\":\"TOKEN_INVALID\""));
    }

    @Test
    void nonHs256AlgorithmIsRejectedWith401TokenInvalid() {
        SecretKey bigKey = Keys.hmacShaKeyFor(
                "a-very-long-64-byte-secret-key-for-testing-hs512-rejection-2026-moc-cafe".getBytes(StandardCharsets.UTF_8));
        JwtAuthFilter hs512Filter = new JwtAuthFilter(redis, properties, featuresController, meterRegistry,
                "a-very-long-64-byte-secret-key-for-testing-hs512-rejection-2026-moc-cafe");
        String token = Jwts.builder()
                .subject("15")
                .id("jti-512")
                .claim("role", "CUSTOMER")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(bigKey, Jwts.SIG.HS512)
                .compact();

        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .build());

        hs512Filter.filter(exchange, ex -> Mono.empty()).block();

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        String body = exchange.getResponse().getBodyAsString().block();
        assertNotNull(body);
        assertTrue(body.contains("\"code\":\"TOKEN_INVALID\""));
    }

    @Test
    void blacklistedJtiReturns401TokenInvalid() {
        when(redis.hasKey("jwt:bl:jti-revoked")).thenReturn(Mono.just(true));
        String token = Jwts.builder()
                .subject("15")
                .id("jti-revoked")
                .claim("role", "CUSTOMER")
                .claim("perms", List.of())
                .claim("branchId", 1)
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .build());

        filter.filter(exchange, ex -> Mono.empty()).block();

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        String body = exchange.getResponse().getBodyAsString().block();
        assertNotNull(body);
        assertTrue(body.contains("\"code\":\"TOKEN_INVALID\""));
        assertTrue(body.contains("\"fieldErrors\":[]"));
    }

    @Test
    void missingGuestSessionReturns401TokenInvalid() {
        when(redis.hasKey("guest:session:sess-gone")).thenReturn(Mono.just(false));
        String token = Jwts.builder()
                .subject("0")
                .id("jti-guest")
                .claim("role", "GUEST")
                .claim("perms", List.of())
                .claim("branchId", 1)
                .claim("tableId", 3)
                .claim("sessionId", "sess-gone")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/cart")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .build());

        filter.filter(exchange, ex -> Mono.empty()).block();

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        String body = exchange.getResponse().getBodyAsString().block();
        assertNotNull(body);
        assertTrue(body.contains("\"code\":\"TOKEN_INVALID\""));
    }

    @Test
    void activeGuestSessionIsAllowedAndHeadersInjected() {
        when(redis.hasKey("guest:session:sess-ok")).thenReturn(Mono.just(true));
        String token = Jwts.builder()
                .subject("0")
                .id("jti-guest-ok")
                .claim("role", "GUEST")
                .claim("perms", List.of())
                .claim("branchId", 1)
                .claim("tableId", 5)
                .claim("sessionId", "sess-ok")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/cart")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            forwarded.set(ex);
            return Mono.empty();
        }).block();

        assertNotNull(forwarded.get());
        HttpHeaders h = forwarded.get().getRequest().getHeaders();
        assertEquals("0", h.getFirst(Headers.USER_ID));
        assertEquals("GUEST", h.getFirst(Headers.USER_ROLE));
        assertEquals("5", h.getFirst(Headers.TABLE_ID));
        assertEquals("sess-ok", h.getFirst(Headers.SESSION_ID));
        assertEquals(INTERNAL_SECRET, h.getFirst(Headers.INTERNAL_SECRET));
    }

    @Test
    void redisFailureFailsOpenAndIncrementsMetric() {
        when(redis.hasKey(anyString())).thenReturn(Mono.error(new RuntimeException("Redis connection refused")));
        String token = Jwts.builder()
                .subject("22")
                .id("jti-failopen")
                .claim("role", "CUSTOMER")
                .claim("perms", List.of())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/orders/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            forwarded.set(ex);
            return Mono.empty();
        }).block();

        assertNotNull(forwarded.get());
        assertEquals("22", forwarded.get().getRequest().getHeaders().getFirst(Headers.USER_ID));
        assertEquals(1.0, meterRegistry.counter(JwtAuthFilter.REDIS_FAILOPEN_METRIC).count());
    }

    @Test
    void publicPathsAllowAnonymousAndForwardValidIdentity() {
        // Anonymous ewallet callback & group-order stream
        for (MockServerHttpRequest req : List.of(
                MockServerHttpRequest.post("/api/payments/ewallet/callback").build(),
                MockServerHttpRequest.get("/api/group-orders/GRP123").build(),
                MockServerHttpRequest.post("/api/group-orders/GRP123/join").build(),
                MockServerHttpRequest.get("/api/group-orders/GRP123/stream").build()
        )) {
            MockServerWebExchange ex = MockServerWebExchange.from(req);
            AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
            filter.filter(ex, chainEx -> {
                forwarded.set(chainEx);
                return Mono.empty();
            }).block();
            assertNotNull(forwarded.get(), "Expected public path to forward: " + req.getPath());
            assertEquals(INTERNAL_SECRET, forwarded.get().getRequest().getHeaders().getFirst(Headers.INTERNAL_SECRET));
            assertEquals("1", forwarded.get().getRequest().getHeaders().getFirst(Headers.BRANCH_ID));
        }

        // Public path with invalid token still succeeds as anonymous
        MockServerWebExchange exBadToken = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token")
                        .build());
        AtomicReference<ServerWebExchange> forwardedAnon = new AtomicReference<>();
        filter.filter(exBadToken, chainEx -> {
            forwardedAnon.set(chainEx);
            return Mono.empty();
        }).block();
        assertNotNull(forwardedAnon.get());
        assertNull(forwardedAnon.get().getRequest().getHeaders().getFirst(Headers.USER_ID));
    }
}
