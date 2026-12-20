package com.cafe.common.web;

import com.cafe.common.error.ErrorCode;
import com.cafe.common.error.ErrorResponse;
import com.cafe.common.util.TimeUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Kiểm tra X-Internal-Secret bằng so sánh thời gian cố định trên mọi đường dẫn (trừ /actuator/health/** và /actuator/info),
 * sau đó dựng AuthContext từ header tin cậy của gateway (B4, B10.5).
 */
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class GatewayContextFilter extends OncePerRequestFilter {

    private final byte[] expectedSecret;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public GatewayContextFilter(String internalSecret, ObjectMapper objectMapper, Clock clock) {
        this.expectedSecret = (internalSecret == null ? "" : internalSecret).getBytes(StandardCharsets.UTF_8);
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.equals("/actuator/health")
                || path.startsWith("/actuator/health/")
                || path.equals("/actuator/info")
                || path.startsWith("/v3/api-docs")
                || path.startsWith("/swagger-ui");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String provided = request.getHeader(Headers.INTERNAL_SECRET);
        if (provided == null || expectedSecret.length == 0
                || !MessageDigest.isEqual(provided.getBytes(StandardCharsets.UTF_8), expectedSecret)) {
            writeUnauthorized(request, response);
            return;
        }

        AuthContext ctx = parseContext(request);
        AuthContextHolder.set(ctx);
        if (ctx.userId() != null) {
            MDC.put("userId", String.valueOf(ctx.userId()));
        }
        try {
            filterChain.doFilter(request, response);
        } finally {
            AuthContextHolder.clear();
            MDC.remove("userId");
        }
    }

    private AuthContext parseContext(HttpServletRequest req) {
        Long userId = parseLong(req.getHeader(Headers.USER_ID));
        String role = req.getHeader(Headers.USER_ROLE);
        String permsHeader = req.getHeader(Headers.USER_PERMS);
        Set<String> perms = (permsHeader == null || permsHeader.isBlank())
                ? Set.of()
                : Arrays.stream(permsHeader.split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .collect(Collectors.toUnmodifiableSet());
        Long branchId = parseLong(req.getHeader(Headers.BRANCH_ID));
        Long tableId = parseLong(req.getHeader(Headers.TABLE_ID));
        String sessionId = req.getHeader(Headers.SESSION_ID);
        if (sessionId != null && sessionId.isBlank()) {
            sessionId = null;
        }
        return new AuthContext(userId, role, perms, branchId == null ? 1L : branchId, tableId, sessionId);
    }

    private Long parseLong(String v) {
        if (v == null || v.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(v.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void writeUnauthorized(HttpServletRequest req, HttpServletResponse res) throws IOException {
        String traceId = MDC.get("traceId");
        if (traceId == null) {
            traceId = req.getHeader(Headers.CORRELATION_ID);
        }
        ErrorResponse body = new ErrorResponse(
                TimeUtil.nowVn(clock),
                401,
                ErrorCode.UNAUTHORIZED.name(),
                "Yêu cầu phải đi qua API Gateway hoặc kèm khóa nội bộ hợp lệ",
                req.getRequestURI(),
                traceId == null ? "" : traceId,
                List.of(),
                null
        );
        res.setStatus(401);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(res.getWriter(), body);
    }
}

