package com.example.cafe.marketing.config;

import com.cafe.common.error.GlobalExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Clock;

@RestControllerAdvice
public class MarketingExceptionHandler extends GlobalExceptionHandler {
    public MarketingExceptionHandler(Clock clock) {
        super(clock);
    }
}
