package com.example.cafe.user.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.example.cafe.user.dto.Dtos.ApprovalCode;
import com.example.cafe.user.dto.Dtos.ApprovalRequest;
import com.example.cafe.user.dto.Dtos.ApprovalVerifyRequest;
import com.example.cafe.user.event.UserEventPublisher;
import com.example.cafe.user.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ApprovalServiceTest {
    private ApprovalService service;
    private Map<String, String> store;
    private UserEventPublisher events;
    private AuthContext manager;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        store = new HashMap<>();
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            String v = inv.getArgument(1);
            Duration ttl = inv.getArgument(2);
            assertTrue(k.startsWith("approval:"));
            assertEquals(Duration.ofSeconds(300), ttl);
            if (store.containsKey(k)) return false;
            store.put(k, v);
            return true;
        });
        when(ops.getAndDelete(anyString())).thenAnswer(inv -> store.remove(inv.getArgument(0)));

        events = mock(UserEventPublisher.class);
        UserRepository users = mock(UserRepository.class);
        when(users.findById(anyLong())).thenReturn(Optional.empty());
        manager = new AuthContext(5L, "SHIFT_MANAGER", Set.of("APPROVAL_ISSUE"), 1L, null, null);
        service = new ApprovalService(redis, new ObjectMapper(), events, users, Clock.system(TimeUtil.VN_ZONE));
    }

    @Test
    void issueGeneratesSixDigitCodeAndConsumeOnceViaGetDel() {
        ApprovalCode code = service.issue(new ApprovalRequest("CANCEL_PAID_ORDER", 101L), manager);

        assertTrue(code.code().matches("\\d{6}"));
        assertEquals("CANCEL_PAID_ORDER", code.purpose());
        assertEquals(101L, code.orderId());
        assertNotNull(code.expiresAt());

        String storedJson = store.get("approval:" + code.code());
        assertNotNull(storedJson);
        assertTrue(storedJson.contains("\"issuerId\":5"));
        assertTrue(storedJson.contains("\"orderId\":101"));

        verify(events).publishAudit(eq(manager), isNull(), eq("APPROVAL_ISSUED"), eq("ORDER"),
                eq("101"), isNull(), argThat(m -> !m.containsKey("code") && Long.valueOf(101L).equals(m.get("orderId"))), isNull());

        assertDoesNotThrow(() -> service.consume(new ApprovalVerifyRequest(code.code(), "CANCEL_PAID_ORDER", 101L)));

        // Reusing the same code must fail with 403 APPROVAL_INVALID
        ApiException reuse = assertThrows(ApiException.class,
                () -> service.consume(new ApprovalVerifyRequest(code.code(), "CANCEL_PAID_ORDER", 101L)));
        assertEquals(403, reuse.getStatus());
        assertEquals(ErrorCode.APPROVAL_INVALID, reuse.getCode());
    }

    @Test
    void consumeFailsWhenPurposeMismatch() {
        ApprovalCode code = service.issue(new ApprovalRequest("REFUND", 55L), manager);

        ApiException ex = assertThrows(ApiException.class,
                () -> service.consume(new ApprovalVerifyRequest(code.code(), "CANCEL_PAID_ORDER", 55L)));
        assertEquals(403, ex.getStatus());
        assertEquals(ErrorCode.APPROVAL_INVALID, ex.getCode());
    }

    @Test
    void consumeFailsWhenOrderIdMismatch() {
        ApprovalCode code = service.issue(new ApprovalRequest("CANCEL_PAID_ORDER", 55L), manager);

        ApiException ex = assertThrows(ApiException.class,
                () -> service.consume(new ApprovalVerifyRequest(code.code(), "CANCEL_PAID_ORDER", 99L)));
        assertEquals(403, ex.getStatus());
        assertEquals(ErrorCode.APPROVAL_INVALID, ex.getCode());
    }

    @Test
    void issueRejectsInvalidPurpose() {
        ApiException ex = assertThrows(ApiException.class,
                () -> service.issue(new ApprovalRequest("UNKNOWN", 1L), manager));
        assertEquals(400, ex.getStatus());
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.getCode());
    }
}
