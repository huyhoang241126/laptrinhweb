package com.example.cafe.payment.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.web.AuthContext;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.payment.client.OrderClient;
import com.example.cafe.payment.client.StoreClient;
import com.example.cafe.payment.client.UserClient;
import com.example.cafe.payment.dto.PaymentDtos.*;
import com.example.cafe.payment.entity.BillEntity;
import com.example.cafe.payment.entity.BillItemEntity;
import com.example.cafe.payment.entity.PaymentEntity;
import com.example.cafe.payment.repository.BillItemRepository;
import com.example.cafe.payment.repository.BillRepository;
import com.example.cafe.payment.repository.EwalletSessionRepository;
import com.example.cafe.payment.repository.PaymentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BillSplitterTest {

    @Mock private BillRepository billRepo;
    @Mock private BillItemRepository billItemRepo;
    @Mock private PaymentRepository paymentRepo;
    @Mock private EwalletSessionRepository ewalletSessionRepo;
    @Mock private InvoiceNumberGenerator invoiceGen;
    @Mock private OutboxRelay outboxRelay;
    @Mock private StoreClient storeClient;
    @Mock private OrderClient orderClient;
    @Mock private UserClient userClient;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-21T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
    private final AuthContext cashier = new AuthContext(2L, "CASHIER", Set.of("PAYMENT_TAKE", "ORDER_VIEW_ALL"), 1L, null, null);

    // ==================== U5: BillSplitter Largest Remainder ====================

    @Test
    void largestRemainderExactSumFor1To20PeopleAcrossDiverseAmounts() {
        long[] totals = {0L, 1L, 7L, 13L, 100L, 33333L, 80000L, 99999L, 1234567L};
        for (int n = 1; n <= 20; n++) {
            // 1. Equal subtotals
            List<Long> equalSubs = Collections.nCopies(n, 35000L);
            for (long total : totals) {
                List<Long> bills = BillSplitter.split(equalSubs, 0L, 0L, 0L, total);
                assertEquals(n, bills.size());
                long sum = bills.stream().mapToLong(Long::longValue).sum();
                assertEquals(total, sum, "Equal split sum mismatch for n=" + n + ", total=" + total);
                assertTrue(bills.stream().allMatch(a -> a >= 0L));
            }

            // 2. Unequal / odd subtotals with discounts & delivery fee
            List<Long> oddSubs = new ArrayList<>(n);
            long subSum = 0L;
            for (int i = 0; i < n; i++) {
                long sub = (i + 1) * 13700L + (i % 3) * 333L;
                oddSubs.add(sub);
                subSum += sub;
            }
            long[] discounts = {0L, 5000L, 17777L, -5000L, subSum + 50000L};
            long[] fees = {0L, 15000L, 2345L};
            for (long discount : discounts) {
                for (long fee : fees) {
                    long expectedTotal = Math.max(0L, subSum - discount + fee);
                    List<Long> bills = BillSplitter.split(oddSubs, discount, fee);
                    assertEquals(n, bills.size());
                    long sum = bills.stream().mapToLong(Long::longValue).sum();
                    assertEquals(expectedTotal, sum,
                            "Unequal split sum mismatch for n=" + n + ", discount=" + discount + ", fee=" + fee);
                    assertTrue(bills.stream().allMatch(a -> a >= 0L));
                }
            }
        }
    }

    @Test
    void largestRemainderDeterministicRoundingAndZeroWeights() {
        // 3 equal shares of 30,000 with 10,000 discount -> total 80,000 -> [26667, 26667, 26666]
        List<Long> threeWay = BillSplitter.split(List.of(30000L, 30000L, 30000L), 10000L, 0L, 0L, 80000L);
        assertEquals(List.of(26667L, 26667L, 26666L), threeWay);

        // Zero subtotals with positive delivery fee -> falls back to equal split
        List<Long> zeroWeights = BillSplitter.allocateLargestRemainder(100L, List.of(0L, 0L, 0L));
        assertEquals(List.of(34L, 33L, 33L), zeroWeights);
    }

    @Test
    void rejectsInvalidInputs() {
        assertThrows(IllegalArgumentException.class, () -> BillSplitter.split(List.of(), 0L, 0L));
        assertThrows(IllegalArgumentException.class, () -> BillSplitter.split(null, 0L, 0L));
        assertThrows(IllegalArgumentException.class, () -> BillSplitter.split(List.of(-100L), 0L, 0L));
        assertThrows(IllegalArgumentException.class, () -> BillSplitter.split(List.of(10000L), 0L, 0L, 0L, -1L));
        assertThrows(IllegalArgumentException.class, () -> BillSplitter.allocateLargestRemainder(-5L, List.of(100L)));
    }

    // ==================== BillService + PaymentService Split Bill Flow ====================

    @Test
    void splitAndPayBillsHandlesUnderpayOverpayDoublePayAndMarksOrderPaidOnlyWhenAllBillsPaid() {
        OrderClient.OrderInfo order = new OrderClient.OrderInfo(
                50L, "MC-261221-0050", 1L, "QR_TABLE", "DINE_IN", "CONFIRMED", "UNPAID", null,
                5L, "Minh", "0900000001", null, 1L, "Bàn 1",
                List.of(
                        new OrderClient.OrderItem(101L, 1L, "Latte", 1, 50000L, 50000L, List.of(), null, "QUEUED"),
                        new OrderClient.OrderItem(102L, 2L, "Matcha", 1, 40000L, 40000L, List.of(), null, "QUEUED")
                ),
                90000L, 10000L, 0L, 0L, 80000L, 0L
        );
        when(orderClient.getOrder(50L)).thenReturn(order);

        // Tier < 3 blocked
        BillService tier2BillService = new BillService(billRepo, billItemRepo, orderClient, clock, 2);
        ApiException tier2Ex = assertThrows(ApiException.class, () -> tier2BillService.getBills(cashier, 50L));
        assertEquals(503, tier2Ex.getStatus());
        assertEquals(ErrorCode.FEATURE_UNAVAILABLE, tier2Ex.getCode());

        // In-memory bill store for BillService + PaymentService
        Map<Long, BillEntity> bills = new LinkedHashMap<>();
        AtomicLong billIdSeq = new AtomicLong(1);
        when(billRepo.findByOrderIdOrderByIdAsc(50L)).thenAnswer(inv -> new ArrayList<>(bills.values()));
        when(billRepo.save(any(BillEntity.class))).thenAnswer(inv -> {
            BillEntity b = inv.getArgument(0);
            if (b.getId() == null) b.setId(billIdSeq.getAndIncrement());
            bills.put(b.getId(), b);
            return b;
        });
        when(billRepo.findByIdAndOrderId(any(), eq(50L))).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            BillEntity b = bills.get(id);
            return Optional.ofNullable(b);
        });
        when(billItemRepo.save(any(BillItemEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        BillService billService = new BillService(billRepo, billItemRepo, orderClient, clock, 3);

        // Rejects missing item in split
        ApiException missingItemEx = assertThrows(ApiException.class, () -> billService.splitOrder(
                cashier, 50L, new SplitBillRequest(List.of(new SplitBillGroupInput("Bill 1", List.of(101L))))));
        assertEquals(400, missingItemEx.getStatus());

        // Valid 2-way split
        List<BillDto> splitBills = billService.splitOrder(cashier, 50L, new SplitBillRequest(List.of(
                new SplitBillGroupInput("Người 1", List.of(101L)),
                new SplitBillGroupInput("Người 2", List.of(102L))
        )));
        assertEquals(2, splitBills.size());
        assertEquals(80000L, splitBills.get(0).amount() + splitBills.get(1).amount());
        long bill1Amount = splitBills.get(0).amount();
        long bill2Amount = splitBills.get(1).amount();

        BranchPaymentConfigCache cache = new BranchPaymentConfigCache(storeClient, clock);
        PaymentService paymentService = new PaymentService(
                paymentRepo, ewalletSessionRepo, billRepo, invoiceGen, outboxRelay,
                cache, orderClient, userClient, null, new ObjectMapper(), clock,
                "test-payment-mock-secret-minimum-32-bytes", 3
        );

        when(paymentRepo.findMaxPaymentVersionByOrderId(50L)).thenReturn(0L, 1L);
        when(invoiceGen.nextNumber()).thenReturn("HD-261221-0001", "HD-261221-0002");
        AtomicLong payIdSeq = new AtomicLong(10);
        when(paymentRepo.save(any(PaymentEntity.class))).thenAnswer(inv -> {
            PaymentEntity p = inv.getArgument(0);
            p.setId(payIdSeq.getAndIncrement());
            return p;
        });

        // 1. Underpay bill 1 -> 422 TENDERED_TOO_LOW
        ApiException underpay = assertThrows(ApiException.class, () -> paymentService.pay(
                cashier, 50L, new PayRequest(PaymentMethod.CASH, splitBills.get(0).id(), bill1Amount - 1000L, null)));
        assertEquals(422, underpay.getStatus());
        assertEquals(ErrorCode.TENDERED_TOO_LOW, underpay.getCode());

        // 2. Overpay bill 1 -> succeeds with change, order NOT marked PAID yet
        PaymentDto p1 = paymentService.pay(
                cashier, 50L, new PayRequest(PaymentMethod.CASH, splitBills.get(0).id(), bill1Amount + 10000L, null));
        assertEquals(bill1Amount, p1.amount());
        assertEquals(10000L, p1.change());
        assertTrue(bills.get(splitBills.get(0).id()).isPaid());
        assertFalse(bills.get(splitBills.get(1).id()).isPaid());
        verify(orderClient, never()).updatePaymentStatus(eq(50L), any());
        verify(outboxRelay, never()).enqueue(eq(Topics.PAYMENT_EVENTS), any(), eq(EventPayloads.PAYMENT_COMPLETED), any());

        // 3. Pay bill 1 again -> 409 ORDER_ALREADY_PAID
        ApiException doublePay = assertThrows(ApiException.class, () -> paymentService.pay(
                cashier, 50L, new PayRequest(PaymentMethod.CASH, splitBills.get(0).id(), bill1Amount, null)));
        assertEquals(409, doublePay.getStatus());
        assertEquals(ErrorCode.ORDER_ALREADY_PAID, doublePay.getCode());

        // 4. Pay bill 2 (last bill) -> marks order PAID and emits PAYMENT_COMPLETED
        PaymentDto p2 = paymentService.pay(
                cashier, 50L, new PayRequest(PaymentMethod.VIETQR, splitBills.get(1).id(), null, "VQR-2"));
        assertEquals(bill2Amount, p2.amount());
        assertTrue(bills.get(splitBills.get(1).id()).isPaid());
        verify(orderClient, times(1)).updatePaymentStatus(eq(50L), argThat(req ->
                "PAID".equals(req.paymentStatus()) && Long.valueOf(80000L).equals(req.paidTotal())));
        verify(outboxRelay, times(1)).enqueue(eq(Topics.PAYMENT_EVENTS), eq("50"), eq(EventPayloads.PAYMENT_COMPLETED), any());
    }
}
