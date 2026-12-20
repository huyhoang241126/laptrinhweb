package com.cafe.common.error;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Phản hồi lỗi chuẩn H3. Luôn giữ đủ mọi trường; fieldErrors = [], details = null nếu không có.
 */
public record ErrorResponse(
        OffsetDateTime timestamp,
        int status,
        String code,
        String message,
        String path,
        String traceId,
        List<FieldErrorItem> fieldErrors,
        Map<String, Object> details
) {
    public record FieldErrorItem(String field, String message) {}
}

