package com.example.cafe.gateway.exception;

import com.example.cafe.gateway.filter.ServiceAvailabilityFilter;
import com.example.cafe.gateway.util.AuthUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.NotFoundException;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.cloud.gateway.support.TimeoutException;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.ConnectException;
import java.net.URI;

@Component
@Order(-2)
public class GlobalExceptionHandler implements ErrorWebExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        String code = "INTERNAL_ERROR";
        String message = "Lỗi hệ thống";

        if (ex instanceof NotFoundException) {
            status = HttpStatus.SERVICE_UNAVAILABLE;
            if (isOptionalServiceRoute(exchange)) {
                code = "FEATURE_UNAVAILABLE";
                message = "Tính năng chưa được kích hoạt trong phiên bản hiện tại";
            } else {
                code = "SERVICE_UNAVAILABLE";
                message = "Dịch vụ tạm thời không khả dụng";
            }
        } else if (ex instanceof TimeoutException || ex instanceof ConnectException) {
            status = HttpStatus.SERVICE_UNAVAILABLE;
            code = "SERVICE_UNAVAILABLE";
            message = "Dịch vụ tạm thời không khả dụng";
        } else if (ex instanceof ResponseStatusException rse) {
            int raw = rse.getStatusCode().value();
            HttpStatus resolved = HttpStatus.resolve(raw);
            status = resolved != null ? resolved : HttpStatus.INTERNAL_SERVER_ERROR;
            switch (status) {
                case UNAUTHORIZED -> {
                    code = "UNAUTHORIZED";
                    message = "Cần đăng nhập";
                }
                case FORBIDDEN -> {
                    code = "PERMISSION_DENIED";
                    message = "Bạn không có quyền thực hiện thao tác này";
                }
                case NOT_FOUND -> {
                    code = "NOT_FOUND";
                    message = "Không tìm thấy tài nguyên";
                }
                case TOO_MANY_REQUESTS -> {
                    code = "RATE_LIMITED";
                    message = "Quá nhiều yêu cầu, vui lòng thử lại sau";
                }
                case SERVICE_UNAVAILABLE, BAD_GATEWAY, GATEWAY_TIMEOUT -> {
                    status = HttpStatus.SERVICE_UNAVAILABLE;
                    if (isOptionalServiceRoute(exchange)) {
                        code = "FEATURE_UNAVAILABLE";
                        message = "Tính năng chưa được kích hoạt trong phiên bản hiện tại";
                    } else {
                        code = "SERVICE_UNAVAILABLE";
                        message = "Dịch vụ tạm thời không khả dụng";
                    }
                }
                default -> {
                    code = status.is4xxClientError() ? "VALIDATION_FAILED" : "INTERNAL_ERROR";
                    message = rse.getReason() != null ? rse.getReason() : "Yêu cầu không hợp lệ";
                }
            }
        }

        if (status.is5xxServerError()) {
            log.error("Gateway error {} ({}) at {}", status.value(), code, exchange.getRequest().getPath(), ex);
        }
        return AuthUtils.writeError(exchange, status, code, message);
    }

    private boolean isOptionalServiceRoute(ServerWebExchange exchange) {
        Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
        if (route == null) {
            return false;
        }
        URI uri = route.getUri();
        if (uri == null || uri.getHost() == null) {
            return false;
        }
        return ServiceAvailabilityFilter.OPTIONAL_SERVICES.contains(uri.getHost());
    }
}
