package com.cafe.common.error;

import java.util.Map;

public class ApiException extends RuntimeException {

    private final ErrorCode code;
    private final int status;
    private final Map<String, Object> details;

    public ApiException(ErrorCode code, String message) {
        this(code, code.defaultStatus(), message, null);
    }

    public ApiException(ErrorCode code, String message, Map<String, Object> details) {
        this(code, code.defaultStatus(), message, details);
    }

    public ApiException(ErrorCode code, int status, String message, Map<String, Object> details) {
        super(message);
        this.code = code;
        this.status = status;
        this.details = details;
    }

    public ErrorCode getCode() {
        return code;
    }

    public int getStatus() {
        return status;
    }

    public Map<String, Object> getDetails() {
        return details;
    }

    public static ApiException notFound(String message) {
        return new ApiException(ErrorCode.NOT_FOUND, message);
    }

    public static ApiException notFound() {
        return new ApiException(ErrorCode.NOT_FOUND, "Không tìm thấy tài nguyên");
    }

    public static ApiException validation(String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, message);
    }

    public static ApiException unauthorized(String message) {
        return new ApiException(ErrorCode.UNAUTHORIZED, message);
    }

    public static ApiException forbidden(String message) {
        return new ApiException(ErrorCode.PERMISSION_DENIED, message);
    }

    public static ApiException featureUnavailable(String message) {
        return new ApiException(ErrorCode.FEATURE_UNAVAILABLE, message);
    }

    public static ApiException serviceUnavailable(String message) {
        return new ApiException(ErrorCode.SERVICE_UNAVAILABLE, message);
    }
}

