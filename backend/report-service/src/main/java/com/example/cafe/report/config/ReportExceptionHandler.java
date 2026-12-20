package com.example.cafe.report.config;

import com.cafe.common.error.GlobalExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Clock;

@RestControllerAdvice
public class ReportExceptionHandler extends GlobalExceptionHandler {
    public ReportExceptionHandler(Clock clock) {
        super(clock);
    }
}
