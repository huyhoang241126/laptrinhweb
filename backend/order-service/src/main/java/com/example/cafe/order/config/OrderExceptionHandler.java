package com.example.cafe.order.config;

import com.cafe.common.error.GlobalExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Clock;

@RestControllerAdvice
public class OrderExceptionHandler extends GlobalExceptionHandler {
    public OrderExceptionHandler(Clock clock) {
        super(clock);
    }
}
