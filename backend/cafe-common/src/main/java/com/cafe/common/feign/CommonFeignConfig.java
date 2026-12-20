package com.cafe.common.feign;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.error.ErrorResponse;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.AuthContextHolder;
import com.cafe.common.web.Headers;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.RequestInterceptor;
import feign.Response;
import feign.codec.ErrorDecoder;
import org.slf4j.MDC;

import java.io.InputStream;

/**
 * Cấu hình Feign dùng chung (B4): forward X-Correlation-Id, X-User-*, gắn X-Internal-Secret,
 * và decode ErrorResponse thành ApiException giữ nguyên ErrorCode.
 */
public final class CommonFeignConfig {

    private CommonFeignConfig() {}

    public static RequestInterceptor authAndTraceInterceptor(String internalSecret) {
        return template -> {
            if (internalSecret != null && !internalSecret.isBlank()) {
                template.header(Headers.INTERNAL_SECRET, internalSecret);
            }
            String traceId = MDC.get("traceId");
            if (traceId != null && !traceId.isBlank()) {
                template.header(Headers.CORRELATION_ID, traceId);
            }
            AuthContext ctx = AuthContextHolder.get();
            if (ctx != null) {
                template.header(Headers.BRANCH_ID, String.valueOf(ctx.branchId()));
                if (ctx.userId() != null) {
                    template.header(Headers.USER_ID, String.valueOf(ctx.userId()));
                }
                if (ctx.role() != null) {
                    template.header(Headers.USER_ROLE, ctx.role());
                }
                if (ctx.perms() != null && !ctx.perms().isEmpty()) {
                    template.header(Headers.USER_PERMS, String.join(",", ctx.perms()));
                }
                if (ctx.tableId() != null) {
                    template.header(Headers.TABLE_ID, String.valueOf(ctx.tableId()));
                }
                if (ctx.sessionId() != null) {
                    template.header(Headers.SESSION_ID, ctx.sessionId());
                }
            }
        };
    }

    public static ErrorDecoder errorDecoder(ObjectMapper objectMapper) {
        ErrorDecoder fallback = new ErrorDecoder.Default();
        return (String methodKey, Response response) -> {
            if (response.body() != null) {
                try (InputStream is = response.body().asInputStream()) {
                    ErrorResponse err = objectMapper.readValue(is, ErrorResponse.class);
                    if (err != null && err.code() != null) {
                        ErrorCode code = parseCode(err.code());
                        return new ApiException(code, response.status(), err.message(), err.details());
                    }
                } catch (Exception ignored) {
                    // Fall through to default decoder
                }
            }
            if (response.status() >= 500) {
                return ApiException.serviceUnavailable("Dịch vụ phụ thuộc trả lỗi " + response.status());
            }
            return fallback.decode(methodKey, response);
        };
    }

    private static ErrorCode parseCode(String code) {
        try {
            return ErrorCode.valueOf(code);
        } catch (IllegalArgumentException e) {
            return ErrorCode.INTERNAL_ERROR;
        }
    }
}

