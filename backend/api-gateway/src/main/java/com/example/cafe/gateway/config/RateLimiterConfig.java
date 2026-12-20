package com.example.cafe.gateway.config;

import com.example.cafe.gateway.filter.JwtAuthFilter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.support.ConfigurationService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;

@Configuration
public class RateLimiterConfig {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterConfig.class);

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

    private static String extractClientIp(ServerWebExchange exchange) {
        String forwarded = exchange.getRequest().getHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            return (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();
        }
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        if (remote != null && remote.getAddress() != null) {
            return remote.getAddress().getHostAddress();
        }
        return "unknown";
    }
}
