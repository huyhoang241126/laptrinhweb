package com.example.cafe.payment.config;

import com.cafe.common.error.GlobalExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Clock;

@RestControllerAdvice
public class PaymentExceptionHandler extends GlobalExceptionHandler {
    public PaymentExceptionHandler(Clock clock) {
        super(clock);
    }
}
