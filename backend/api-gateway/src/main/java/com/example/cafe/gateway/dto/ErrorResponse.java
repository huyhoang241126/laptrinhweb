package com.example.cafe.gateway.dto;

import java.util.List;
import java.util.Map;

/** ErrorResponse H3: luôn đầy đủ mọi trường (fieldErrors=[], details=null nếu không có). */
public record ErrorResponse(
        String timestamp,
        int status,
        String code,
        String message,
        String path,
        String traceId,
        List<FieldError> fieldErrors,
        Map<String, Object> details
) {
    public record FieldError(String field, String message) {}
}
