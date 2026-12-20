package com.example.cafe.notification.config;

import com.cafe.common.error.GlobalExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Clock;

@RestControllerAdvice
public class NotificationExceptionHandler extends GlobalExceptionHandler {
    public NotificationExceptionHandler(Clock clock) {
        super(clock);
    }
}
