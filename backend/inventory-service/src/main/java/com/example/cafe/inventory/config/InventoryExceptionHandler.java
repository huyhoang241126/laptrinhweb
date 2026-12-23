package com.example.cafe.inventory.config;

import com.cafe.common.error.GlobalExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Clock;

@RestControllerAdvice
public class InventoryExceptionHandler extends GlobalExceptionHandler {
    public InventoryExceptionHandler(Clock clock) {
        super(clock);
    }
}
