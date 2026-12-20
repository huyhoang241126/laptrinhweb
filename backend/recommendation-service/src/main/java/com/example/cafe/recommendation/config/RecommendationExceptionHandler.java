package com.example.cafe.recommendation.config;

import com.cafe.common.error.GlobalExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Clock;

@RestControllerAdvice
public class RecommendationExceptionHandler extends GlobalExceptionHandler {
    public RecommendationExceptionHandler(Clock clock) {
        super(clock);
    }
}
