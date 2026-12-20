package com.cafe.common.security;

import com.cafe.common.error.ApiException;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.AuthContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Arrays;

/**
 * Interceptor kiểm tra @Authenticated, @RequireRole, @RequirePerm (B4, B10.4).
 */
public class AuthInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        AuthContext ctx = AuthContextHolder.get();

        RequirePerm permAnn = findAnnotation(method, RequirePerm.class);
        RequireRole roleAnn = findAnnotation(method, RequireRole.class);
        Authenticated authAnn = findAnnotation(method, Authenticated.class);

        if (authAnn != null || roleAnn != null || permAnn != null) {
            ctx.requireAuthenticated();
        }
        if (roleAnn != null && roleAnn.value().length > 0) {
            ctx.requireAnyRole(roleAnn.value());
        }
        if (permAnn != null && permAnn.value().length > 0) {
            boolean ok = permAnn.requireAll()
                    ? Arrays.stream(permAnn.value()).allMatch(ctx::hasPerm)
                    : Arrays.stream(permAnn.value()).anyMatch(ctx::hasPerm);
            if (!ok) {
                throw ApiException.forbidden("Không đủ quyền thực hiện thao tác này");
            }
        }
        return true;
    }

    private <A extends java.lang.annotation.Annotation> A findAnnotation(HandlerMethod method, Class<A> type) {
        A ann = method.getMethodAnnotation(type);
        return ann != null ? ann : method.getBeanType().getAnnotation(type);
    }
}

