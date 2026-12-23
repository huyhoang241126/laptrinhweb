package com.example.cafe.marketing.config;

import com.cafe.common.error.ErrorCode;
import com.cafe.common.error.ErrorResponse;
import com.cafe.common.error.GlobalExceptionHandler;
import com.cafe.common.util.TimeUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.Clock;
import java.util.List;

@RestControllerAdvice
public class MarketingExceptionHandler extends GlobalExceptionHandler {
    private final Clock clock;

    public MarketingExceptionHandler(Clock clock) {
        super(clock);
        this.clock = clock;
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSize(MaxUploadSizeExceededException ex,
                                                             HttpServletRequest request) {
        String traceId = MDC.get("traceId");
        ErrorResponse body = new ErrorResponse(
                TimeUtil.nowVn(clock),
                ErrorCode.FILE_TOO_LARGE.defaultStatus(),
                ErrorCode.FILE_TOO_LARGE.name(),
                "Kích thước ảnh vượt quá giới hạn 2 MB",
                request.getRequestURI(),
                traceId == null ? "" : traceId,
                List.of(),
                null
        );
        return ResponseEntity.status(ErrorCode.FILE_TOO_LARGE.defaultStatus()).body(body);
    }
}
