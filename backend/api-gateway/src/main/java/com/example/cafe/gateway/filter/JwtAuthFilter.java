package com.example.cafe.gateway.filter;

import com.example.cafe.gateway.util.Headers;
import com.example.cafe.gateway.config.CafeGatewayProperties;
import com.example.cafe.gateway.controller.SystemFeaturesController;
import com.example.cafe.gateway.util.AuthUtils;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.crypto.SecretKey;
import java.util.List;
import java.util.stream.Collectors;

@Component
public class JwtAuthFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthFilter.class);
    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    public static final String BLACKLIST_PREFIX = "jwt:bl:";
    public static final String GUEST_SESSION_PREFIX = "guest:session:";
    public static final String REDIS_FAILOPEN_METRIC = "gateway_redis_failopen";
    public static final long CLOCK_SKEW_SECONDS = 5L;

    private final ReactiveStringRedisTemplate redisTemplate;
    private final SecretKey signingKey;
    private final CafeGatewayProperties properties;
    private final SystemFeaturesController featuresController;
    private final Counter redisFailOpenCounter;

    public JwtAuthFilter(ReactiveStringRedisTemplate redisTemplate,
                         CafeGatewayProperties properties,
                         SystemFeaturesController featuresController,
                         MeterRegistry meterRegistry,
                         @Value("${jwt.secret:}") String jwtSecret) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.featuresController = featuresController;
        this.signingKey = AuthUtils.getSigningKey(jwtSecret);
        this.redisFailOpenCounter = Counter.builder(REDIS_FAILOPEN_METRIC)
                .description("Number of times API Gateway failed open due to Redis errors")
                .register(meterRegistry);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        if (request.getMethod() == HttpMethod.OPTIONS) {
            return chain.filter(exchange);
        }

        String path = request.getURI().getPath();
        String clientBranch = request.getHeaders().getFirst(Headers.BRANCH_ID);
        boolean multiBranch = featuresController.isMultiBranchEnabled();

        // Step 1: Strip spoofed headers from client
        ServerHttpRequest.Builder reqBuilder = request.mutate().headers(h -> {
            List<String> toRemove = h.keySet().stream()
                    .filter(k -> k.toLowerCase().startsWith("x-user-"))
                    .toList();
            toRemove.forEach(h::remove);
            h.remove(Headers.BRANCH_ID);
            h.remove(Headers.TABLE_ID);
            h.remove(Headers.SESSION_ID);
            h.remove(Headers.INTERNAL_SECRET);
        });

        boolean isPublic = isPublicPath(request.getMethod(), path);
        String authHeader = request.getHeaders().getFirst("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            if (isPublic) {
                return forwardAnonymous(exchange, chain, reqBuilder, clientBranch, multiBranch);
            }
            return AuthUtils.writeError(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
                    "Vui lòng đăng nhập để tiếp tục");
        }

        String token = authHeader.substring(7).trim();
        Jws<Claims> jws;
        try {
            jws = Jwts.parser()
                    .verifyWith(signingKey)
                    .clockSkewSeconds(CLOCK_SKEW_SECONDS)
                    .build()
                    .parseSignedClaims(token);
        } catch (ExpiredJwtException ex) {
            if (isPublic) {
                return forwardAnonymous(exchange, chain, reqBuilder, clientBranch, multiBranch);
            }
            return AuthUtils.writeError(exchange, HttpStatus.UNAUTHORIZED, "TOKEN_EXPIRED",
                    "Phiên đăng nhập đã hết hạn");
        } catch (JwtException | IllegalArgumentException ex) {
            if (isPublic) {
                return forwardAnonymous(exchange, chain, reqBuilder, clientBranch, multiBranch);
            }
            return AuthUtils.writeError(exchange, HttpStatus.UNAUTHORIZED, "TOKEN_INVALID",
                    "Token không hợp lệ");
        }

        // Only accept HS256 (reject none and any other algorithm)
        String alg = jws.getHeader().getAlgorithm();
        if (!"HS256".equals(alg)) {
            if (isPublic) {
                return forwardAnonymous(exchange, chain, reqBuilder, clientBranch, multiBranch);
            }
            return AuthUtils.writeError(exchange, HttpStatus.UNAUTHORIZED, "TOKEN_INVALID",
                    "Thuật toán token không được hỗ trợ");
        }

        Claims claims = jws.getPayload();
        String userId = claims.getSubject();
        String role = claims.get("role", String.class);
        if (userId == null || userId.isBlank() || role == null || role.isBlank()) {
            if (isPublic) {
                return forwardAnonymous(exchange, chain, reqBuilder, clientBranch, multiBranch);
            }
            return AuthUtils.writeError(exchange, HttpStatus.UNAUTHORIZED, "TOKEN_INVALID",
                    "Token không hợp lệ");
        }

        boolean isGuest = "GUEST".equalsIgnoreCase(role);
        String sessionId = claims.get("sessionId", String.class);
        if (isGuest && (sessionId == null || sessionId.isBlank())) {
            if (isPublic) {
                return forwardAnonymous(exchange, chain, reqBuilder, clientBranch, multiBranch);
            }
            return AuthUtils.writeError(exchange, HttpStatus.UNAUTHORIZED, "TOKEN_INVALID",
                    "Phiên bàn không hợp lệ");
        }

        String jti = claims.getId();
        Mono<Boolean> blacklistedMono = (jti == null || jti.isBlank())
                ? Mono.just(false)
                : redisTemplate.hasKey(BLACKLIST_PREFIX + jti).defaultIfEmpty(false);

        Mono<Boolean> guestSessionValidMono = !isGuest
                ? Mono.just(true)
                : redisTemplate.hasKey(GUEST_SESSION_PREFIX + sessionId).defaultIfEmpty(false);

        return Mono.zip(blacklistedMono, guestSessionValidMono)
                .map(tuple -> {
                    if (Boolean.TRUE.equals(tuple.getT1())) {
                        return RedisCheckResult.BLACKLISTED;
                    }
                    if (!Boolean.TRUE.equals(tuple.getT2())) {
                        return RedisCheckResult.GUEST_SESSION_MISSING;
                    }
                    return RedisCheckResult.VALID;
                })
                .onErrorResume(ex -> {
                    log.warn("Redis unavailable during JWT check (fail-open): {}", ex.getMessage());
                    redisFailOpenCounter.increment();
                    return Mono.just(RedisCheckResult.VALID);
                })
                .flatMap(result -> {
                    if (result != RedisCheckResult.VALID) {
                        if (isPublic) {
                            return forwardAnonymous(exchange, chain, reqBuilder, clientBranch, multiBranch);
                        }
                        String msg = result == RedisCheckResult.BLACKLISTED
                                ? "Token đã bị thu hồi"
                                : "Phiên bàn đã đóng";
                        return AuthUtils.writeError(exchange, HttpStatus.UNAUTHORIZED, "TOKEN_INVALID", msg);
                    }

                    @SuppressWarnings("unchecked")
                    List<Object> rawPerms = claims.get("perms", List.class);
                    String permsCsv = rawPerms == null ? "" : rawPerms.stream()
                            .map(String::valueOf)
                            .collect(Collectors.joining(","));

                    Number branchNum = claims.get("branchId", Number.class);
                    String resolvedBranch = resolveBranchId(clientBranch, branchNum, multiBranch);
                    Number tableNum = claims.get("tableId", Number.class);

                    exchange.getAttributes().put("userId", userId);
                    reqBuilder.header(Headers.USER_ID, userId);
                    reqBuilder.header(Headers.USER_ROLE, role);
                    reqBuilder.header(Headers.USER_PERMS, permsCsv);
                    reqBuilder.header(Headers.BRANCH_ID, resolvedBranch);
                    reqBuilder.header(Headers.INTERNAL_SECRET, properties.getInternalSecret());
                    if (tableNum != null) {
                        reqBuilder.header(Headers.TABLE_ID, String.valueOf(tableNum.longValue()));
                    }
                    if (sessionId != null && !sessionId.isBlank()) {
                        reqBuilder.header(Headers.SESSION_ID, sessionId);
                    }
                    return chain.filter(exchange.mutate().request(reqBuilder.build()).build());
                });
    }

    private Mono<Void> forwardAnonymous(ServerWebExchange exchange,
                                        GatewayFilterChain chain,
                                        ServerHttpRequest.Builder reqBuilder,
                                        String clientBranch,
                                        boolean multiBranch) {
        reqBuilder.header(Headers.BRANCH_ID, resolveBranchId(clientBranch, null, multiBranch));
        reqBuilder.header(Headers.INTERNAL_SECRET, properties.getInternalSecret());
        return chain.filter(exchange.mutate().request(reqBuilder.build()).build());
    }

    static String resolveBranchId(String clientBranch, Number jwtBranch, boolean multiBranch) {
        if (!multiBranch) {
            return "1";
        }
        if (clientBranch != null && clientBranch.trim().matches("\\d+")) {
            return clientBranch.trim();
        }
        if (jwtBranch != null) {
            return String.valueOf(jwtBranch.longValue());
        }
        return "1";
    }

    public boolean isPublicPath(HttpMethod method, String path) {
        if (method == null || path == null) {
            return false;
        }
        List<String> rules = properties.getPublicPaths();
        if (rules == null || rules.isEmpty()) {
            rules = CafeGatewayProperties.DEFAULT_PUBLIC_PATHS;
        }
        String reqMethod = method.name();
        for (String rule : rules) {
            if (rule == null || rule.isBlank()) {
                continue;
            }
            String trimmed = rule.trim();
            int spaceIdx = trimmed.indexOf(' ');
            if (spaceIdx > 0) {
                String ruleMethod = trimmed.substring(0, spaceIdx).trim();
                String pattern = trimmed.substring(spaceIdx + 1).trim();
                if (("*".equals(ruleMethod) || ruleMethod.equalsIgnoreCase(reqMethod))
                        && PATH_MATCHER.match(pattern, path)) {
                    return true;
                }
            } else if (PATH_MATCHER.match(trimmed, path)) {
                return true;
            }
        }
        return false;
    }

    private enum RedisCheckResult {
        VALID, BLACKLISTED, GUEST_SESSION_MISSING
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 2;
    }
}
