package com.example.cafe.user.security;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {
    private static final String SECRET = Base64.getEncoder()
            .encodeToString("super-secret-jwt-key-for-unit-tests-2026-moc-cafe".getBytes());

    @Test
    void startupRejectsMissingChangeMeOrWeakSecret() {
        assertThrows(IllegalStateException.class, () -> new JwtService(null, 900L));
        assertThrows(IllegalStateException.class, () -> new JwtService("", 900L));
        assertThrows(IllegalStateException.class, () -> new JwtService("   ", 900L));
        assertThrows(IllegalStateException.class, () -> new JwtService("CHANGE_ME", 900L));
        assertThrows(IllegalStateException.class, () -> new JwtService("change_me", 900L));
        assertThrows(IllegalStateException.class, () -> new JwtService("short-secret-under-32-bytes", 900L));
        assertThrows(IllegalStateException.class, () -> new JwtService("1234567890123456789012345678901", 900L));
    }

    @Test
    void issueAndParseAccessToken() {
        JwtService jwt = new JwtService(SECRET, 900L);
        assertEquals(900L, jwt.accessTtlSeconds());
        String token = jwt.issueAccess(42L, "CASHIER", List.of("PAYMENT_TAKE", "ORDER_CONFIRM"), 1L);
        JwtService.TokenClaims claims = jwt.parse(token);

        assertEquals(42L, claims.userId());
        assertEquals("CASHIER", claims.role());
        assertEquals(List.of("PAYMENT_TAKE", "ORDER_CONFIRM"), claims.perms());
        assertEquals(1L, claims.branchId());
        assertNull(claims.tableId());
        assertNull(claims.sessionId());
        assertNotNull(claims.jti());
        assertTrue(claims.expiresAt().getTime() > System.currentTimeMillis());
    }

    @Test
    void issueAndParseGuestToken() {
        JwtService jwt = new JwtService(SECRET, 900L);
        String token = jwt.issue(0L, "GUEST", List.of(), 1L, 7L, "sess-abc-123", 14_400_000L);
        JwtService.TokenClaims claims = jwt.parse(token);

        assertEquals(0L, claims.userId());
        assertEquals("GUEST", claims.role());
        assertTrue(claims.perms().isEmpty());
        assertEquals(1L, claims.branchId());
        assertEquals(7L, claims.tableId());
        assertEquals("sess-abc-123", claims.sessionId());
    }

    @Test
    void issueAndParseRefreshToken() {
        JwtService jwt = new JwtService(SECRET, 900L);
        String refresh = jwt.issueRefresh(99L, "jti-123", 604_800_000L);

        JwtService.RefreshClaims rc = jwt.parseRefresh(refresh);
        assertEquals(99L, rc.userId());
        assertEquals("jti-123", rc.jti());
        assertTrue(rc.expiresAt().getTime() > System.currentTimeMillis());

        // Refresh token must not be accepted as access token
        ApiException ex = assertThrows(ApiException.class, () -> jwt.parse(refresh));
        assertEquals(ErrorCode.TOKEN_INVALID, ex.getCode());
    }

    @Test
    void expiredTokenThrowsTokenExpired() {
        JwtService jwt = new JwtService(SECRET, 900L);
        String expired = jwt.issue(1L, "CUSTOMER", List.of(), 1L, null, null, -1_000L);

        ApiException ex = assertThrows(ApiException.class, () -> jwt.parse(expired));
        assertEquals(401, ex.getStatus());
        assertEquals(ErrorCode.TOKEN_EXPIRED, ex.getCode());
    }

    @Test
    void malformedTokenThrowsTokenInvalid() {
        JwtService jwt = new JwtService(SECRET, 900L);

        ApiException ex = assertThrows(ApiException.class, () -> jwt.parse("not.a.valid.jwt"));
        assertEquals(401, ex.getStatus());
        assertEquals(ErrorCode.TOKEN_INVALID, ex.getCode());
    }
}
