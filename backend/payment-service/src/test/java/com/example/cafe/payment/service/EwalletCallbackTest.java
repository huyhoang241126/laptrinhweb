package com.example.cafe.payment.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.payment.client.OrderClient;
import com.example.cafe.payment.client.UserClient;
import com.example.cafe.payment.dto.PaymentDtos.PaymentMethod;
import com.example.cafe.payment.dto.PaymentDtos.PaymentState;
import com.example.cafe.payment.entity.EwalletSessionEntity;
import com.example.cafe.payment.entity.PaymentEntity;
import com.example.cafe.payment.repository.EwalletSessionRepository;
import com.example.cafe.payment.repository.PaymentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EwalletCallbackTest {

    private static final String SECRET = "test-ewallet-hmac-secret-1234567890-abcdef";

    @Mock private PaymentRepository paymentRepo;
    @Mock private EwalletSessionRepository ewalletSessionRepo;
    @Mock private InvoiceNumberGenerator invoiceGen;
    @Mock private OutboxRelay outboxRelay;
    @Mock private BranchPaymentConfigCache branchConfigCache;
    @Mock private OrderClient orderClient;
    @Mock private UserClient userClient;

    private ObjectMapper objectMapper;
    private Clock clock;
    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        clock = Clock.fixed(Instant.parse("2026-12-19T02:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        paymentService = new PaymentService(
                paymentRepo, ewalletSessionRepo, invoiceGen, outboxRelay,
                branchConfigCache, orderClient, userClient, objectMapper, clock, SECRET
        );
    }

    @Test
    void validHmacSignatureSucceedsAndPublishesOutboxAndSyncsOrder() {
        PaymentEntity pending = new PaymentEntity();
        pending.setId(501L);
        pending.setOrderId(99L);
        pending.setMethod(PaymentMethod.E_WALLET);
        pending.setAmount(85000L);
        pending.setStatus(PaymentState.PENDING);
        pending.setReference("MOMO_MOCK");
        pending.setPaymentVersion(1L);
        pending.setCreatedAt(clock.instant());

        EwalletSessionEntity session = new EwalletSessionEntity();
        session.setId(10L);
        session.setPaymentId(501L);
        session.setOrderId(99L);
        session.setProvider("MOMO_MOCK");
        session.setCheckoutPath("/pay/mock/501");
        session.setStatus("PENDING");

        OrderClient.OrderInfo order = new OrderClient.OrderInfo(
                99L, "MC-261219-0001", 1L, "PICKUP", "TAKE_AWAY", "CONFIRMED",
                "UNPAID", null, 7L, "An", "0901234567", null, null, null,
                List.of(), 85000L, 0L, 0L, 0L, 85000L, 0L
        );

        when(paymentRepo.findById(501L)).thenReturn(Optional.of(pending));
        when(ewalletSessionRepo.findByPaymentId(501L)).thenReturn(Optional.of(session));
        when(orderClient.getOrder(99L)).thenReturn(order);
        when(paymentRepo.findMaxPaymentVersionByOrderId(99L)).thenReturn(1L);
        when(invoiceGen.nextNumber()).thenReturn("HD-261219-0001");
        when(paymentRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        String rawBody = "{\"paymentId\":501,\"result\":\"SUCCEEDED\",\"reference\":\"MOMO-TX-1\"}";
        String sig = EwalletSignatureUtil.sign(rawBody, SECRET);

        paymentService.handleEwalletCallback(rawBody, sig);

        assertEquals(PaymentState.SUCCEEDED, pending.getStatus());
        assertEquals("HD-261219-0001", pending.getInvoiceNumber());
        assertEquals("MOMO-TX-1", pending.getReference());
        assertEquals(2L, pending.getPaymentVersion());
        assertEquals("SUCCEEDED", session.getStatus());

        verify(outboxRelay).enqueue(eq(Topics.PAYMENT_EVENTS), eq("99"), eq(EventPayloads.PAYMENT_COMPLETED), any());
        verify(outboxRelay).enqueue(eq(Topics.AUDIT_EVENTS), eq("99"), eq(EventPayloads.AUDIT_RECORDED), any());

        ArgumentCaptor<OrderClient.UpdatePaymentStatusRequest> reqCap =
                ArgumentCaptor.forClass(OrderClient.UpdatePaymentStatusRequest.class);
        verify(orderClient).updatePaymentStatus(eq(99L), reqCap.capture());
        assertEquals("PAID", reqCap.getValue().paymentStatus());
        assertEquals(85000L, reqCap.getValue().paidTotal());
        assertEquals("E_WALLET", reqCap.getValue().paymentMethod());
        assertEquals(2L, reqCap.getValue().version());
    }

    @Test
    void tamperedBodyReturns401Unauthorized() {
        String originalBody = "{\"paymentId\":501,\"result\":\"FAILED\",\"reference\":\"X\"}";
        String sig = EwalletSignatureUtil.sign(originalBody, SECRET);
        String tamperedBody = "{\"paymentId\":501,\"result\":\"SUCCEEDED\",\"reference\":\"X\"}";

        ApiException ex = assertThrows(ApiException.class,
                () -> paymentService.handleEwalletCallback(tamperedBody, sig));
        assertEquals(401, ex.getStatus());
        assertEquals(ErrorCode.UNAUTHORIZED, ex.getCode());
        verifyNoInteractions(paymentRepo, outboxRelay, orderClient);
    }

    @Test
    void wrongOrMissingSignatureReturns401Unauthorized() {
        String rawBody = "{\"paymentId\":501,\"result\":\"SUCCEEDED\"}";

        ApiException missing = assertThrows(ApiException.class,
                () -> paymentService.handleEwalletCallback(rawBody, null));
        assertEquals(401, missing.getStatus());
        assertEquals(ErrorCode.UNAUTHORIZED, missing.getCode());

        ApiException wrong = assertThrows(ApiException.class,
                () -> paymentService.handleEwalletCallback(rawBody, "deadbeef0000"));
        assertEquals(401, wrong.getStatus());
        assertEquals(ErrorCode.UNAUTHORIZED, wrong.getCode());
    }

    @Test
    void failedCallbackMarksPaymentAndSessionFailedWithoutOutbox() {
        PaymentEntity pending = new PaymentEntity();
        pending.setId(502L);
        pending.setOrderId(100L);
        pending.setMethod(PaymentMethod.E_WALLET);
        pending.setAmount(45000L);
        pending.setStatus(PaymentState.PENDING);

        EwalletSessionEntity session = new EwalletSessionEntity();
        session.setPaymentId(502L);
        session.setStatus("PENDING");

        when(paymentRepo.findById(502L)).thenReturn(Optional.of(pending));
        when(ewalletSessionRepo.findByPaymentId(502L)).thenReturn(Optional.of(session));

        String rawBody = "{\"paymentId\":502,\"result\":\"FAILED\"}";
        String sig = EwalletSignatureUtil.sign(rawBody, SECRET);

        paymentService.handleEwalletCallback(rawBody, sig);

        assertEquals(PaymentState.FAILED, pending.getStatus());
        assertEquals("FAILED", session.getStatus());
        assertNull(pending.getInvoiceNumber());
        verifyNoInteractions(outboxRelay, orderClient, invoiceGen);
    }

    @Test
    void rejectsMissingShortOrPlaceholderMockSecretAtStartup() {
        for (String bad : List.of("", "   ", "CHANGE_ME", "too-short-secret")) {
            IllegalStateException ex = assertThrows(IllegalStateException.class, () -> new PaymentService(
                    paymentRepo, ewalletSessionRepo, invoiceGen, outboxRelay,
                    branchConfigCache, orderClient, userClient, objectMapper, clock, bad
            ));
            if (!bad.isBlank() && !"CHANGE_ME".equals(bad)) {
                assertFalse(ex.getMessage().contains(bad), "Error message must not leak secret");
            }
        }
    }
}
