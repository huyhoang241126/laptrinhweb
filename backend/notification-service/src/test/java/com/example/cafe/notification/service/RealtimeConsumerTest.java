package com.example.cafe.notification.service;

import com.cafe.common.util.TimeUtil;
import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.example.cafe.notification.client.OrderClient;
import com.example.cafe.notification.dto.NotificationDtos.NotificationType;
import com.example.cafe.notification.entity.ProcessedEventEntity;
import com.example.cafe.notification.entity.ProcessedEventId;
import com.example.cafe.notification.repository.ProcessedEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RealtimeConsumerTest {

    private ObjectMapper objectMapper;
    private SseHub sseHub;
    private NotificationService notificationService;
    private OrderClient orderClient;
    private ProcessedEventRepository processedEventRepo;
    private Clock clock;
    private RealtimeKafkaConsumer consumer;
    private Set<ProcessedEventId> processedStore;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        sseHub = mock(SseHub.class);
        notificationService = mock(NotificationService.class);
        orderClient = mock(OrderClient.class);
        processedEventRepo = mock(ProcessedEventRepository.class);
        clock = Clock.fixed(Instant.parse("2026-12-20T07:00:00Z"), TimeUtil.VN_ZONE);

        processedStore = new HashSet<>();
        when(processedEventRepo.existsById(any(ProcessedEventId.class)))
                .thenAnswer(inv -> processedStore.contains(inv.getArgument(0)));
        when(processedEventRepo.save(any(ProcessedEventEntity.class)))
                .thenAnswer(inv -> {
                    ProcessedEventEntity e = inv.getArgument(0);
                    processedStore.add(new ProcessedEventId(e.getEventId(), e.getConsumer()));
                    return e;
                });

        consumer = new RealtimeKafkaConsumer(
                objectMapper, sseHub, notificationService, orderClient, processedEventRepo, clock);
    }

    @Test
    void duplicateEventIdIsProcessedOnlyOnce() throws Exception {
        Map<String, Object> orderDto = Map.of(
                "id", 10L,
                "code", "MC-261220-0001",
                "status", "PENDING",
                "customerName", "An"
        );
        EventEnvelope<Map<String, Object>> envelope = new EventEnvelope<>(
                "evt-dup-1", EventPayloads.ORDER_CREATED, 1,
                OffsetDateTime.now(clock), "trace-123", "order-service", orderDto
        );
        String json = objectMapper.writeValueAsString(envelope);

        consumer.onOrderEvent(json);
        consumer.onOrderEvent(json); // duplicate

        verify(sseHub, times(1)).publishOrderNew(any());
        verify(notificationService, times(1)).notifyPermissionHolders(
                eq("ORDER_CONFIRM"), eq(NotificationType.ORDER_NEW), contains("MC-261220-0001"), anyString(), eq("/staff/orders/10"));
        verify(processedEventRepo, times(1)).save(any(ProcessedEventEntity.class));
        assertNull(MDC.get("traceId"));
    }

    @Test
    void orderStatusForGuestDoesNotCreateAppNotification() throws Exception {
        EventPayloads.OrderStatusChangedPayload payload = new EventPayloads.OrderStatusChangedPayload(
                20L, "MC-261220-0002", "PENDING", "CONFIRMED", "UNPAID",
                null, "sess-table-5", 5L, 8, null, OffsetDateTime.now(clock)
        );
        when(orderClient.getKdsTicket(20L)).thenReturn(Map.of("orderId", 20L, "orderCode", "MC-261220-0002"));

        EventEnvelope<EventPayloads.OrderStatusChangedPayload> envelope =
                EventEnvelope.of(EventPayloads.ORDER_STATUS_CHANGED, "order-service", "trace-guest", payload, clock);
        consumer.onOrderEvent(objectMapper.writeValueAsString(envelope));

        verify(sseHub).publishOrderStatus(any(), isNull(), eq("sess-table-5"));
        verify(sseHub).publishKdsTicket(argThat(m -> "ADD".equals(((Map<?, ?>) m).get("action"))));
        verify(notificationService, never()).createAndPush(any(), any(), any(), any(), any());
    }

    @Test
    void orderStatusForCustomerCreatesAppNotificationAndRemovesKdsOnReady() throws Exception {
        EventPayloads.OrderStatusChangedPayload payload = new EventPayloads.OrderStatusChangedPayload(
                21L, "MC-261220-0003", "PREPARING", "READY", "PAID",
                100L, null, null, null, null, OffsetDateTime.now(clock)
        );
        when(orderClient.getKdsTicket(21L)).thenReturn(Map.of("orderId", 21L, "orderCode", "MC-261220-0003"));

        EventEnvelope<EventPayloads.OrderStatusChangedPayload> envelope =
                EventEnvelope.of(EventPayloads.ORDER_STATUS_CHANGED, "order-service", "trace-cust", payload, clock);
        consumer.onOrderEvent(objectMapper.writeValueAsString(envelope));

        verify(sseHub).publishOrderStatus(any(), eq(100L), isNull());
        verify(sseHub).publishKdsTicket(argThat(m -> "REMOVE".equals(((Map<?, ?>) m).get("action"))));
        verify(notificationService).createAndPush(
                eq(100L), eq(NotificationType.ORDER_STATUS), contains("MC-261220-0003"), anyString(), eq("/orders/21"));
    }

    @Test
    void orderCreatedPendingNotifiesOrderConfirmHolders() throws Exception {
        Map<String, Object> orderDto = Map.of(
                "id", 30L,
                "code", "MC-261220-0004",
                "status", "PENDING",
                "customerName", "Bình"
        );
        EventEnvelope<Map<String, Object>> envelope =
                EventEnvelope.of(EventPayloads.ORDER_CREATED, "order-service", "trace-new", orderDto, clock);

        consumer.onOrderEvent(objectMapper.writeValueAsString(envelope));

        verify(sseHub).publishOrderNew(any());
        verify(notificationService).notifyPermissionHolders(
                eq("ORDER_CONFIRM"),
                eq(NotificationType.ORDER_NEW),
                contains("MC-261220-0004"),
                contains("Bình"),
                eq("/staff/orders/30")
        );
    }

    @Test
    void orderCancelRequestedNotifiesOrderConfirmHolders() throws Exception {
        EventPayloads.OrderCancelRequestedPayload payload = new EventPayloads.OrderCancelRequestedPayload(
                31L, "MC-261220-0005", 100L, null, "Đổi ý", OffsetDateTime.now(clock)
        );
        EventEnvelope<EventPayloads.OrderCancelRequestedPayload> envelope =
                EventEnvelope.of(EventPayloads.ORDER_CANCEL_REQUESTED, "order-service", "trace-cancel", payload, clock);

        consumer.onOrderEvent(objectMapper.writeValueAsString(envelope));

        verify(notificationService).notifyPermissionHolders(
                eq("ORDER_CONFIRM"),
                eq(NotificationType.CANCEL_REQUEST),
                contains("MC-261220-0005"),
                contains("Đổi ý"),
                eq("/staff/orders/31")
        );
    }

    @Test
    void tableAndMenuEventsRouteToSse() throws Exception {
        Map<String, Object> tableDto = Map.of(
                "id", 5L, "name", "Bàn 5", "status", "AWAITING_PAYMENT", "sessionId", "sess-5"
        );
        EventEnvelope<Map<String, Object>> tableEnv =
                EventEnvelope.of(EventPayloads.TABLE_STATUS_CHANGED, "store-service", "trace-tbl", tableDto, clock);
        consumer.onTableEvent(objectMapper.writeValueAsString(tableEnv));

        verify(sseHub).publishTableStatus(any(), eq(5L), eq("sess-5"));
        verify(notificationService).notifyPermissionHolders(
                eq("PAYMENT_TAKE"), eq(NotificationType.SYSTEM), contains("Bàn 5"), anyString(), eq("/staff/tables"));

        EventPayloads.ProductAvailabilityPayload menuPayload =
                new EventPayloads.ProductAvailabilityPayload(7L, false, "MANUAL");
        EventEnvelope<EventPayloads.ProductAvailabilityPayload> menuEnv =
                EventEnvelope.of(EventPayloads.PRODUCT_AVAILABILITY_CHANGED, "product-service", "trace-menu", menuPayload, clock);
        consumer.onMenuEvent(objectMapper.writeValueAsString(menuEnv));

        verify(sseHub).publishMenuAvailability(any());
    }

    @Test
    void malformedJsonThrowsForDirectDltRouting() {
        assertThrows(JsonProcessingException.class, () -> consumer.onOrderEvent("{not-json"));
        assertThrows(IllegalArgumentException.class, () -> consumer.onOrderEvent("{\"eventType\":\"ORDER_CREATED\"}"));
    }

    @Test
    void stockAlertNotifiesInventoryManageAndPushesSseAndDeduplicates() throws Exception {
        EventPayloads.StockAlertPayload payload = new EventPayloads.StockAlertPayload(
                10L, "LOW_STOCK", 3L, "Sữa tươi", "Sữa tươi sắp hết (còn 500ml)", OffsetDateTime.now(clock)
        );
        EventEnvelope<EventPayloads.StockAlertPayload> env = new EventEnvelope<>(
                "evt-stock-1", EventPayloads.STOCK_ALERT, 1,
                OffsetDateTime.now(clock), "trace-stock", "inventory-service", payload
        );
        String json = objectMapper.writeValueAsString(env);

        consumer.onInventoryEvent(json);
        consumer.onInventoryEvent(json); // duplicate eventId -> ignored

        verify(notificationService, times(1)).notifyPermissionHolders(
                eq("INVENTORY_MANAGE"),
                eq(NotificationType.LOW_STOCK),
                contains("Sữa tươi"),
                contains("500ml"),
                eq("/staff/inventory/alerts")
        );
        verify(sseHub, times(1)).publishInventoryAlert(any());
        verify(processedEventRepo, times(1)).save(any(ProcessedEventEntity.class));
    }

    @Test
    void refundEventsNotifyStaffOnRequestedAndCustomerOnProcessedOrRejected() throws Exception {
        EventPayloads.RefundEventPayload reqPayload = new EventPayloads.RefundEventPayload(
                1L, 50L, "MC-261221-0010", 45000L, "CASH", "REQUESTED", true, 200L, OffsetDateTime.now(clock)
        );
        consumer.onPaymentEvent(objectMapper.writeValueAsString(
                EventEnvelope.of(EventPayloads.REFUND_REQUESTED, "payment-service", "t-ref-1", reqPayload, clock)));

        verify(notificationService).notifyPermissionHolders(
                eq("REFUND_EXECUTE"),
                eq(NotificationType.REFUND),
                contains("MC-261221-0010"),
                contains("45000"),
                eq("/staff/refunds")
        );

        EventPayloads.RefundEventPayload procPayload = new EventPayloads.RefundEventPayload(
                1L, 50L, "MC-261221-0010", 45000L, "CASH", "PROCESSED", true, 200L, OffsetDateTime.now(clock)
        );
        consumer.onPaymentEvent(objectMapper.writeValueAsString(
                EventEnvelope.of(EventPayloads.REFUND_PROCESSED, "payment-service", "t-ref-2", procPayload, clock)));

        verify(notificationService).createAndPush(
                eq(200L),
                eq(NotificationType.REFUND),
                contains("Hoàn tiền thành công"),
                contains("45000"),
                eq("/orders/50")
        );

        EventPayloads.RefundEventPayload rejPayload = new EventPayloads.RefundEventPayload(
                2L, 51L, "MC-261221-0011", 30000L, "CASH", "REJECTED", false, 201L, OffsetDateTime.now(clock)
        );
        consumer.onPaymentEvent(objectMapper.writeValueAsString(
                EventEnvelope.of(EventPayloads.REFUND_REJECTED, "payment-service", "t-ref-3", rejPayload, clock)));

        verify(notificationService).createAndPush(
                eq(201L),
                eq(NotificationType.REFUND),
                contains("Từ chối hoàn tiền"),
                contains("MC-261221-0011"),
                eq("/orders/51")
        );
    }

    @Test
    void shiftClosedNotifiesOnlyWhenAbsoluteVarianceExceeds50000() throws Exception {
        // |variance| == 50_000 -> không cảnh báo
        EventPayloads.ShiftEventPayload smallVar = new EventPayloads.ShiftEventPayload(
                7L, 4L, "Thu ngân A", "CLOSED", 50_000L, OffsetDateTime.now(clock)
        );
        consumer.onPaymentEvent(objectMapper.writeValueAsString(
                EventEnvelope.of(EventPayloads.SHIFT_CLOSED, "payment-service", "t-sh-1", smallVar, clock)));

        verify(notificationService, never()).notifyPermissionHolders(
                eq("SHIFT_VIEW_ALL"), eq(NotificationType.SHIFT), anyString(), anyString(), anyString());

        // |variance| == 75_000 (âm) -> tạo SHIFT tới SHIFT_VIEW_ALL
        EventPayloads.ShiftEventPayload largeNegVar = new EventPayloads.ShiftEventPayload(
                8L, 4L, "Thu ngân A", "CLOSED", -75_000L, OffsetDateTime.now(clock)
        );
        consumer.onPaymentEvent(objectMapper.writeValueAsString(
                EventEnvelope.of(EventPayloads.SHIFT_CLOSED, "payment-service", "t-sh-2", largeNegVar, clock)));

        verify(notificationService, times(1)).notifyPermissionHolders(
                eq("SHIFT_VIEW_ALL"),
                eq(NotificationType.SHIFT),
                contains("#8"),
                contains("-75000"),
                eq("/staff/shifts/8")
        );
    }

    @Test
    void lowRatingNotifiesReviewModerateHolders() throws Exception {
        EventPayloads.ReviewEventPayload payload = new EventPayloads.ReviewEventPayload(
                99L, 60L, 5L, 2, false, "Minh", "MC-261221-0020", "Cà phê bị nguội"
        );
        consumer.onReviewEvent(objectMapper.writeValueAsString(
                EventEnvelope.of(EventPayloads.LOW_RATING, "marketing-service", "t-rev-1", payload, clock)));

        verify(notificationService).notifyPermissionHolders(
                eq("REVIEW_MODERATE"),
                eq(NotificationType.SYSTEM),
                contains("2★"),
                contains("Cà phê bị nguội"),
                eq("/staff/reviews")
        );
    }

    @Test
    void hrSwapEventsCreateSwapNotificationsAndDeduplicateByEventId() throws Exception {
        EventPayloads.HrSwapEventPayload reqPayload = new EventPayloads.HrSwapEventPayload(
                12L, 45L, 10L, 11L, "PENDING", "Bận việc gia đình"
        );
        EventEnvelope<EventPayloads.HrSwapEventPayload> reqEnv = new EventEnvelope<>(
                "evt-hr-swap-1", EventPayloads.SWAP_REQUESTED, 1,
                OffsetDateTime.now(clock), "trace-hr-1", "hr-service", reqPayload
        );
        String reqJson = objectMapper.writeValueAsString(reqEnv);

        consumer.onHrEvent(reqJson);
        consumer.onHrEvent(reqJson); // duplicate eventId -> ignored

        verify(notificationService, times(1)).createAndPush(
                eq(11L),
                eq(NotificationType.SWAP),
                contains("#12"),
                contains("Bận việc gia đình"),
                eq("/staff/schedule")
        );

        EventPayloads.HrSwapEventPayload decPayload = new EventPayloads.HrSwapEventPayload(
                12L, 45L, 10L, 11L, "APPROVED", "OK"
        );
        EventEnvelope<EventPayloads.HrSwapEventPayload> decEnv = new EventEnvelope<>(
                "evt-hr-swap-2", EventPayloads.SWAP_DECIDED, 1,
                OffsetDateTime.now(clock), "trace-hr-2", "hr-service", decPayload
        );
        consumer.onHrEvent(objectMapper.writeValueAsString(decEnv));

        verify(notificationService, times(1)).createAndPush(
                eq(10L),
                eq(NotificationType.SWAP),
                contains("#12"),
                contains("APPROVED"),
                eq("/staff/schedule")
        );
        verify(notificationService, times(1)).createAndPush(
                eq(11L),
                eq(NotificationType.SWAP),
                contains("Kết quả đổi ca #12"),
                contains("APPROVED"),
                eq("/staff/schedule")
        );
    }

    @Test
    void campaignDeliveryCreatesPromoNotificationAndDeduplicatesByEventId() throws Exception {
        EventPayloads.CampaignDeliveryPayload payload = new EventPayloads.CampaignDeliveryPayload(
                7L, 305L, "Ưu đãi cuối tuần", "Tặng bạn voucher giảm 20%", 901L
        );
        EventEnvelope<EventPayloads.CampaignDeliveryPayload> env = new EventEnvelope<>(
                "evt-camp-1", EventPayloads.CAMPAIGN_DELIVERY, 1,
                OffsetDateTime.now(clock), "trace-camp-1", "marketing-service", payload
        );
        String json = objectMapper.writeValueAsString(env);

        consumer.onCampaignEvent(json);
        consumer.onCampaignEvent(json); // duplicate eventId -> ignored

        verify(notificationService, times(1)).createAndPush(
                eq(305L),
                eq(NotificationType.PROMO),
                eq("Ưu đãi cuối tuần"),
                eq("Tặng bạn voucher giảm 20%"),
                eq("/vouchers")
        );
        verify(processedEventRepo, times(1)).save(any(ProcessedEventEntity.class));
    }
}
