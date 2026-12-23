package com.example.cafe.gateway.config;

import com.example.cafe.gateway.filter.JwtAuthFilter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.support.ConfigurationService;
import org.springframework.cloud.gateway.support.ipresolver.XForwardedRemoteAddressResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Configuration
public class RateLimiterConfig {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterConfig.class);
    private static final XForwardedRemoteAddressResolver XFF_RESOLVER =
            XForwardedRemoteAddressResolver.maxTrustedIndex(1);

    private final List<CidrRange> trustedProxies;
    private final String trustedProxyHost;

    @org.springframework.beans.factory.annotation.Autowired
    public RateLimiterConfig(
            @Value("${gateway.trusted-proxies:}") String trustedProxiesCsv,
            @Value("${gateway.trusted-proxy-host:frontend}") String trustedProxyHost) {
        this.trustedProxies = parseTrustedProxies(trustedProxiesCsv);
        this.trustedProxyHost = trustedProxyHost == null ? "" : trustedProxyHost.trim();
    }

    public RateLimiterConfig(String trustedProxiesCsv) {
        this(trustedProxiesCsv, "");
    }

    @Bean
    @Primary
    public KeyResolver userOrIpKeyResolver() {
        return exchange -> {
            String userId = exchange.getAttribute("userId");
            if (userId != null && !userId.isBlank()) {
                return Mono.just("user:" + userId);
            }
            return Mono.just("ip:" + extractClientIp(exchange));
        };
    }

    @Bean
    public KeyResolver ipKeyResolver() {
        return exchange -> Mono.just("ip:" + extractClientIp(exchange));
    }

    @Bean
    @Primary
    public RedisRateLimiter failOpenRedisRateLimiter(
            ReactiveStringRedisTemplate redisTemplate,
            @Qualifier(RedisRateLimiter.REDIS_SCRIPT_NAME) RedisScript<List<Long>> script,
            ConfigurationService configurationService,
            MeterRegistry meterRegistry) {
        Counter failOpenCounter = Counter.builder(JwtAuthFilter.REDIS_FAILOPEN_METRIC)
                .description("Number of times API Gateway failed open due to Redis errors")
                .register(meterRegistry);

        return new RedisRateLimiter(redisTemplate, script, configurationService) {
            @Override
            public Mono<Response> isAllowed(String routeId, String id) {
                return super.isAllowed(routeId, id)
                        .onErrorResume(ex -> {
                            log.warn("Redis unavailable during rate limit check (fail-open) for route={}: {}",
                                    routeId, ex.getMessage());
                            failOpenCounter.increment();
                            return Mono.just(new Response(true, Map.of()));
                        });
            }
        };
    }

    /**
     * Chỉ tin X-Forwarded-For khi địa chỉ kết nối trực tiếp thuộc danh sách proxy tin cậy (mạng Docker / Nginx).
     * Mọi nguồn khác bỏ qua X-Forwarded-For để chống giả mạo IP vượt rate limit.
     */
    String extractClientIp(ServerWebExchange exchange) {
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        if (remote == null || remote.getAddress() == null) {
            return "unknown";
        }
        InetAddress remoteAddr = remote.getAddress();
        if (isTrustedProxy(remoteAddr)) {
            InetSocketAddress resolved = XFF_RESOLVER.resolve(exchange);
            if (resolved != null && resolved.getAddress() != null) {
                return resolved.getAddress().getHostAddress();
            }
            if (resolved != null && resolved.getHostString() != null && !resolved.getHostString().isBlank()) {
                return resolved.getHostString();
            }
        }
        return remoteAddr.getHostAddress();
    }

    private boolean isTrustedProxy(InetAddress addr) {
        for (CidrRange range : trustedProxies) {
            if (range.matches(addr)) {
                return true;
            }
        }
        if (!trustedProxyHost.isEmpty()) {
            try {
                for (InetAddress resolved : InetAddress.getAllByName(trustedProxyHost)) {
                    if (resolved.equals(addr)) {
                        return true;
                    }
                }
            } catch (Exception ignored) {
                // Host not resolvable outside Docker
            }
        }
        return false;
    }

    private static List<CidrRange> parseTrustedProxies(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(CidrRange::parse)
                .toList();
    }

    private record CidrRange(byte[] networkBytes, int prefixLength) {
        static CidrRange parse(String cidr) {
            try {
                String[] parts = cidr.split("/");
                InetAddress addr = InetAddress.getByName(parts[0].trim());
                byte[] bytes = addr.getAddress();
                int prefix = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : bytes.length * 8;
                return new CidrRange(bytes, prefix);
            } catch (Exception e) {
                throw new IllegalArgumentException("Invalid trusted proxy CIDR: " + cidr, e);
            }
        }

        boolean matches(InetAddress candidate) {
            byte[] cand = candidate.getAddress();
            if (cand.length != networkBytes.length) {
                return false;
            }
            int fullBytes = prefixLength / 8;
            int remBits = prefixLength % 8;
            for (int i = 0; i < fullBytes; i++) {
                if (cand[i] != networkBytes[i]) {
                    return false;
                }
            }
            if (remBits > 0) {
                int mask = (~0) << (8 - remBits);
                return (cand[fullBytes] & mask) == (networkBytes[fullBytes] & mask);
            }
            return true;
        }
    }
}
