package com.example.cafe.payment.config;

import com.cafe.common.security.AuthInterceptor;
import com.cafe.common.web.AuthContextArgumentResolver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final int appTier;

    public WebConfig(@Value("${app.tier:1}") int appTier) {
        this.appTier = appTier;
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new AuthContextArgumentResolver());
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new Tier2Interceptor(appTier))
                .addPathPatterns("/api/refunds/**", "/api/shifts/**")
                .order(0);
        registry.addInterceptor(new Tier3Interceptor(appTier))
                .addPathPatterns("/api/payments/orders/*/bills", "/api/payments/orders/*/split")
                .order(0);
        registry.addInterceptor(new AuthInterceptor())
                .addPathPatterns("/api/**")
                .order(1);
    }
}
