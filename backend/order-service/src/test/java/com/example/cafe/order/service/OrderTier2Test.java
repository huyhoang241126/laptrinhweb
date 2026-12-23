package com.example.cafe.order.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.web.AuthContext;
import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.order.client.MarketingClient;
import com.example.cafe.order.client.ProductClient;
import com.example.cafe.order.client.StoreClient;
import com.example.cafe.order.client.UserClient;
import com.example.cafe.order.dto.CartDtos;
import com.example.cafe.order.dto.OrderDtos.*;
import com.example.cafe.order.entity.OrderEntity;
import com.example.cafe.order.entity.ProcessedEventEntity;
import com.example.cafe.order.entity.ProcessedEventId;
import com.example.cafe.order.repository.OrderRepository;
import com.example.cafe.order.repository.OrderStatusHistoryRepository;
import com.example.cafe.order.repository.ProcessedEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderTier2Test {

    @Mock private OrderRepository orderRepo;
    @Mock private OrderStatusHistoryRepository historyRepo;
    @Mock private OrderCodeGenerator codeGenerator;
    @Mock private CartService cartService;
    @Mock private PickupSlotService pickupSlotService;
    @Mock private ProductClient productClient;
    @Mock private StoreClient storeClient;
    @Mock private UserClient userClient;
    @Mock private MarketingClient marketingClient;
    @Mock private OrderEventPublisher eventPublisher;
    @Mock private ProcessedEventRepository processedRepo;

    private ObjectMapper objectMapper;
    private Clock clock;
    private OrderMapper mapper;
    private OrderService tier2Service;
    private OrderService tier1Service;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        clock = Clock.fixed(Instant.parse("2026-12-20T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        mapper = new OrderMapper(objectMapper, clock, 8);
        tier2Service = new OrderService(
                orderRepo, historyRepo, codeGenerator, cartService, pickupSlotService,
                productClient, storeClient, userClient, marketingClient, mapper, eventPublisher, clock, 2
        );
        tier1Service = new OrderService(
                orderRepo, historyRepo, codeGenerator, cartService, pickupSlotService,
                productClient, storeClient, userClient, marketingClient, mapper, eventPublisher, clock, 1
        );
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private AuthContext customer() {
        return new AuthContext(10L, "CUSTOMER", Set.of(), 1L, null, null);
    }

    private AuthContext staffWithoutRefund() {
        return new AuthContext(20L, "CASHIER", Set.of("ORDER_CONFIRM"), 1L, null, null);
    }

    private AuthContext managerWithRefund() {
        return new AuthContext(30L, "MANAGER", Set.of("ORDER_CONFIRM", "REFUND_EXECUTE"), 1L, null, null);
    }

    private StoreClient.BranchOrderContext branchWithDelivery(boolean enabled) {
        StoreClient.ShippingPolicy policy = new StoreClient.ShippingPolicy(
                enabled, 5.0, List.of(new StoreClient.DeliveryTier(3.0, 15000L)), 200000L, 15, 5
        );
        List<StoreClient.OpeningHours> hours = List.of(
                new StoreClient.OpeningHours(7, "07:00", "22:00", false)
        );
        return new StoreClient.BranchOrderContext(
                1L, hours, true, new StoreClient.PickupConfig(15, 6, 15), policy, 10
        );
    }

    private void stubCartAndProduct(long unitPrice) {
        CartDtos.StoredCartItem stored = new CartDtos.StoredCartItem("k1", 1L, 2, List.of(), null);
        when(cartService.loadStored(any())).thenReturn(List.of(stored));
        when(productClient.resolve(any())).thenReturn(new ProductClient.ResolveResponse(
                List.of(new ProductClient.ResolvedLine(0, 1L, "Cà phê sữa", null, unitPrice, List.of(), unitPrice, 120)),
                List.of()
        ));
    }

    private void stubSaveAndCode(long orderId) {
        when(codeGenerator.nextCode()).thenReturn("MC-261220-0001");
        when(orderRepo.save(any(OrderEntity.class))).thenAnswer(inv -> {
            OrderEntity e = inv.getArgument(0);
            e.setId(orderId);
            return e;
        });
    }

    private DeliveryInput deliveryInput() {
        return new DeliveryInput(null, "Nguyễn Văn A", "0901234567", "123 Lê Lợi, Q1", 10.7769, 106.7009);
    }

    // ==================== 1. TIER 1 REGRESSION ====================

    @Test
    void tier1_deliveryStillReturnsFeatureUnavailable() {
        CreateOrderRequest req = new CreateOrderRequest(
                OrderChannel.DELIVERY, null, null, null, null, deliveryInput(), null,
                null, 0, PaymentMethod.CASH, "0901234567", "A", null
        );
        assertThatThrownBy(() -> tier1Service.createCustomerOrder(customer(), req))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo(ErrorCode.FEATURE_UNAVAILABLE));
    }

    // ==================== 2. DELIVERY ====================

    @Test
    void tier2_deliveryValidOrder_snapshotsDeliveryInfoAndAddsFee() {
        stubCartAndProduct(30000L);
        stubSaveAndCode(101L);
        when(storeClient.getBranchOrderContext(1L)).thenReturn(branchWithDelivery(true));
        when(storeClient.getDeliveryQuote(1L, 10.7769, 106.7009, 60000L))
                .thenReturn(new StoreClient.DeliveryQuote(true, 2.3, 15000L, 25, false, true, null));

        CreateOrderRequest req = new CreateOrderRequest(
                OrderChannel.DELIVERY, null, null, null, null, deliveryInput(), null,
                null, 0, PaymentMethod.CASH, "0901234567", "Nguyễn Văn A", "Gọi trước khi giao"
        );

        OrderDto dto = tier2Service.createCustomerOrder(customer(), req);

        assertThat(dto.channel()).isEqualTo(OrderChannel.DELIVERY);
        assertThat(dto.serviceType()).isEqualTo(ServiceType.DELIVERY);
        assertThat(dto.subtotal()).isEqualTo(60000L);
        assertThat(dto.deliveryFee()).isEqualTo(15000L);
        assertThat(dto.total()).isEqualTo(75000L);
        assertThat(dto.etaMinutes()).isEqualTo(25);
        assertThat(dto.delivery()).isNotNull();
        assertThat(dto.delivery().recipient()).isEqualTo("Nguyễn Văn A");
        assertThat(dto.delivery().distanceKm()).isEqualTo(2.3);
        assertThat(dto.delivery().fee()).isEqualTo(15000L);

        ArgumentCaptor<OrderEntity> savedCap = ArgumentCaptor.forClass(OrderEntity.class);
        verify(orderRepo).save(savedCap.capture());
        OrderEntity saved = savedCap.getValue();
        assertThat(saved.getDeliveryRecipient()).isEqualTo("Nguyễn Văn A");
        assertThat(saved.getDeliveryPhone()).isEqualTo("0901234567");
        assertThat(saved.getDeliveryAddress()).isEqualTo("123 Lê Lợi, Q1");
        assertThat(saved.getDeliveryLat()).isEqualTo(10.7769);
        assertThat(saved.getDeliveryLng()).isEqualTo(106.7009);
        assertThat(saved.getDeliveryDistanceKm()).isEqualTo(2.3);

        // No voucher/points -> MarketingClient must never be called
        verifyNoInteractions(marketingClient);
    }

    @Test
    void tier2_deliveryOutOfRange_throws422OnCreateAndCollectsProblemOnQuote() {
        stubCartAndProduct(30000L);
        when(storeClient.getBranchOrderContext(1L)).thenReturn(branchWithDelivery(true));
        when(storeClient.getDeliveryQuote(1L, 10.7769, 106.7009, 60000L))
                .thenReturn(new StoreClient.DeliveryQuote(false, 8.5, 0L, 0, false, false, "OUT_OF_RANGE"));

        CreateOrderRequest req = new CreateOrderRequest(
                OrderChannel.DELIVERY, null, null, null, null, deliveryInput(), null,
                null, 0, PaymentMethod.CASH, null, "A", null
        );

        assertThatThrownBy(() -> tier2Service.createCustomerOrder(customer(), req))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> {
                    ApiException ae = (ApiException) e;
                    assertThat(ae.getCode()).isEqualTo(ErrorCode.OUT_OF_DELIVERY_RANGE);
                    assertThat(ae.getCode().defaultStatus()).isEqualTo(422);
                });

        PriceQuote quote = tier2Service.quote(customer(), req);
        assertThat(quote.problems()).anyMatch(p -> ErrorCode.OUT_OF_DELIVERY_RANGE.name().equals(p.code()));
    }

    @Test
    void tier2_deliveryClosedAndDisabled_mapCorrectErrorCodes() {
        stubCartAndProduct(30000L);
        CreateOrderRequest req = new CreateOrderRequest(
                OrderChannel.DELIVERY, null, null, null, null, deliveryInput(), null,
                null, 0, PaymentMethod.CASH, null, "A", null
        );

        // Store closed
        when(storeClient.getBranchOrderContext(1L)).thenReturn(branchWithDelivery(true));
        when(storeClient.getDeliveryQuote(1L, 10.7769, 106.7009, 60000L))
                .thenReturn(new StoreClient.DeliveryQuote(false, 2.0, 15000L, 25, false, true, "CLOSED"));

        assertThatThrownBy(() -> tier2Service.createCustomerOrder(customer(), req))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo(ErrorCode.STORE_CLOSED));

        // Delivery disabled
        when(storeClient.getBranchOrderContext(1L)).thenReturn(branchWithDelivery(false));

        assertThatThrownBy(() -> tier2Service.createCustomerOrder(customer(), req))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo(ErrorCode.DELIVERY_DISABLED));

        PriceQuote quote = tier2Service.quote(customer(), req);
        assertThat(quote.problems()).anyMatch(p -> ErrorCode.DELIVERY_DISABLED.name().equals(p.code()));
    }

    // ==================== 3. MARKETING / PROMOTIONS ====================

    @Test
    void tier2_quoteWithVoucherAndPoints_callsPreview() {
        stubCartAndProduct(50000L);
        when(storeClient.getBranchOrderContext(1L)).thenReturn(branchWithDelivery(true));
        when(storeClient.getDeliveryQuote(1L, 10.7769, 106.7009, 100000L))
                .thenReturn(new StoreClient.DeliveryQuote(true, 1.5, 15000L, 20, false, true, null));
        when(marketingClient.preview(any())).thenReturn(new MarketingClient.PromotionPreviewResponse(
                20000L, 5000L, 7L,
                new MarketingClient.VoucherValidation(true, 20000L, null,
                        new MarketingClient.VoucherBrief("CAFE20", "Giảm 20k", "FIXED", 20000L)),
                List.of()
        ));

        CreateOrderRequest req = new CreateOrderRequest(
                OrderChannel.DELIVERY, null, null, null, null, deliveryInput(), null,
                "CAFE20", 50, PaymentMethod.CASH, null, "A", null
        );

        PriceQuote quote = tier2Service.quote(customer(), req);

        assertThat(quote.subtotal()).isEqualTo(100000L);
        assertThat(quote.voucherDiscount()).isEqualTo(20000L);
        assertThat(quote.pointsDiscount()).isEqualTo(5000L);
        assertThat(quote.deliveryFee()).isEqualTo(15000L);
        assertThat(quote.total()).isEqualTo(90000L);
        assertThat(quote.pointsToEarn()).isEqualTo(7L);
        assertThat(quote.voucher()).isNotNull();
        assertThat(quote.problems()).isEmpty();
        verify(marketingClient).preview(argThat(r ->
                "CAFE20".equals(r.voucherCode()) && r.usePoints() == 50 && r.subtotal() == 100000L));
    }

    @Test
    void tier2_createOrderWithPromo_reservesAndCommitsAfterCommit() {
        stubCartAndProduct(50000L);
        stubSaveAndCode(202L);
        when(storeClient.getBranchOrderContext(1L)).thenReturn(branchWithDelivery(true));
        when(storeClient.getDeliveryQuote(1L, 10.7769, 106.7009, 100000L))
                .thenReturn(new StoreClient.DeliveryQuote(true, 1.5, 15000L, 20, false, true, null));
        when(marketingClient.reserve(any())).thenReturn(new MarketingClient.PromotionReserveResponse(
                "res-abc-123", 20000L, 5000L, 50, "CAFE20",
                OffsetDateTime.parse("2026-12-20T10:15:00+07:00")
        ));

        CreateOrderRequest req = new CreateOrderRequest(
                OrderChannel.DELIVERY, null, null, null, null, deliveryInput(), null,
                "CAFE20", 50, PaymentMethod.CASH, "0901234567", "A", null
        );

        OrderDto dto = tier2Service.createCustomerOrder(customer(), req);

        assertThat(dto.voucherCode()).isEqualTo("CAFE20");
        assertThat(dto.voucherDiscount()).isEqualTo(20000L);
        assertThat(dto.pointsUsed()).isEqualTo(50);
        assertThat(dto.pointsDiscount()).isEqualTo(5000L);
        assertThat(dto.total()).isEqualTo(90000L);

        verify(marketingClient).reserve(any());
        verify(marketingClient, never()).commit(any(), any());
        verify(marketingClient, never()).release(any());

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
            sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        }

        verify(marketingClient).commit(eq("res-abc-123"), eq(new MarketingClient.PromotionCommitRequest(202L)));
        verify(marketingClient, never()).release(any());
    }

    @Test
    void tier2_createOrderWithPromo_releasesOnRollback() {
        stubCartAndProduct(50000L);
        stubSaveAndCode(203L);
        when(storeClient.getBranchOrderContext(1L)).thenReturn(branchWithDelivery(true));
        when(storeClient.getDeliveryQuote(1L, 10.7769, 106.7009, 100000L))
                .thenReturn(new StoreClient.DeliveryQuote(true, 1.5, 15000L, 20, false, true, null));
        when(marketingClient.reserve(any())).thenReturn(new MarketingClient.PromotionReserveResponse(
                "res-rollback-1", 10000L, 0L, 0, "CAFE10",
                OffsetDateTime.parse("2026-12-20T10:15:00+07:00")
        ));

        CreateOrderRequest req = new CreateOrderRequest(
                OrderChannel.DELIVERY, null, null, null, null, deliveryInput(), null,
                "CAFE10", 0, PaymentMethod.CASH, "0901234567", "A", null
        );

        tier2Service.createCustomerOrder(customer(), req);

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        }

        verify(marketingClient).release("res-rollback-1");
        verify(marketingClient, never()).commit(any(), any());
    }

    @Test
    void tier2_marketingServiceDown_returns503AndDoesNotCreateOrder() {
        stubCartAndProduct(50000L);
        when(storeClient.getBranchOrderContext(1L)).thenReturn(branchWithDelivery(true));
        when(storeClient.getDeliveryQuote(1L, 10.7769, 106.7009, 100000L))
                .thenReturn(new StoreClient.DeliveryQuote(true, 1.5, 15000L, 20, false, true, null));
        when(marketingClient.reserve(any())).thenThrow(new RuntimeException("Connection refused"));

        CreateOrderRequest req = new CreateOrderRequest(
                OrderChannel.DELIVERY, null, null, null, null, deliveryInput(), null,
                "CAFE20", 0, PaymentMethod.CASH, "0901234567", "A", null
        );

        assertThatThrownBy(() -> tier2Service.createCustomerOrder(customer(), req))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));

        verify(orderRepo, never()).save(any());
    }

    // ==================== 4. CANCEL PAID ORDER ====================

    private OrderEntity paidConfirmedOrder(long id, long total) {
        OrderEntity o = new OrderEntity();
        o.setId(id);
        o.setCode("MC-261220-0010");
        o.setBranchId(1L);
        o.setChannel(OrderChannel.POS);
        o.setServiceType(ServiceType.TAKE_AWAY);
        o.setStatus(OrderStatus.CONFIRMED);
        o.setPaymentStatus(PaymentStatus.PAID);
        o.setCustomerName("Khách");
        o.setSubtotal(total);
        o.setTotal(total);
        o.setCreatedAt(clock.instant());
        o.setUpdatedAt(clock.instant());
        return o;
    }

    @Test
    void tier2_cancelPaidOrder_withoutPermissionOrApprovalCode_throws403ApprovalRequired() {
        when(orderRepo.findById(50L)).thenReturn(Optional.of(paidConfirmedOrder(50L, 50000L)));

        assertThatThrownBy(() -> tier2Service.staffCancelOrder(
                staffWithoutRefund(), 50L, new StaffCancelRequest("Khách đổi ý", null)))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> {
                    ApiException ae = (ApiException) e;
                    assertThat(ae.getCode()).isEqualTo(ErrorCode.APPROVAL_REQUIRED);
                    assertThat(ae.getCode().defaultStatus()).isEqualTo(403);
                });
    }

    @Test
    void tier2_cancelPaidOrder_withInvalidApprovalCode_throws403ApprovalInvalid() {
        when(orderRepo.findById(51L)).thenReturn(Optional.of(paidConfirmedOrder(51L, 50000L)));
        doThrow(new ApiException(ErrorCode.APPROVAL_INVALID, "Mã xác nhận không hợp lệ"))
                .when(userClient).consumeApproval(new UserClient.ConsumeApprovalRequest("BAD123", "CANCEL_PAID_ORDER", 51L));

        assertThatThrownBy(() -> tier2Service.staffCancelOrder(
                staffWithoutRefund(), 51L, new StaffCancelRequest("Khách đổi ý", "BAD123")))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> {
                    ApiException ae = (ApiException) e;
                    assertThat(ae.getCode()).isEqualTo(ErrorCode.APPROVAL_INVALID);
                    assertThat(ae.getCode().defaultStatus()).isEqualTo(403);
                });
    }

    @Test
    void tier2_cancelPaidOrder_withValidApprovalOrPermission_emitsAuditAndKeepsPaidForAsyncRefund() {
        OrderEntity order = paidConfirmedOrder(52L, 80000L);
        when(orderRepo.findById(52L)).thenReturn(Optional.of(order));
        when(orderRepo.save(any(OrderEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userClient.getUser(30L)).thenReturn(new UserClient.UserInfo(30L, "Quản lý Minh", "m@cafe.vn", "090", "MANAGER", true, 1L));

        OrderDto dto = tier2Service.staffCancelOrder(
                managerWithRefund(), 52L, new StaffCancelRequest("Hết nguyên liệu pha chế", null));

        assertThat(dto.status()).isEqualTo(OrderStatus.CANCELLED);
        // Tier 2 does NOT synchronously set REFUNDED; payment-service listens to ORDER_STATUS_CHANGED
        assertThat(dto.paymentStatus()).isEqualTo(PaymentStatus.PAID);

        verify(eventPublisher).enqueueOrderEvent(eq("52"), eq(EventPayloads.ORDER_STATUS_CHANGED), any());
        ArgumentCaptor<EventPayloads.AuditEventPayload> auditCap = ArgumentCaptor.forClass(EventPayloads.AuditEventPayload.class);
        verify(eventPublisher).enqueue(eq(Topics.AUDIT_EVENTS), eq("52"), eq(EventPayloads.AUDIT_RECORDED), auditCap.capture());
        assertThat(auditCap.getValue().action()).isEqualTo("ORDER_CANCEL_PAID");
        assertThat(auditCap.getValue().reason()).isEqualTo("Hết nguyên liệu pha chế");
        assertThat(auditCap.getValue().entityId()).isEqualTo("52");
    }

    // ==================== 5. REFUND_PROCESSED CONSUMER ====================

    @Test
    void paymentEventConsumer_refundProcessedFullTrue_cancelsNonCompletedOrderAndIsIdempotent() throws Exception {
        OrderEntity order = paidConfirmedOrder(60L, 100000L);
        order.setStatus(OrderStatus.PREPARING);
        when(orderRepo.findById(60L)).thenReturn(Optional.of(order));
        when(orderRepo.save(any(OrderEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(processedRepo.existsById(new ProcessedEventId("evt-ref-full", PaymentEventConsumer.CONSUMER_NAME)))
                .thenReturn(false, true);

        EventPayloads.RefundEventPayload refundPayload = new EventPayloads.RefundEventPayload(
                900L, 60L, "MC-261220-0010", 100000L, "CASH", "PROCESSED", true, 10L,
                OffsetDateTime.parse("2026-12-20T10:05:00+07:00")
        );
        EventEnvelope<EventPayloads.RefundEventPayload> envelope = new EventEnvelope<>(
                "evt-ref-full", EventPayloads.REFUND_PROCESSED, 1,
                OffsetDateTime.parse("2026-12-20T10:05:00+07:00"), "trace-1", "payment-service", refundPayload
        );
        String json = objectMapper.writeValueAsString(envelope);

        PaymentEventConsumer consumer = new PaymentEventConsumer(processedRepo, tier2Service, objectMapper, clock);
        consumer.onPaymentEvent(json);

        assertThat(order.getRefundedTotal()).isEqualTo(100000L);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        verify(processedRepo, times(1)).save(any(ProcessedEventEntity.class));
        verify(eventPublisher, times(1)).enqueueOrderEvent(eq("60"), eq(EventPayloads.ORDER_STATUS_CHANGED), any());

        // Duplicate delivery is ignored
        consumer.onPaymentEvent(json);
        verify(orderRepo, times(1)).save(any());
        verify(processedRepo, times(1)).save(any());
    }

    @Test
    void paymentEventConsumer_partialRefundAndFullRefundOnCompleted() throws Exception {
        OrderEntity order = paidConfirmedOrder(61L, 100000L);
        order.setStatus(OrderStatus.COMPLETED);
        when(orderRepo.findById(61L)).thenReturn(Optional.of(order));
        when(orderRepo.save(any(OrderEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        // Partial refund: 40,000
        tier2Service.applyRefundProcessed(new EventPayloads.RefundEventPayload(
                901L, 61L, "MC-261220-0010", 40000L, "CASH", "PROCESSED", false, 10L,
                OffsetDateTime.parse("2026-12-20T10:05:00+07:00")
        ));
        assertThat(order.getRefundedTotal()).isEqualTo(40000L);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.PARTIALLY_REFUNDED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);

        // Full refund on COMPLETED order keeps status COMPLETED
        tier2Service.applyRefundProcessed(new EventPayloads.RefundEventPayload(
                902L, 61L, "MC-261220-0010", 60000L, "CASH", "PROCESSED", true, 10L,
                OffsetDateTime.parse("2026-12-20T10:10:00+07:00")
        ));
        assertThat(order.getRefundedTotal()).isEqualTo(100000L);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
    }
}
