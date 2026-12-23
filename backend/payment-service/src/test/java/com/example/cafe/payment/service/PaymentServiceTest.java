package com.example.cafe.payment.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.web.AuthContext;
import com.example.cafe.payment.client.OrderClient;
import com.example.cafe.payment.client.StoreClient;
import com.example.cafe.payment.client.StoreClient.BranchPaymentConfig;
import com.example.cafe.payment.client.UserClient;
import com.example.cafe.payment.config.EurekaMetadataConfig;
import com.example.cafe.payment.dto.PaymentDtos.*;
import com.example.cafe.payment.repository.EwalletSessionRepository;
import com.example.cafe.payment.repository.PaymentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock private PaymentRepository paymentRepo;
    @Mock private EwalletSessionRepository ewalletSessionRepo;
    @Mock private InvoiceNumberGenerator invoiceGen;
    @Mock private OutboxRelay outboxRelay;
    @Mock private StoreClient storeClient;
    @Mock private OrderClient orderClient;
    @Mock private UserClient userClient;

    private Clock clock;
    private BranchPaymentConfigCache branchConfigCache;
    private PaymentService paymentService;
    private AuthContext cashier;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-12-19T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        branchConfigCache = new BranchPaymentConfigCache(storeClient, clock);
        paymentService = new PaymentService(
                paymentRepo, ewalletSessionRepo, invoiceGen, outboxRelay,
                branchConfigCache, orderClient, userClient, new ObjectMapper(), clock,
                "test-payment-mock-secret-minimum-32-bytes"
        );
        cashier = new AuthContext(2L, "CASHIER", Set.of("PAYMENT_TAKE", "ORDER_VIEW_ALL"), 1L, null, null);
    }

    private OrderClient.OrderInfo sampleOrder(String status, String paymentStatus, long total) {
        return new OrderClient.OrderInfo(
                10L, "MC-261219-0010", 1L, "POS", "DINE_IN", status,
                paymentStatus, null, 5L, "Minh", "0900000001", null, 3L, "Bàn 3",
                List.of(), total, 0L, 0L, 0L, total, 0L
        );
    }

    @Test
    void cashPaymentSucceedsEvenWhenOrderSyncAndStoreServiceFail() {
        when(orderClient.getOrder(10L)).thenReturn(sampleOrder("CONFIRMED", "UNPAID", 65000L));
        when(paymentRepo.findMaxPaymentVersionByOrderId(10L)).thenReturn(0L);
        when(invoiceGen.nextNumber()).thenReturn("HD-261219-0001");
        when(paymentRepo.save(any())).thenAnswer(inv -> {
            var e = (com.example.cafe.payment.entity.PaymentEntity) inv.getArgument(0);
            e.setId(101L);
            return e;
        });
        doThrow(new RuntimeException("order-service timeout")).when(orderClient).updatePaymentStatus(eq(10L), any());

        PaymentDto dto = paymentService.pay(cashier, 10L, new PayRequest(PaymentMethod.CASH, null, 100000L, null));

        assertEquals(PaymentState.SUCCEEDED, dto.status());
        assertEquals(65000L, dto.amount());
        assertEquals(100000L, dto.tendered());
        assertEquals(35000L, dto.change());
        assertEquals("HD-261219-0001", dto.invoiceNumber());
        verifyNoInteractions(storeClient);
    }

    @Test
    void cashPaymentRejectsTenderedTooLow() {
        when(orderClient.getOrder(10L)).thenReturn(sampleOrder("CONFIRMED", "UNPAID", 65000L));

        ApiException ex = assertThrows(ApiException.class,
                () -> paymentService.pay(cashier, 10L, new PayRequest(PaymentMethod.CASH, null, 50000L, null)));
        assertEquals(422, ex.getStatus());
        assertEquals(ErrorCode.TENDERED_TOO_LOW, ex.getCode());
    }

    @Test
    void rejectsAlreadyPaidOrClosedOrder() {
        when(orderClient.getOrder(10L)).thenReturn(sampleOrder("CONFIRMED", "PAID", 65000L));
        ApiException paid = assertThrows(ApiException.class,
                () -> paymentService.pay(cashier, 10L, new PayRequest(PaymentMethod.CASH, null, 65000L, null)));
        assertEquals(409, paid.getStatus());
        assertEquals(ErrorCode.ORDER_ALREADY_PAID, paid.getCode());

        when(orderClient.getOrder(10L)).thenReturn(sampleOrder("CANCELLED", "UNPAID", 65000L));
        ApiException closed = assertThrows(ApiException.class,
                () -> paymentService.pay(cashier, 10L, new PayRequest(PaymentMethod.CASH, null, 65000L, null)));
        assertEquals(409, closed.getStatus());
        assertEquals(ErrorCode.ORDER_CLOSED, closed.getCode());
    }

    @Test
    void vietQrUsesCacheFallbackAndReturns503WhenStoreDownWithoutCache() {
        when(orderClient.getOrder(10L)).thenReturn(sampleOrder("CONFIRMED", "UNPAID", 50000L));
        when(storeClient.getPaymentConfig(1L)).thenThrow(new RuntimeException("store-service down"));

        ApiException ex = assertThrows(ApiException.class, () -> paymentService.getVietQr(cashier, 10L));
        assertEquals(503, ex.getStatus());
        assertEquals(ErrorCode.SERVICE_UNAVAILABLE, ex.getCode());

        // Populate cache once
        reset(storeClient);
        when(storeClient.getPaymentConfig(1L)).thenReturn(new BranchPaymentConfig(
                1L, "Mộc Coffee", "Q1", "028",
                new VietQrInfo("970436", "VCB", "0123456789", "MOC COFFEE")
        ));
        VietQrPayload first = paymentService.getVietQr(cashier, 10L);
        assertEquals(50000L, first.amount());
        assertTrue(first.qrString().contains("970436"));

        // Subsequent call within 10 minutes hits RAM cache without calling store-service again
        VietQrPayload second = paymentService.getVietQr(cashier, 10L);
        assertEquals(first.qrString(), second.qrString());
        verify(storeClient, times(1)).getPaymentConfig(1L);
    }

    @Test
    void eurekaFeaturesMatchTier() {
        assertEquals("payments", EurekaMetadataConfig.featuresForTier(1));
        assertEquals("payments,refunds,shifts", EurekaMetadataConfig.featuresForTier(2));
        assertEquals("payments,refunds,shifts", EurekaMetadataConfig.featuresForTier(3));
    }
}
