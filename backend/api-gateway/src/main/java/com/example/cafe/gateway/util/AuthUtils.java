package com.example.cafe.gateway.util;

import com.example.cafe.gateway.dto.ErrorResponse;
import com.example.cafe.gateway.filter.CorrelationIdFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

public final class AuthUtils {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    public static final ZoneOffset VN = ZoneOffset.ofHours(7);
    public static final int MIN_SECRET_BYTES = 32;

    private AuthUtils() {}

    public static byte[] validateAndDecodeSecret(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET must be set and at least 32 bytes long");
        }
        String trimmed = secret.trim();
        if ("CHANGE_ME".equalsIgnoreCase(trimmed)) {
            throw new IllegalStateException("JWT_SECRET must not be the default placeholder CHANGE_ME");
        }
        byte[] keyBytes;
        try {
            byte[] decoded = Decoders.BASE64.decode(trimmed);
            if (decoded.length >= MIN_SECRET_BYTES) {
                keyBytes = decoded;
            } else {
                keyBytes = trimmed.getBytes(StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            keyBytes = trimmed.getBytes(StandardCharsets.UTF_8);
        }
        if (keyBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT_SECRET must be at least 32 bytes long (got " + keyBytes.length + ")");
        }
        return keyBytes;
    }

    public static SecretKey getSigningKey(String secret) {
        return Keys.hmacShaKeyFor(validateAndDecodeSecret(secret));
    }

    public static ErrorResponse buildError(ServerWebExchange exchange, HttpStatus status, String code, String msg) {
        String traceId = exchange.getAttribute(CorrelationIdFilter.CORRELATION_ID_HEADER);
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString();
        }
        String ts = OffsetDateTime.now(VN).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        return new ErrorResponse(ts, status.value(), code, msg,
                exchange.getRequest().getPath().value(), traceId, List.of(), null);
    }

    public static Mono<Void> writeError(ServerWebExchange exchange, HttpStatus status, String code, String msg) {
        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) {
            return Mono.empty();
        }
        ErrorResponse err = buildError(exchange, status, code, msg);
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().set(CorrelationIdFilter.CORRELATION_ID_HEADER, err.traceId());
        String instanceId = exchange.getAttribute(CorrelationIdFilter.INSTANCE_ID_HEADER);
        if (instanceId != null) {
            response.getHeaders().set(CorrelationIdFilter.INSTANCE_ID_HEADER, instanceId);
        }
        try {
            byte[] bytes = MAPPER.writeValueAsBytes(err);
            DataBuffer buffer = response.bufferFactory().wrap(bytes);
            return response.writeWith(Mono.just(buffer));
        } catch (Exception e) {
            return response.setComplete();
        }
    }
}
