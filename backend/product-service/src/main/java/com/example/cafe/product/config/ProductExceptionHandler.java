package com.example.cafe.product.config;

import com.cafe.common.error.GlobalExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Clock;

@RestControllerAdvice
public class ProductExceptionHandler extends GlobalExceptionHandler {

    public ProductExceptionHandler(Clock clock) {
        super(clock);
    }
}
