package com.example.cafe.hr.config;

import com.cafe.common.error.GlobalExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Clock;

@RestControllerAdvice
public class HrExceptionHandler extends GlobalExceptionHandler {
    public HrExceptionHandler(Clock clock) {
        super(clock);
    }
}
