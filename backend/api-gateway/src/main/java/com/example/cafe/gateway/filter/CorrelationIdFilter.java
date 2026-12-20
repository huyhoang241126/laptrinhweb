package com.example.cafe.gateway.filter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.UUID;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter implements WebFilter {
    public static final String CORRELATION_ID_HEADER = "X-Correlation-Id";
    public static final String INSTANCE_ID_HEADER = "X-Instance-Id";

    private final String instanceId;

    public CorrelationIdFilter(@Value("${eureka.instance.instance-id:api-gateway}") String instanceId) {
        this.instanceId = instanceId;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String correlationId = request.getHeaders().getFirst(CORRELATION_ID_HEADER);
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }
        final String cid = correlationId.trim();

        exchange.getAttributes().put(CORRELATION_ID_HEADER, cid);
        exchange.getAttributes().put(INSTANCE_ID_HEADER, instanceId);

        exchange.getResponse().beforeCommit(() -> {
            exchange.getResponse().getHeaders().set(CORRELATION_ID_HEADER, cid);
            if (!exchange.getResponse().getHeaders().containsKey(INSTANCE_ID_HEADER)) {
                exchange.getResponse().getHeaders().set(INSTANCE_ID_HEADER, instanceId);
            }
            return Mono.empty();
        });

        ServerHttpRequest mutatedRequest = request.mutate()
                .header(CORRELATION_ID_HEADER, cid)
                .build();
        return chain.filter(exchange.mutate().request(mutatedRequest).build());
    }
}
