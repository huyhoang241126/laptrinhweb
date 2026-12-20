package com.cafe.common.error;

import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.Headers;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Clock;
import java.util.List;
import java.util.Map;

/**
 * GlobalExceptionHandler dùng chung toàn bộ service (B11.2).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final Clock clock;

    public GlobalExceptionHandler(Clock clock) {
        this.clock = clock;
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApi(ApiException ex, HttpServletRequest req) {
        return build(ex.getStatus(), ex.getCode().name(), ex.getMessage(), req, List.of(), ex.getDetails());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValid(MethodArgumentNotValidException ex, HttpServletRequest req) {
        List<ErrorResponse.FieldErrorItem> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new ErrorResponse.FieldErrorItem(fe.getField(), fe.getDefaultMessage()))
                .toList();
        return build(400, ErrorCode.VALIDATION_FAILED.name(), "Dữ liệu không hợp lệ", req, fields, null);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraint(ConstraintViolationException ex, HttpServletRequest req) {
        List<ErrorResponse.FieldErrorItem> fields = ex.getConstraintViolations().stream()
                .map(v -> new ErrorResponse.FieldErrorItem(v.getPropertyPath().toString(), v.getMessage()))
                .toList();
        return build(400, ErrorCode.VALIDATION_FAILED.name(), "Tham số không hợp lệ", req, fields, null);
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MissingRequestHeaderException.class,
            MissingServletRequestParameterException.class
    })
    public ResponseEntity<ErrorResponse> handleBadRequest(Exception ex, HttpServletRequest req) {
        return build(400, ErrorCode.VALIDATION_FAILED.name(), "Thiếu hoặc sai định dạng dữ liệu đầu vào", req, List.of(), null);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handleOptimistic(OptimisticLockingFailureException ex, HttpServletRequest req) {
        return build(409, ErrorCode.CONFLICT.name(), "Dữ liệu đã được cập nhật bởi yêu cầu khác, vui lòng thử lại", req, List.of(), null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleIntegrity(DataIntegrityViolationException ex, HttpServletRequest req) {
        return build(409, ErrorCode.CONFLICT.name(), "Xung đột dữ liệu", req, List.of(), null);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUpload(MaxUploadSizeExceededException ex, HttpServletRequest req) {
        return build(413, ErrorCode.FILE_TOO_LARGE.name(), "Tệp tải lên vượt quá dung lượng cho phép (2 MB)", req, List.of(), null);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMediaType(HttpMediaTypeNotSupportedException ex, HttpServletRequest req) {
        return build(415, ErrorCode.UNSUPPORTED_MEDIA_TYPE.name(), "Định dạng nội dung không được hỗ trợ", req, List.of(), null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException ex, HttpServletRequest req) {
        return build(404, ErrorCode.NOT_FOUND.name(), "Không tìm thấy đường dẫn", req, List.of(), null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnknown(Exception ex, HttpServletRequest req) {
        if (isDependencyUnavailable(ex)) {
            log.warn("Service dependency unavailable on {}: {}", req.getRequestURI(), ex.getMessage());
            return build(503, ErrorCode.SERVICE_UNAVAILABLE.name(), "Dịch vụ phụ thuộc tạm thời không phản hồi", req, List.of(), null);
        }
        log.error("Unhandled exception on {}", req.getRequestURI(), ex);
        return build(500, ErrorCode.INTERNAL_ERROR.name(), "Đã xảy ra lỗi hệ thống", req, List.of(), null);
    }

    private boolean isDependencyUnavailable(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            String name = cur.getClass().getName();
            if (name.startsWith("feign.FeignException")
                    || name.equals("io.github.resilience4j.circuitbreaker.CallNotPermittedException")
                    || name.equals("org.springframework.jdbc.CannotGetJdbcConnectionException")
                    || name.equals("org.springframework.data.redis.RedisConnectionFailureException")) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    private ResponseEntity<ErrorResponse> build(int status, String code, String message, HttpServletRequest req,
                                                List<ErrorResponse.FieldErrorItem> fieldErrors,
                                                Map<String, Object> details) {
        String traceId = MDC.get("traceId");
        if (traceId == null) {
            traceId = req.getHeader(Headers.CORRELATION_ID);
        }
        ErrorResponse body = new ErrorResponse(
                TimeUtil.nowVn(clock),
                status,
                code,
                message,
                req.getRequestURI(),
                traceId == null ? "" : traceId,
                fieldErrors == null ? List.of() : fieldErrors,
                details
        );
        return ResponseEntity.status(status).body(body);
    }
}

