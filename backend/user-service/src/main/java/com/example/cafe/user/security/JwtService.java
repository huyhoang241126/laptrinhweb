package com.example.cafe.user.security;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/** Cấp/đọc JWT chuẩn (HS256): sub=userId, role, perms[], branchId, tableId, sessionId, jti, exp. */
@Component
public class JwtService {
    public record TokenClaims(long userId, String role, List<String> perms, Long branchId, Long tableId,
                              String sessionId, String jti, Date expiresAt) {}

    public record RefreshClaims(long userId, String jti, Date expiresAt) {}

    private static final String TOKEN_TYPE_REFRESH = "refresh";

    private final SecretKey key;
    private final long accessTtlSeconds;

    public JwtService(@Value("${jwt.secret:}") String secret,
                      @Value("${jwt.access-ttl-seconds:900}") long accessTtlSeconds) {
        this.key = keyOf(secret);
        this.accessTtlSeconds = accessTtlSeconds;
    }

    public static SecretKey keyOf(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET must be configured");
        }
        String trimmed = secret.trim();
        if ("CHANGE_ME".equalsIgnoreCase(trimmed)) {
            throw new IllegalStateException("JWT_SECRET must not be CHANGE_ME");
        }
        byte[] b;
        try {
            b = Decoders.BASE64.decode(trimmed);
            if (b.length < 32) {
                b = trimmed.getBytes(StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            b = trimmed.getBytes(StandardCharsets.UTF_8);
        }
        if (b.length < 32) {
            throw new IllegalStateException("JWT_SECRET must be at least 32 bytes");
        }
        return Keys.hmacShaKeyFor(b);
    }

    public long accessTtlSeconds() {
        return accessTtlSeconds;
    }

    public String issue(long userId, String role, List<String> perms, Long branchId, Long tableId, String sessionId,
                        long ttlMs) {
        long now = System.currentTimeMillis();
        var b = Jwts.builder()
                .subject(String.valueOf(userId))
                .id(UUID.randomUUID().toString())
                .claim("role", role)
                .claim("perms", perms)
                .claim("branchId", branchId)
                .issuedAt(new Date(now))
                .expiration(new Date(now + ttlMs));
        if (tableId != null) b.claim("tableId", tableId);
        if (sessionId != null) b.claim("sessionId", sessionId);
        return b.signWith(key, Jwts.SIG.HS256).compact();
    }

    public String issueAccess(long userId, String role, List<String> perms, Long branchId) {
        return issue(userId, role, perms, branchId, null, null, accessTtlSeconds * 1000L);
    }

    public String issueRefresh(long userId, String jti, long ttlMs) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .id(jti)
                .claim("type", TOKEN_TYPE_REFRESH)
                .issuedAt(new Date(now))
                .expiration(new Date(now + ttlMs))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    public TokenClaims parse(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (TOKEN_TYPE_REFRESH.equals(c.get("type", String.class))) {
                throw new ApiException(ErrorCode.TOKEN_INVALID, "Token không hợp lệ");
            }
            @SuppressWarnings("unchecked") List<String> perms = c.get("perms", List.class);
            Number branch = c.get("branchId", Number.class);
            Number table = c.get("tableId", Number.class);
            return new TokenClaims(Long.parseLong(c.getSubject()), c.get("role", String.class),
                    perms == null ? List.of() : perms, branch == null ? null : branch.longValue(),
                    table == null ? null : table.longValue(), c.get("sessionId", String.class), c.getId(), c.getExpiration());
        } catch (ApiException e) {
            throw e;
        } catch (ExpiredJwtException e) {
            throw new ApiException(ErrorCode.TOKEN_EXPIRED, "Phiên đăng nhập đã hết hạn");
        } catch (JwtException | IllegalArgumentException e) {
            throw new ApiException(ErrorCode.TOKEN_INVALID, "Token không hợp lệ");
        }
    }

    public RefreshClaims parseRefresh(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (!TOKEN_TYPE_REFRESH.equals(c.get("type", String.class)) || c.getId() == null || c.getId().isBlank()) {
                throw new ApiException(ErrorCode.TOKEN_INVALID, "Refresh token không hợp lệ");
            }
            return new RefreshClaims(Long.parseLong(c.getSubject()), c.getId(), c.getExpiration());
        } catch (ApiException e) {
            throw e;
        } catch (JwtException | IllegalArgumentException e) {
            throw new ApiException(ErrorCode.TOKEN_INVALID, "Refresh token không hợp lệ");
        }
    }
}
