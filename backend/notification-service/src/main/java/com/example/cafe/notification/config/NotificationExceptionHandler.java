package com.example.cafe.notification.config;

import com.cafe.common.error.ErrorCode;
import com.cafe.common.error.ErrorResponse;
import com.cafe.common.error.GlobalExceptionHandler;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.Headers;
import com.mongodb.MongoException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Clock;
import java.util.List;

@RestControllerAdvice
public class NotificationExceptionHandler extends GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(NotificationExceptionHandler.class);
    private final Clock clock;

    public NotificationExceptionHandler(Clock clock) {
        super(clock);
        this.clock = clock;
    }

    @ExceptionHandler({DataAccessException.class, MongoException.class})
    public ResponseEntity<ErrorResponse> handleMongoUnavailable(Exception ex, HttpServletRequest req) {
        log.warn("MongoDB unavailable on {}: {}", req.getRequestURI(), ex.getMessage());
        String traceId = MDC.get("traceId");
        if (traceId == null) {
            traceId = req.getHeader(Headers.CORRELATION_ID);
        }
        ErrorResponse body = new ErrorResponse(
                TimeUtil.nowVn(clock),
                503,
                ErrorCode.SERVICE_UNAVAILABLE.name(),
                "Dịch vụ thông báo (MongoDB) tạm thời không khả dụng",
                req.getRequestURI(),
                traceId == null ? "" : traceId,
                List.of(),
                null
        );
        return ResponseEntity.status(503).body(body);
    }
}
