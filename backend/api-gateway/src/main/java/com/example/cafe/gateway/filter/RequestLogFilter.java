package com.example.cafe.gateway.filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Access log filter: ghi method, path (không ghi query string để tránh lộ dữ liệu nhạy cảm),
 * status, duration, correlationId và userId.
 */
@Component
public class RequestLogFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(RequestLogFilter.class);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        long startTime = System.currentTimeMillis();

        return chain.filter(exchange).then(Mono.fromRunnable(() -> {
            long duration = System.currentTimeMillis() - startTime;
            HttpStatusCode status = exchange.getResponse().getStatusCode();
            int statusCode = (status != null) ? status.value() : 0;
            String method = exchange.getRequest().getMethod().name();
            String path = exchange.getRequest().getURI().getPath();
            String correlationId = exchange.getAttribute(CorrelationIdFilter.CORRELATION_ID_HEADER);
            String userId = exchange.getAttribute("userId");

            log.info("method={} path={} status={} durationMs={} correlationId={} userId={}",
                    method,
                    path,
                    statusCode,
                    duration,
                    correlationId != null ? correlationId : "-",
                    userId != null ? userId : "anon");
        }));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}
