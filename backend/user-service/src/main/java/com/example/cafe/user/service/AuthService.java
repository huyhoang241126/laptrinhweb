package com.example.cafe.user.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.PhoneMasker;
import com.example.cafe.user.client.StoreClient;
import com.example.cafe.user.dto.Dtos.*;
import com.example.cafe.user.entity.UserEntity;
import com.example.cafe.user.event.UserEventPublisher;
import com.example.cafe.user.repository.UserRepository;
import com.example.cafe.user.security.JwtService;
import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class AuthService {
    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    public static final String REFRESH_PREFIX = "refresh:";
    public static final String REFRESH_USER_PREFIX = "refresh:user:";
    public static final String BLACKLIST_PREFIX = "jwt:bl:";
    public static final String LOGIN_FAIL_PREFIX = "login:fail:";
    public static final String LOGIN_LOCK_PREFIX = "login:lock:";

    public static final int MAX_LOGIN_FAILS = 5;
    public static final Duration LOGIN_FAIL_TTL = Duration.ofMinutes(15);
    public static final Duration LOGIN_LOCK_TTL = Duration.ofMinutes(5);
    static final long GUEST_TTL_MS = 4L * 3600 * 1000;

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final RoleService roles;
    private final StringRedisTemplate redis;
    private final StoreClient store;
    private final UserEventPublisher events;
    private final long refreshTtlSeconds;

    public AuthService(UserRepository users,
                       PasswordEncoder encoder,
                       JwtService jwt,
                       RoleService roles,
                       StringRedisTemplate redis,
                       StoreClient store,
                       UserEventPublisher events,
                       @Value("${jwt.refresh-ttl-seconds:604800}") long refreshTtlSeconds) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.roles = roles;
        this.redis = redis;
        this.store = store;
        this.events = events;
        this.refreshTtlSeconds = refreshTtlSeconds;
    }

    @Transactional
    public AuthResponse register(RegisterRequest r) {
        String email = r.email().trim().toLowerCase(Locale.ROOT);
        String phone = r.phone().trim();
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ApiException(ErrorCode.EMAIL_TAKEN, "Email đã được sử dụng");
        }
        if (users.existsByPhone(phone)) {
            throw new ApiException(ErrorCode.PHONE_TAKEN, "Số điện thoại đã được sử dụng");
        }
        UserEntity u = new UserEntity();
        u.setFullName(r.fullName().trim());
        u.setEmail(email);
        u.setPhone(phone);
        u.setPasswordHash(encoder.encode(r.password()));
        u.setRole("CUSTOMER");
        u.setTier("MEMBER");
        u.setPoints(0);
        UserEntity saved = users.save(u);
        events.publishUserRegistered(saved);
        log.info("Registered customer userId={} phone={}", saved.getId(), PhoneMasker.mask(saved.getPhone()));
        return authFor(saved);
    }

    public AuthResponse login(LoginRequest r) {
        String rawId = r.identifier().trim();
        String normalizedId = rawId.toLowerCase(Locale.ROOT);
        String lockKey = LOGIN_LOCK_PREFIX + normalizedId;
        String failKey = LOGIN_FAIL_PREFIX + normalizedId;

        if (redis.opsForValue().get(lockKey) != null) {
            Long ttl = redis.getExpire(lockKey);
            long retryAfter = (ttl != null && ttl > 0) ? ttl : LOGIN_LOCK_TTL.toSeconds();
            throw new ApiException(
                    ErrorCode.RATE_LIMITED,
                    "Đăng nhập sai quá nhiều lần, vui lòng thử lại sau",
                    Map.of("retryAfterSeconds", retryAfter));
        }

        UserEntity u = (rawId.contains("@")
                ? users.findByEmailIgnoreCase(rawId)
                : users.findByPhone(rawId)).orElse(null);

        if (u == null || !encoder.matches(r.password(), u.getPasswordHash())) {
            Long fails = redis.opsForValue().increment(failKey);
            if (fails != null && fails == 1L) {
                redis.expire(failKey, LOGIN_FAIL_TTL);
            }
            if (fails != null && fails >= MAX_LOGIN_FAILS) {
                redis.opsForValue().set(lockKey, "1", LOGIN_LOCK_TTL);
                redis.delete(failKey);
                log.warn("Login locked after {} failed attempts for identifier={}", fails, maskIdentifier(rawId));
                throw new ApiException(
                        ErrorCode.RATE_LIMITED,
                        "Đăng nhập sai quá 5 lần, tài khoản tạm khoá 5 phút",
                        Map.of("retryAfterSeconds", LOGIN_LOCK_TTL.toSeconds()));
            }
            log.info("Login failed for identifier={}", maskIdentifier(rawId));
            throw new ApiException(ErrorCode.BAD_CREDENTIALS, "Sai tài khoản hoặc mật khẩu");
        }

        redis.delete(failKey);
        if (!u.isActive()) {
            throw new ApiException(ErrorCode.ACCOUNT_DISABLED, "Tài khoản đã bị khoá");
        }
        log.info("Login succeeded for userId={} role={}", u.getId(), u.getRole());
        return authFor(u);
    }

    public AuthResponse guest(String tableToken) {
        StoreClient.TableSessionResponse t;
        try {
            t = store.openSession(new StoreClient.TableSessionRequest(tableToken));
        } catch (ApiException e) {
            if (e.getCode() == ErrorCode.TABLE_TOKEN_INVALID || e.getCode() == ErrorCode.NOT_FOUND) {
                throw new ApiException(ErrorCode.TABLE_TOKEN_INVALID, "Mã QR bàn không hợp lệ");
            }
            throw e;
        } catch (FeignException.NotFound e) {
            throw new ApiException(ErrorCode.TABLE_TOKEN_INVALID, "Mã QR bàn không hợp lệ");
        } catch (FeignException e) {
            if (e.status() == 400 || e.status() == 404 || e.status() == 410) {
                throw new ApiException(ErrorCode.TABLE_TOKEN_INVALID, "Mã QR bàn không hợp lệ");
            }
            throw ApiException.serviceUnavailable("Dịch vụ cửa hàng không phản hồi");
        } catch (RuntimeException e) {
            throw ApiException.serviceUnavailable("Dịch vụ cửa hàng không phản hồi");
        }

        if (t == null || t.tableId() == null || t.sessionId() == null) {
            throw new ApiException(ErrorCode.TABLE_TOKEN_INVALID, "Mã QR bàn không hợp lệ");
        }
        long branch = t.branchId() == null ? 1L : t.branchId();
        String access = jwt.issue(0L, "GUEST", List.of(), branch, t.tableId(), t.sessionId(), GUEST_TTL_MS);
        String name = t.tableName() == null ? "Khách" : "Khách " + t.tableName();
        return new AuthResponse(
                new AuthTokens(access, null, GUEST_TTL_MS / 1000),
                new AuthUser(0, name, null, null, "GUEST", List.of(), branch, t.tableId(), t.sessionId()));
    }

    /**
     * Xoay vòng refresh token (B5.3, B8):
     * - Dùng GETDEL trên refresh:{jti}.
     * - Nếu token hợp lệ chữ ký nhưng key không còn -> phát hiện dùng lại -> thu hồi toàn bộ refresh token của user.
     */
    public AuthTokens refresh(String refreshToken) {
        JwtService.RefreshClaims claims = jwt.parseRefresh(refreshToken);
        long userId = claims.userId();
        String jti = claims.jti();

        String val = redis.opsForValue().getAndDelete(REFRESH_PREFIX + jti);
        if (val == null) {
            revokeAllRefreshTokens(userId);
            log.warn("Refresh token reuse detected for userId={}, revoked all active sessions", userId);
            throw new ApiException(ErrorCode.TOKEN_INVALID, "Refresh token không hợp lệ hoặc đã được sử dụng lại");
        }

        redis.opsForSet().remove(REFRESH_USER_PREFIX + userId, jti);

        UserEntity u = users.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID, "Refresh token không hợp lệ"));
        if (!u.isActive()) {
            revokeAllRefreshTokens(userId);
            throw new ApiException(ErrorCode.ACCOUNT_DISABLED, "Tài khoản đã bị khoá");
        }
        return tokensFor(u);
    }

    public void logout(String bearer, String refreshToken) {
        Long userId = null;
        if (bearer != null && bearer.startsWith("Bearer ")) {
            try {
                JwtService.TokenClaims c = jwt.parse(bearer.substring(7));
                userId = c.userId();
                long ttlMs = c.expiresAt().getTime() - System.currentTimeMillis();
                if (ttlMs > 0) {
                    redis.opsForValue().set(BLACKLIST_PREFIX + c.jti(), "1", Duration.ofMillis(ttlMs));
                }
            } catch (ApiException ignored) {
                // Access token đã hết hạn hoặc không hợp lệ: bỏ qua blacklist
            }
        }
        if (refreshToken != null && !refreshToken.isBlank()) {
            try {
                JwtService.RefreshClaims rc = jwt.parseRefresh(refreshToken);
                if (userId == null || userId.equals(rc.userId())) {
                    redis.delete(REFRESH_PREFIX + rc.jti());
                    redis.opsForSet().remove(REFRESH_USER_PREFIX + rc.userId(), rc.jti());
                }
            } catch (ApiException ignored) {
                // Refresh token đã hết hạn hoặc không hợp lệ
            }
        }
        if (userId != null) {
            log.info("Logged out userId={}", userId);
        }
    }

    public void revokeAllRefreshTokens(long userId) {
        String userSetKey = REFRESH_USER_PREFIX + userId;
        Set<String> jtis = redis.opsForSet().members(userSetKey);
        if (jtis != null && !jtis.isEmpty()) {
            List<String> keys = jtis.stream().map(j -> REFRESH_PREFIX + j).toList();
            redis.delete(keys);
        }
        redis.delete(userSetKey);
    }

    public AuthResponse authFor(UserEntity u) {
        List<String> perms = roles.permsOf(u.getRole());
        AuthTokens tokens = tokensFor(u, perms);
        return new AuthResponse(
                tokens,
                new AuthUser(u.getId(), u.getFullName(), u.getEmail(), u.getPhone(), u.getRole(),
                        perms, u.getBranchId(), null, null));
    }

    private AuthTokens tokensFor(UserEntity u) {
        return tokensFor(u, roles.permsOf(u.getRole()));
    }

    private AuthTokens tokensFor(UserEntity u, List<String> perms) {
        String access = jwt.issueAccess(u.getId(), u.getRole(), perms, u.getBranchId());
        String jti = UUID.randomUUID().toString();
        Duration refreshTtl = Duration.ofSeconds(refreshTtlSeconds);
        String refresh = jwt.issueRefresh(u.getId(), jti, refreshTtl.toMillis());

        redis.opsForValue().set(REFRESH_PREFIX + jti, String.valueOf(u.getId()), refreshTtl);
        String userSetKey = REFRESH_USER_PREFIX + u.getId();
        redis.opsForSet().add(userSetKey, jti);
        redis.expire(userSetKey, refreshTtl);

        return new AuthTokens(access, refresh, jwt.accessTtlSeconds());
    }

    private String maskIdentifier(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return "***";
        }
        if (identifier.contains("@")) {
            int at = identifier.indexOf('@');
            String local = identifier.substring(0, at);
            String domain = identifier.substring(at);
            if (local.length() <= 2) {
                return "**" + domain;
            }
            return local.charAt(0) + "***" + local.charAt(local.length() - 1) + domain;
        }
        return PhoneMasker.mask(identifier);
    }
}
