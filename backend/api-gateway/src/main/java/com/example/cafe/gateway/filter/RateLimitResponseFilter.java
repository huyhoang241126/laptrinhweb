package com.example.cafe.gateway.filter;

import com.example.cafe.gateway.dto.ErrorResponse;
import com.example.cafe.gateway.util.AuthUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponseDecorator;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Chuyển phản hồi 429 trống của RequestRateLimiter thành JSON ErrorResponse H3 với code RATE_LIMITED,
 * kèm Retry-After và X-RateLimit-Remaining.
 */
@Component
public class RateLimitResponseFilter implements GlobalFilter, Ordered {
    public static final String RATE_LIMIT_REMAINING_HEADER = "X-RateLimit-Remaining";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpResponseDecorator decorated = new ServerHttpResponseDecorator(exchange.getResponse()) {
            @Override
            public Mono<Void> setComplete() {
                if (getStatusCode() != null && getStatusCode().value() == HttpStatus.TOO_MANY_REQUESTS.value()) {
                    if (!getHeaders().containsKey(HttpHeaders.RETRY_AFTER)) {
                        getHeaders().set(HttpHeaders.RETRY_AFTER, "1");
                    }
                    if (!getHeaders().containsKey(RATE_LIMIT_REMAINING_HEADER)) {
                        getHeaders().set(RATE_LIMIT_REMAINING_HEADER, "0");
                    }
                    getHeaders().setContentType(MediaType.APPLICATION_JSON);
                    ErrorResponse err = AuthUtils.buildError(exchange, HttpStatus.TOO_MANY_REQUESTS,
                            "RATE_LIMITED", "Quá nhiều yêu cầu, vui lòng thử lại sau");
                    try {
                        byte[] bytes = MAPPER.writeValueAsBytes(err);
                        DataBuffer buf = bufferFactory().wrap(bytes);
                        return getDelegate().writeWith(Mono.just(buf));
                    } catch (Exception ignored) {
                        return super.setComplete();
                    }
                }
                return super.setComplete();
            }
        };
        return chain.filter(exchange.mutate().response(decorated).build());
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 5;
    }
}
