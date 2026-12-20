package com.example.cafe.store.config;

import com.cafe.common.error.GlobalExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Clock;

@RestControllerAdvice
public class StoreExceptionHandler extends GlobalExceptionHandler {
    public StoreExceptionHandler(Clock clock) {
        super(clock);
    }
}
