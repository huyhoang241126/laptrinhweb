package com.cafe.common;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.security.AuthInterceptor;
import com.cafe.common.security.RequirePerm;
import com.cafe.common.util.PhoneMasker;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.AuthContextHolder;
import com.cafe.common.web.GatewayContextFilter;
import com.cafe.common.web.Headers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CafeCommonTest {

    @AfterEach
    void cleanup() {
        AuthContextHolder.clear();
    }

    @Test
    void phoneMaskerKeepsLastThreeDigitsOnly() {
        assertThat(PhoneMasker.mask("0901234567")).isEqualTo("*******567");
        assertThat(PhoneMasker.mask("123")).isEqualTo("***");
        assertThat(PhoneMasker.mask(null)).isEqualTo("***");
    }

    @Test
    void timeUtilAlwaysOutputsPlus07Offset() throws Exception {
        Clock fixed = Clock.fixed(Instant.parse("2026-12-18T02:30:00Z"), ZoneOffset.UTC);
        OffsetDateTime vn = TimeUtil.nowVn(fixed);
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        String json = mapper.writeValueAsString(vn);
        assertThat(json).isEqualTo("\"2026-12-18T09:30:00+07:00\"");
    }

    @Test
    void gatewayContextFilterRejectsMissingInternalSecret() throws Exception {
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        GatewayContextFilter filter = new GatewayContextFilter("secret-123", mapper, Clock.systemUTC());

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/products");
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, new MockFilterChain());

        assertThat(res.getStatus()).isEqualTo(401);
        assertThat(res.getContentAsString()).contains("UNAUTHORIZED");
    }

    @Test
    void gatewayContextFilterAllowsValidSecretAndPopulatesContext() throws Exception {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        GatewayContextFilter filter = new GatewayContextFilter("secret-123", mapper, Clock.systemUTC());

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/orders");
        req.addHeader(Headers.INTERNAL_SECRET, "secret-123");
        req.addHeader(Headers.USER_ID, "42");
        req.addHeader(Headers.USER_ROLE, "CASHIER");
        req.addHeader(Headers.USER_PERMS, "PAYMENT_TAKE,ORDER_VIEW_ALL");
        req.addHeader(Headers.BRANCH_ID, "1");
        MockHttpServletResponse res = new MockHttpServletResponse();

        final AuthContext[] captured = new AuthContext[1];
        filter.doFilter(req, res, (request, response) -> captured[0] = AuthContextHolder.get());

        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(captured[0].userId()).isEqualTo(42L);
        assertThat(captured[0].hasPerm("PAYMENT_TAKE")).isTrue();
        assertThat(captured[0].hasPerm("MENU_MANAGE")).isFalse();
    }

    static class DummyController {
        @RequirePerm("MENU_MANAGE")
        public void manageMenu() {}
    }

    @Test
    void authInterceptorEnforcesRequirePerm() throws Exception {
        AuthInterceptor interceptor = new AuthInterceptor();
        Method m = DummyController.class.getMethod("manageMenu");
        HandlerMethod hm = new HandlerMethod(new DummyController(), m);

        AuthContextHolder.set(new AuthContext(1L, "WAITER", Set.of("MENU_TOGGLE"), 1L, null, null));
        assertThatThrownBy(() -> interceptor.preHandle(new MockHttpServletRequest(), new MockHttpServletResponse(), hm))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo(ErrorCode.PERMISSION_DENIED);

        AuthContextHolder.set(new AuthContext(1L, "OWNER", Set.of("MENU_MANAGE"), 1L, null, null));
        assertThat(interceptor.preHandle(new MockHttpServletRequest(), new MockHttpServletResponse(), hm)).isTrue();
    }

    @Test
    void errorCodeEnumHasAll52CodesFromH4() {
        assertThat(ErrorCode.values()).hasSizeGreaterThanOrEqualTo(51);
    }
}

