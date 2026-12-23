package com.example.cafe.payment.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.web.AuthContext;
import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.payment.client.OrderClient;
import com.example.cafe.payment.client.StoreClient;
import com.example.cafe.payment.client.UserClient;
import com.example.cafe.payment.dto.PaymentDtos.*;
import com.example.cafe.payment.entity.CashShiftEntity;
import com.example.cafe.payment.entity.PaymentEntity;
import com.example.cafe.payment.entity.RefundEntity;
import com.example.cafe.payment.repository.CashShiftRepository;
import com.example.cafe.payment.repository.EwalletSessionRepository;
import com.example.cafe.payment.repository.PaymentRepository;
import com.example.cafe.payment.repository.ProcessedEventRepository;
import com.example.cafe.payment.repository.RefundRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CashShiftAndRefundTest {

    @Mock private CashShiftRepository shiftRepo;
    @Mock private RefundRepository refundRepo;
    @Mock private PaymentRepository paymentRepo;
    @Mock private EwalletSessionRepository ewalletSessionRepo;
    @Mock private ProcessedEventRepository processedRepo;
    @Mock private InvoiceNumberGenerator invoiceGen;
    @Mock private OutboxRelay outboxRelay;
    @Mock private StoreClient storeClient;
    @Mock private OrderClient orderClient;
    @Mock private UserClient userClient;

    private Clock clock;
    private ObjectMapper objectMapper;
    private CashShiftService shiftService;
    private RefundService refundService;
    private PaymentService paymentServiceTier2;
    private OrderEventConsumer orderEventConsumer;

    private AuthContext cashier;
    private AuthContext manager;
    private AuthContext customer;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-12-20T05:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

        shiftService = new CashShiftService(shiftRepo, paymentRepo, userClient, outboxRelay, clock, 2);
        refundService = new RefundService(refundRepo, paymentRepo, shiftService, orderClient, userClient, outboxRelay, clock, 2);
        paymentServiceTier2 = new PaymentService(
                paymentRepo, ewalletSessionRepo, invoiceGen, outboxRelay,
                new BranchPaymentConfigCache(storeClient, clock), orderClient, userClient,
                shiftService, objectMapper, clock, "test-payment-mock-secret-minimum-32-bytes", 2
        );
        orderEventConsumer = new OrderEventConsumer(processedRepo, refundService, objectMapper, clock, 2);

        cashier = new AuthContext(2L, "CASHIER",
                Set.of("PAYMENT_TAKE", "SHIFT_OPERATE", "CASH_DRAWER_OPEN"), 1L, null, null);
        manager = new AuthContext(1L, "MANAGER",
                Set.of("PAYMENT_TAKE", "REFUND_EXECUTE", "SHIFT_OPERATE", "SHIFT_VIEW_ALL"), 1L, null, null);
        customer = new AuthContext(10L, "CUSTOMER", Set.of(), 1L, null, null);
    }

    private OrderClient.OrderInfo paidOrder(long id, long total, long refundedTotal, String paymentStatus, String method) {
        return new OrderClient.OrderInfo(
                id, "MC-261220-00" + id, 1L, "POS", "DINE_IN", "CONFIRMED",
                paymentStatus, method, 10L, "Khach Hang", "0900000010", null, 3L, "Bàn 3",
                List.of(), total, 0L, 0L, 0L, total, refundedTotal
        );
    }

    // ==================== U6: CashShiftCalculator ====================

    @Test
    void calculatorComputesExpectedCashVarianceAndNoteThreshold() {
        long expected = CashShiftCalculator.expectedCash(500_000L, 1_200_000L, 150_000L);
        assertEquals(1_550_000L, expected);
        assertEquals(-50_000L, CashShiftCalculator.variance(1_500_000L, expected));
        assertFalse(CashShiftCalculator.requiresNote(50_000L));
        assertFalse(CashShiftCalculator.requiresNote(-50_000L));
        assertTrue(CashShiftCalculator.requiresNote(50_001L));
        assertTrue(CashShiftCalculator.requiresNote(-50_001L));

        // Exactly 50,000 variance does not require note
        CashShiftCalculator.CloseResult boundary = CashShiftCalculator.calculateClose(
                500_000L, 1_200_000L, 150_000L, 1_500_000L, null
        );
        assertEquals(1_550_000L, boundary.expectedCash());
        assertEquals(-50_000L, boundary.variance());
        assertFalse(boundary.significantVariance());

        // > 50,000 variance without note -> 400 VALIDATION_FAILED
        ApiException missingNote = assertThrows(ApiException.class, () ->
                CashShiftCalculator.calculateClose(500_000L, 1_200_000L, 150_000L, 1_499_999L, "   ")
        );
        assertEquals(400, missingNote.getStatus());
        assertEquals(ErrorCode.VALIDATION_FAILED, missingNote.getCode());

        // > 50,000 variance with note -> succeeds and flags significantVariance
        CashShiftCalculator.CloseResult withNote = CashShiftCalculator.calculateClose(
                500_000L, 1_200_000L, 150_000L, 1_620_000L, "Khách bo thêm"
        );
        assertEquals(70_000L, withNote.variance());
        assertTrue(withNote.significantVariance());
    }

    // ==================== U6: CashShiftService & PaymentService Tier 2 ====================

    @Test
    void cashPaymentAtTier2RequiresOpenShiftAndUpdatesShiftTotals() {
        when(orderClient.getOrder(10L)).thenReturn(paidOrder(10L, 65_000L, 0L, "UNPAID", null));
        when(shiftRepo.findFirstByCashierIdAndStatusOrderByOpenedAtDesc(2L, ShiftStatus.OPEN))
                .thenReturn(Optional.empty());

        ApiException ex = assertThrows(ApiException.class, () ->
                paymentServiceTier2.pay(cashier, 10L, new PayRequest(PaymentMethod.CASH, null, 100_000L, null))
        );
        assertEquals(409, ex.getStatus());
        assertEquals(ErrorCode.SHIFT_NOT_OPEN, ex.getCode());

        // Now open shift exists
        CashShiftEntity openShift = new CashShiftEntity();
        openShift.setId(55L);
        openShift.setCashierId(2L);
        openShift.setCashierName("Thu Ngan");
        openShift.setStatus(ShiftStatus.OPEN);
        openShift.setOpenedAt(clock.instant());
        openShift.setOpeningFloat(500_000L);
        openShift.setExpectedCash(500_000L);

        when(shiftRepo.findFirstByCashierIdAndStatusOrderByOpenedAtDesc(2L, ShiftStatus.OPEN))
                .thenReturn(Optional.of(openShift));
        when(paymentRepo.findMaxPaymentVersionByOrderId(10L)).thenReturn(0L);
        when(invoiceGen.nextNumber()).thenReturn("HD-261220-0001");
        when(paymentRepo.save(any())).thenAnswer(inv -> {
            PaymentEntity e = inv.getArgument(0);
            e.setId(201L);
            return e;
        });
        when(shiftRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PaymentDto dto = paymentServiceTier2.pay(cashier, 10L, new PayRequest(PaymentMethod.CASH, null, 100_000L, null));
        assertEquals(55L, dto.shiftId());
        assertEquals(65_000L, openShift.getCashIn());
        assertEquals(1, openShift.getOrderCount());
        assertEquals(565_000L, openShift.getExpectedCash());
    }

    @Test
    void closeShiftWithLargeVarianceRequiresNoteAndEmitsAuditAndShiftClosed() {
        CashShiftEntity shift = new CashShiftEntity();
        shift.setId(77L);
        shift.setCashierId(2L);
        shift.setCashierName("Thu Ngan");
        shift.setStatus(ShiftStatus.OPEN);
        shift.setOpenedAt(clock.instant().minus(Duration.ofHours(4)));
        shift.setOpeningFloat(500_000L);
        shift.setCashIn(400_000L);
        shift.setCashRefunded(100_000L);
        shift.setExpectedCash(800_000L);

        when(shiftRepo.findFirstByCashierIdAndStatusOrderByOpenedAtDesc(2L, ShiftStatus.OPEN))
                .thenReturn(Optional.of(shift));

        // Missing note with -80,000 variance -> 400
        ApiException ex = assertThrows(ApiException.class, () ->
                shiftService.closeCurrentShift(cashier, new CloseShiftRequest(720_000L, ""))
        );
        assertEquals(400, ex.getStatus());
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.getCode());

        // With note -> closes and emits SHIFT_CLOSED + SHIFT_VARIANCE audit
        when(shiftRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepo.findByShiftIdAndStatus(77L, PaymentState.SUCCEEDED)).thenReturn(List.of());

        CashShiftDto closed = shiftService.closeCurrentShift(cashier, new CloseShiftRequest(720_000L, "Thối nhầm 80k"));
        assertEquals(ShiftStatus.CLOSED, closed.status());
        assertEquals(800_000L, closed.expectedCash());
        assertEquals(720_000L, closed.countedCash());
        assertEquals(-80_000L, closed.variance());
        assertEquals("Thối nhầm 80k", closed.note());

        ArgumentCaptor<EventPayloads.ShiftEventPayload> shiftCap = ArgumentCaptor.forClass(EventPayloads.ShiftEventPayload.class);
        verify(outboxRelay).enqueue(eq(Topics.PAYMENT_EVENTS), eq("77"), eq(EventPayloads.SHIFT_CLOSED), shiftCap.capture());
        assertEquals(-80_000L, shiftCap.getValue().variance());

        ArgumentCaptor<EventPayloads.AuditEventPayload> auditCap = ArgumentCaptor.forClass(EventPayloads.AuditEventPayload.class);
        verify(outboxRelay).enqueue(eq(Topics.AUDIT_EVENTS), eq("77"), eq(EventPayloads.AUDIT_RECORDED), auditCap.capture());
        assertEquals("SHIFT_VARIANCE", auditCap.getValue().action());
        assertEquals("Thối nhầm 80k", auditCap.getValue().reason());
    }

    @Test
    void tier1BlocksShiftsAndRefundsWith503FeatureUnavailable() {
        CashShiftService tier1Shift = new CashShiftService(shiftRepo, paymentRepo, userClient, outboxRelay, clock, 1);
        RefundService tier1Refund = new RefundService(refundRepo, paymentRepo, tier1Shift, orderClient, userClient, outboxRelay, clock, 1);

        ApiException sEx = assertThrows(ApiException.class, () -> tier1Shift.openShift(cashier, new OpenShiftRequest(100_000L)));
        assertEquals(503, sEx.getStatus());
        assertEquals(ErrorCode.FEATURE_UNAVAILABLE, sEx.getCode());

        ApiException rEx = assertThrows(ApiException.class, () -> tier1Refund.listMyRefunds(customer));
        assertEquals(503, rEx.getStatus());
        assertEquals(ErrorCode.FEATURE_UNAVAILABLE, rEx.getCode());
    }

    @Test
    void openShiftWhenAlreadyOpenThrows409ShiftAlreadyOpen() {
        when(shiftRepo.existsByCashierIdAndStatus(2L, ShiftStatus.OPEN)).thenReturn(true);
        ApiException ex = assertThrows(ApiException.class, () -> shiftService.openShift(cashier, new OpenShiftRequest(500_000L)));
        assertEquals(409, ex.getStatus());
        assertEquals(ErrorCode.SHIFT_ALREADY_OPEN, ex.getCode());
    }

    // ==================== U6: RefundService ====================

    @Test
    void refundExceedsPaidThrows422() {
        when(orderClient.getOrder(10L)).thenReturn(paidOrder(10L, 100_000L, 40_000L, "PARTIALLY_REFUNDED", "CASH"));
        when(refundRepo.sumProcessedAmountByOrderId(10L)).thenReturn(40_000L);

        ApiException ex = assertThrows(ApiException.class, () ->
                refundService.executeDirectRefund(manager, new RefundDirectRequest(10L, 65_000L, "Hoàn dư", null))
        );
        assertEquals(422, ex.getStatus());
        assertEquals(ErrorCode.REFUND_EXCEEDS_PAID, ex.getCode());
    }

    @Test
    void multiplePartialRefundsThenFullRefundSetsFullTrueAndUpdatesShift() {
        AtomicLong seq = new AtomicLong(1);
        when(refundRepo.save(any())).thenAnswer(inv -> {
            RefundEntity e = inv.getArgument(0);
            if (e.getId() == null) e.setId(seq.getAndIncrement());
            return e;
        });

        PaymentEntity payment = new PaymentEntity();
        payment.setId(300L);
        payment.setOrderId(10L);
        payment.setMethod(PaymentMethod.CASH);
        payment.setAmount(100_000L);
        payment.setStatus(PaymentState.SUCCEEDED);
        payment.setPaymentVersion(1L);
        payment.setPaidAt(clock.instant().minus(Duration.ofHours(1)));

        CashShiftEntity shift = new CashShiftEntity();
        shift.setId(88L);
        shift.setCashierId(1L);
        shift.setStatus(ShiftStatus.OPEN);
        shift.setOpeningFloat(500_000L);
        shift.setCashIn(100_000L);
        shift.setCashRefunded(0L);
        shift.setExpectedCash(600_000L);

        when(shiftRepo.findFirstByCashierIdAndStatusOrderByOpenedAtDesc(1L, ShiftStatus.OPEN))
                .thenReturn(Optional.of(shift));
        when(shiftRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepo.findFirstByOrderIdAndStatusOrderByPaidAtDesc(10L, PaymentState.SUCCEEDED))
                .thenReturn(Optional.of(payment));
        when(paymentRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // 1st partial refund: 30,000 / 100,000
        when(orderClient.getOrder(10L)).thenReturn(paidOrder(10L, 100_000L, 0L, "PAID", "CASH"));
        when(refundRepo.sumProcessedAmountByOrderId(10L)).thenReturn(0L);
        when(paymentRepo.findMaxPaymentVersionByOrderId(10L)).thenReturn(1L);
        when(refundRepo.countProcessedByOrderId(10L)).thenReturn(1L);

        RefundDto first = refundService.executeDirectRefund(manager, new RefundDirectRequest(10L, 30_000L, "Hoàn 1 phần", null));
        assertEquals(RefundStatus.PROCESSED, first.status());
        assertEquals(30_000L, shift.getCashRefunded());
        assertEquals(570_000L, shift.getExpectedCash());

        // 2nd partial refund: 70,000 -> total refunded 100,000 (full = true)
        when(orderClient.getOrder(10L)).thenReturn(paidOrder(10L, 100_000L, 30_000L, "PARTIALLY_REFUNDED", "CASH"));
        when(refundRepo.sumProcessedAmountByOrderId(10L)).thenReturn(30_000L);
        when(paymentRepo.findMaxPaymentVersionByOrderId(10L)).thenReturn(2L);
        when(refundRepo.countProcessedByOrderId(10L)).thenReturn(2L);

        RefundDto second = refundService.executeDirectRefund(manager, new RefundDirectRequest(10L, 70_000L, "Hoàn phần còn lại", null));
        assertEquals(RefundStatus.PROCESSED, second.status());
        assertEquals(100_000L, shift.getCashRefunded());
        assertEquals(500_000L, shift.getExpectedCash());

        ArgumentCaptor<EventPayloads.RefundEventPayload> eventCap = ArgumentCaptor.forClass(EventPayloads.RefundEventPayload.class);
        verify(outboxRelay, times(2)).enqueue(eq(Topics.PAYMENT_EVENTS), eq("10"), eq(EventPayloads.REFUND_PROCESSED), eventCap.capture());
        List<EventPayloads.RefundEventPayload> events = eventCap.getAllValues();
        assertFalse(events.get(0).full());
        assertTrue(events.get(1).full());

        ArgumentCaptor<OrderClient.UpdatePaymentStatusRequest> syncCap = ArgumentCaptor.forClass(OrderClient.UpdatePaymentStatusRequest.class);
        verify(orderClient, times(2)).updatePaymentStatus(eq(10L), syncCap.capture());
        assertEquals("PARTIALLY_REFUNDED", syncCap.getAllValues().get(0).paymentStatus());
        assertEquals(2L, syncCap.getAllValues().get(0).version());
        assertEquals("REFUNDED", syncCap.getAllValues().get(1).paymentStatus());
        assertEquals(3L, syncCap.getAllValues().get(1).version());
    }

    @Test
    void directRefundWithoutRefundExecuteRequiresValidApprovalCode() {
        // Missing approvalCode -> 403 APPROVAL_REQUIRED
        ApiException missing = assertThrows(ApiException.class, () ->
                refundService.executeDirectRefund(cashier, new RefundDirectRequest(10L, 50_000L, "Khách đổi ý", null))
        );
        assertEquals(403, missing.getStatus());
        assertEquals(ErrorCode.APPROVAL_REQUIRED, missing.getCode());

        // Invalid approvalCode -> 403 APPROVAL_INVALID
        doThrow(new RuntimeException("403 invalid")).when(userClient).consumeApproval(
                new UserClient.ApprovalVerifyRequest("BAD123", "REFUND", 10L)
        );
        ApiException invalid = assertThrows(ApiException.class, () ->
                refundService.executeDirectRefund(cashier, new RefundDirectRequest(10L, 50_000L, "Khách đổi ý", "BAD123"))
        );
        assertEquals(403, invalid.getStatus());
        assertEquals(ErrorCode.APPROVAL_INVALID, invalid.getCode());

        // Valid approvalCode -> succeeds
        doNothing().when(userClient).consumeApproval(
                new UserClient.ApprovalVerifyRequest("OK1234", "REFUND", 10L)
        );
        when(orderClient.getOrder(10L)).thenReturn(paidOrder(10L, 50_000L, 0L, "PAID", "VIETQR"));
        when(refundRepo.sumProcessedAmountByOrderId(10L)).thenReturn(0L);
        when(paymentRepo.findMaxPaymentVersionByOrderId(10L)).thenReturn(1L);
        when(refundRepo.countProcessedByOrderId(10L)).thenReturn(1L);
        when(refundRepo.save(any())).thenAnswer(inv -> {
            RefundEntity e = inv.getArgument(0);
            e.setId(9L);
            return e;
        });

        RefundDto ok = refundService.executeDirectRefund(cashier, new RefundDirectRequest(10L, 50_000L, "Khách đổi ý", "OK1234"));
        assertEquals(RefundStatus.PROCESSED, ok.status());
        verify(userClient).consumeApproval(new UserClient.ApprovalVerifyRequest("OK1234", "REFUND", 10L));
    }

    @Test
    void orderCancelledConsumerAutoRefundsPaidOrderIdempotently() throws Exception {
        EventPayloads.OrderStatusChangedPayload payload = new EventPayloads.OrderStatusChangedPayload(
                20L, "MC-261220-0020", "CONFIRMED", "CANCELLED", "PAID",
                10L, null, null, null, "Hết nguyên liệu", null
        );
        EventEnvelope<EventPayloads.OrderStatusChangedPayload> env = EventEnvelope.of(
                EventPayloads.ORDER_STATUS_CHANGED, "order-service", "trace-1", payload, clock
        );
        String json = objectMapper.writeValueAsString(env);

        when(processedRepo.existsByEventIdAndConsumer(env.eventId(), OrderEventConsumer.CONSUMER_NAME))
                .thenReturn(false)
                .thenReturn(true);
        when(orderClient.getOrder(20L)).thenReturn(paidOrder(20L, 80_000L, 0L, "PAID", "VIETQR"));
        when(refundRepo.sumProcessedAmountByOrderId(20L)).thenReturn(0L);
        when(paymentRepo.findMaxPaymentVersionByOrderId(20L)).thenReturn(1L);
        when(refundRepo.countProcessedByOrderId(20L)).thenReturn(1L);
        when(refundRepo.save(any())).thenAnswer(inv -> {
            RefundEntity e = inv.getArgument(0);
            e.setId(44L);
            return e;
        });

        orderEventConsumer.onOrderEvent(json);
        orderEventConsumer.onOrderEvent(json); // duplicate ignored

        verify(refundRepo, times(1)).save(any(RefundEntity.class));
        ArgumentCaptor<EventPayloads.RefundEventPayload> cap = ArgumentCaptor.forClass(EventPayloads.RefundEventPayload.class);
        verify(outboxRelay, times(1)).enqueue(eq(Topics.PAYMENT_EVENTS), eq("20"), eq(EventPayloads.REFUND_PROCESSED), cap.capture());
        assertTrue(cap.getValue().full());
        assertEquals(80_000L, cap.getValue().amount());
    }
}
