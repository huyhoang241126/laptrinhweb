package com.example.cafe.user.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.example.cafe.user.client.StoreClient;
import com.example.cafe.user.dto.Dtos.*;
import com.example.cafe.user.entity.UserEntity;
import com.example.cafe.user.event.UserEventPublisher;
import com.example.cafe.user.repository.UserRepository;
import com.example.cafe.user.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthServiceTest {
    private static final String SECRET = Base64.getEncoder()
            .encodeToString("super-secret-jwt-key-for-auth-service-unit-tests-2026".getBytes());

    private UserRepository users;
    private PasswordEncoder encoder;
    private JwtService jwt;
    private RoleService roles;
    private StoreClient store;
    private UserEventPublisher events;
    private AuthService authService;

    private Map<String, String> kvStore;
    private Map<String, Set<String>> setStore;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        encoder = new BCryptPasswordEncoder();
        jwt = new JwtService(SECRET, 900L);
        roles = mock(RoleService.class);
        when(roles.permsOf(anyString())).thenReturn(List.of());
        store = mock(StoreClient.class);
        events = mock(UserEventPublisher.class);

        kvStore = new HashMap<>();
        setStore = new HashMap<>();

        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        SetOperations<String, String> setOps = mock(SetOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(redis.opsForSet()).thenReturn(setOps);

        when(valueOps.get(anyString())).thenAnswer(inv -> kvStore.get(inv.getArgument(0)));
        doAnswer(inv -> {
            kvStore.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(valueOps).set(anyString(), anyString(), any(Duration.class));
        when(valueOps.getAndDelete(anyString())).thenAnswer(inv -> kvStore.remove(inv.getArgument(0)));
        when(valueOps.increment(anyString())).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            long next = Long.parseLong(kvStore.getOrDefault(k, "0")) + 1L;
            kvStore.put(k, String.valueOf(next));
            return next;
        });

        when(setOps.add(anyString(), any(String[].class))).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            Object[] args = inv.getArguments();
            Set<String> s = setStore.computeIfAbsent(k, x -> new HashSet<>());
            long added = 0;
            for (int i = 1; i < args.length; i++) {
                if (args[i] instanceof String[] arr) {
                    for (String v : arr) {
                        if (s.add(v)) added++;
                    }
                } else if (args[i] != null && s.add(String.valueOf(args[i]))) {
                    added++;
                }
            }
            return added;
        });
        when(setOps.members(anyString())).thenAnswer(inv -> {
            Set<String> s = setStore.get(inv.getArgument(0));
            return s == null ? Set.of() : new HashSet<>(s);
        });
        when(setOps.remove(anyString(), any(Object[].class))).thenAnswer(inv -> {
            Set<String> s = setStore.get(inv.getArgument(0));
            if (s == null) return 0L;
            Object[] args = inv.getArguments();
            long removed = 0;
            for (int i = 1; i < args.length; i++) {
                if (args[i] instanceof Object[] arr) {
                    for (Object v : arr) {
                        if (s.remove(String.valueOf(v))) removed++;
                    }
                } else if (args[i] != null && s.remove(String.valueOf(args[i]))) {
                    removed++;
                }
            }
            return removed;
        });

        when(redis.delete(anyString())).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            boolean r1 = kvStore.remove(k) != null;
            boolean r2 = setStore.remove(k) != null;
            return r1 || r2;
        });
        when(redis.delete(anyCollection())).thenAnswer(inv -> {
            Collection<String> keys = inv.getArgument(0);
            long count = 0;
            for (String k : keys) {
                if (kvStore.remove(k) != null || setStore.remove(k) != null) count++;
            }
            return count;
        });
        when(redis.getExpire(anyString())).thenReturn(300L);
        when(redis.expire(anyString(), any(Duration.class))).thenReturn(true);

        authService = new AuthService(users, encoder, jwt, roles, redis, store, events, 604800L);
    }

    @Test
    void loginLocksAfterFiveFailedAttemptsAndReturns429() throws Exception {
        UserEntity u = sampleUser(10L, "alice@cafe.local", "0901234567", "Secret123", "CUSTOMER");
        when(users.findByEmailIgnoreCase("alice@cafe.local")).thenReturn(Optional.of(u));

        for (int i = 1; i <= 4; i++) {
            ApiException ex = assertThrows(ApiException.class,
                    () -> authService.login(new LoginRequest("alice@cafe.local", "WrongPass1")));
            assertEquals(401, ex.getStatus());
            assertEquals(ErrorCode.BAD_CREDENTIALS, ex.getCode());
        }

        // 5th failure triggers lock and returns 429 RATE_LIMITED with retryAfterSeconds
        ApiException fifth = assertThrows(ApiException.class,
                () -> authService.login(new LoginRequest("alice@cafe.local", "WrongPass1")));
        assertEquals(429, fifth.getStatus());
        assertEquals(ErrorCode.RATE_LIMITED, fifth.getCode());
        assertEquals(300L, fifth.getDetails().get("retryAfterSeconds"));
        assertTrue(kvStore.containsKey("login:lock:alice@cafe.local"));

        // Even with the right password while locked -> 429 RATE_LIMITED
        ApiException locked = assertThrows(ApiException.class,
                () -> authService.login(new LoginRequest("alice@cafe.local", "Secret123")));
        assertEquals(429, locked.getStatus());
        assertEquals(ErrorCode.RATE_LIMITED, locked.getCode());
        assertNotNull(locked.getDetails().get("retryAfterSeconds"));
    }

    @Test
    void refreshReuseRevokesAllUserRefreshTokensAndThrows401() throws Exception {
        UserEntity u = sampleUser(20L, "bob@cafe.local", "0909876543", "Secret123", "CUSTOMER");
        when(users.findByEmailIgnoreCase("bob@cafe.local")).thenReturn(Optional.of(u));
        when(users.findById(20L)).thenReturn(Optional.of(u));

        // Login from two sessions (device A and device B)
        AuthResponse sessionA = authService.login(new LoginRequest("bob@cafe.local", "Secret123"));
        AuthResponse sessionB = authService.login(new LoginRequest("bob@cafe.local", "Secret123"));

        String refreshA1 = sessionA.tokens().refreshToken();
        String refreshB1 = sessionB.tokens().refreshToken();

        // Rotate session A legitimately -> gets refreshA2
        AuthTokens rotatedA = authService.refresh(refreshA1);
        assertNotNull(rotatedA.refreshToken());
        assertNotEquals(refreshA1, rotatedA.refreshToken());

        // Attacker replays old refreshA1 -> reuse detected -> revokes refreshA2 and refreshB1
        ApiException reuseEx = assertThrows(ApiException.class, () -> authService.refresh(refreshA1));
        assertEquals(401, reuseEx.getStatus());
        assertEquals(ErrorCode.TOKEN_INVALID, reuseEx.getCode());

        // Both active tokens (rotatedA and sessionB) must now be revoked!
        ApiException exA2 = assertThrows(ApiException.class, () -> authService.refresh(rotatedA.refreshToken()));
        assertEquals(ErrorCode.TOKEN_INVALID, exA2.getCode());

        ApiException exB1 = assertThrows(ApiException.class, () -> authService.refresh(refreshB1));
        assertEquals(ErrorCode.TOKEN_INVALID, exB1.getCode());
    }

    @Test
    void logoutBlacklistsAccessTokenAndRemovesRefreshToken() throws Exception {
        UserEntity u = sampleUser(30L, "carol@cafe.local", "0912345678", "Secret123", "CUSTOMER");
        when(users.findByEmailIgnoreCase("carol@cafe.local")).thenReturn(Optional.of(u));

        AuthResponse res = authService.login(new LoginRequest("carol@cafe.local", "Secret123"));
        JwtService.TokenClaims accessClaims = jwt.parse(res.tokens().accessToken());
        JwtService.RefreshClaims refreshClaims = jwt.parseRefresh(res.tokens().refreshToken());

        authService.logout("Bearer " + res.tokens().accessToken(), res.tokens().refreshToken());

        assertEquals("1", kvStore.get("jwt:bl:" + accessClaims.jti()));
        assertNull(kvStore.get("refresh:" + refreshClaims.jti()));
    }

    @Test
    void guestCallsStoreInternalTablesSessionAndIssues4hToken() {
        when(store.openSession(new StoreClient.TableSessionRequest("qr-table-5")))
                .thenReturn(new StoreClient.TableSessionResponse(5L, "Bàn 5", 1L, "sess-555"));

        AuthResponse res = authService.guest("qr-table-5");

        assertNull(res.tokens().refreshToken());
        assertEquals(14400L, res.tokens().expiresIn());
        assertEquals("GUEST", res.user().role());
        assertEquals(5L, res.user().tableId());
        assertEquals("sess-555", res.user().sessionId());

        JwtService.TokenClaims claims = jwt.parse(res.tokens().accessToken());
        assertEquals("GUEST", claims.role());
        assertEquals(5L, claims.tableId());
        assertEquals("sess-555", claims.sessionId());
    }

    @Test
    void logsNeverExposePasswordsTokensOrRawPhones() throws Exception {
        Logger logger = (Logger) LoggerFactory.getLogger(AuthService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        try {
            String rawPassword = "SuperSecretPassword99!";
            String rawPhone = "0987654321";
            UserEntity saved = sampleUser(40L, "dave@cafe.local", rawPhone, rawPassword, "CUSTOMER");

            when(users.existsByEmailIgnoreCase("dave@cafe.local")).thenReturn(false);
            when(users.existsByPhone(rawPhone)).thenReturn(false);
            when(users.save(any(UserEntity.class))).thenReturn(saved);
            when(users.findByPhone(rawPhone)).thenReturn(Optional.of(saved));
            when(users.findById(40L)).thenReturn(Optional.of(saved));

            AuthResponse reg = authService.register(new RegisterRequest("Dave", "dave@cafe.local", rawPhone, rawPassword));
            assertThrows(ApiException.class, () -> authService.login(new LoginRequest(rawPhone, "WrongSecret99!")));
            AuthResponse login = authService.login(new LoginRequest(rawPhone, rawPassword));
            AuthTokens refreshed = authService.refresh(login.tokens().refreshToken());
            authService.logout("Bearer " + refreshed.accessToken(), refreshed.refreshToken());

            List<String> messages = appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
            assertFalse(messages.isEmpty());

            for (String msg : messages) {
                assertFalse(msg.contains(rawPassword), "Log leaked password: " + msg);
                assertFalse(msg.contains("WrongSecret99!"), "Log leaked wrong password: " + msg);
                assertFalse(msg.contains(rawPhone), "Log leaked raw phone: " + msg);
                assertFalse(msg.contains(reg.tokens().accessToken()), "Log leaked access token: " + msg);
                assertFalse(msg.contains(reg.tokens().refreshToken()), "Log leaked refresh token: " + msg);
                assertFalse(msg.contains(login.tokens().accessToken()), "Log leaked access token: " + msg);
                assertFalse(msg.contains(login.tokens().refreshToken()), "Log leaked refresh token: " + msg);
                assertFalse(msg.contains(refreshed.accessToken()), "Log leaked refreshed access token: " + msg);
                assertFalse(msg.contains(refreshed.refreshToken()), "Log leaked refreshed refresh token: " + msg);
            }
        } finally {
            logger.detachAppender(appender);
        }
    }

    private UserEntity sampleUser(long id, String email, String phone, String rawPassword, String role) throws Exception {
        UserEntity u = new UserEntity();
        Field idField = UserEntity.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(u, id);
        u.setFullName("Test User");
        u.setEmail(email);
        u.setPhone(phone);
        u.setPasswordHash(encoder.encode(rawPassword));
        u.setRole(role);
        u.setStatus("ACTIVE");
        u.setBranchId(1L);
        return u;
    }
}
