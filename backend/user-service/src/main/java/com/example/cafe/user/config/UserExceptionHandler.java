package com.example.cafe.user.config;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.error.ErrorResponse;
import com.cafe.common.error.GlobalExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Clock;
import java.util.Locale;

@RestControllerAdvice
public class UserExceptionHandler extends GlobalExceptionHandler {

    public UserExceptionHandler(Clock clock) {
        super(clock);
    }

    @Override
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApi(ApiException ex, HttpServletRequest req) {
        ResponseEntity<ErrorResponse> response = super.handleApi(ex, req);
        if (ex.getCode() == ErrorCode.RATE_LIMITED && ex.getDetails() != null) {
            Object retryAfter = ex.getDetails().get("retryAfterSeconds");
            if (retryAfter != null) {
                return ResponseEntity.status(response.getStatusCode())
                        .header("Retry-After", String.valueOf(retryAfter))
                        .body(response.getBody());
            }
        }
        return response;
    }

    @Override
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleIntegrity(DataIntegrityViolationException ex, HttpServletRequest req) {
        String msg = ex.getMostSpecificCause() != null && ex.getMostSpecificCause().getMessage() != null
                ? ex.getMostSpecificCause().getMessage().toLowerCase(Locale.ROOT)
                : "";
        if (msg.contains("uk_users_phone") || msg.contains("phone")) {
            return super.handleApi(new ApiException(ErrorCode.PHONE_TAKEN, "Số điện thoại đã được sử dụng"), req);
        }
        if (msg.contains("email")) {
            return super.handleApi(new ApiException(ErrorCode.EMAIL_TAKEN, "Email đã được sử dụng"), req);
        }
        return super.handleIntegrity(ex, req);
    }
}
