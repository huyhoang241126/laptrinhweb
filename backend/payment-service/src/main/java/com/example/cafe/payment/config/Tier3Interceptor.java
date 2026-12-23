package com.example.cafe.payment.config;

import com.cafe.common.error.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

public class Tier3Interceptor implements HandlerInterceptor {
    private final int appTier;

    public Tier3Interceptor(int appTier) {
        this.appTier = appTier;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (appTier < 3) {
            throw ApiException.featureUnavailable("Tính năng chỉ khả dụng từ Tầng 3 (APP_TIER >= 3)");
        }
        return true;
    }
}
