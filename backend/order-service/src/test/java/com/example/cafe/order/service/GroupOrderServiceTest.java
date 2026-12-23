package com.example.cafe.order.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.web.AuthContext;
import com.example.cafe.order.client.ProductClient;
import com.example.cafe.order.client.UserClient;
import com.example.cafe.order.dto.CartDtos.CartLineInput;
import com.example.cafe.order.dto.GroupOrderDtos.*;
import com.example.cafe.order.dto.OrderDtos.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GroupOrderServiceTest {

    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> valueOps;
    @Mock private ProductClient productClient;
    @Mock private UserClient userClient;
    @Mock private OrderService orderService;

    private ObjectMapper objectMapper;
    private Map<String, String> redisStore;
    private AtomicReference<Instant> currentInstant;
    private Clock mutableClock;
    private GroupOrderSseHub sseHub;
    private GroupOrderService service;
    private AuthContext host;
    private AuthContext otherUser;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        redisStore = new ConcurrentHashMap<>();
        currentInstant = new AtomicReference<>(Instant.parse("2026-12-21T03:00:00Z"));
        mutableClock = new Clock() {
            @Override public ZoneId getZone() { return ZoneId.of("Asia/Ho_Chi_Minh"); }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return currentInstant.get(); }
        };

        lenient().when(redis.opsForValue()).thenReturn(valueOps);
        lenient().when(redis.hasKey(anyString())).thenAnswer(inv -> redisStore.containsKey(inv.getArgument(0)));
        lenient().when(valueOps.get(anyString())).thenAnswer(inv -> redisStore.get(inv.getArgument(0)));
        lenient().doAnswer(inv -> {
            String k = inv.getArgument(0);
            String v = inv.getArgument(1);
            redisStore.put(k, v);
            return null;
        }).when(valueOps).set(anyString(), anyString(), any(Duration.class));

        lenient().when(productClient.resolve(any())).thenAnswer(inv -> {
            ProductClient.ResolveRequest req = inv.getArgument(0);
            List<ProductClient.ResolvedLine> lines = new ArrayList<>();
            for (ProductClient.ResolveItem it : req.items()) {
                lines.add(new ProductClient.ResolvedLine(
                        it.ref(), it.productId(), "Cà phê #" + it.productId(),
                        null, 35000L, List.of(), 35000L, 120
                ));
            }
            return new ProductClient.ResolveResponse(lines, List.of());
        });

        sseHub = new GroupOrderSseHub(objectMapper, null);
        service = new GroupOrderService(redis, objectMapper, productClient, userClient, orderService, sseHub, mutableClock, 3);
        host = new AuthContext(10L, "CUSTOMER", Set.of(), 1L, null, null);
        otherUser = new AuthContext(20L, "CUSTOMER", Set.of(), 1L, null, null);
    }

    @Test
    void rejectsWhenTierBelow3() {
        GroupOrderService tier2 = new GroupOrderService(
                redis, objectMapper, productClient, userClient, orderService, sseHub, mutableClock, 2);
        ApiException ex = assertThrows(ApiException.class,
                () -> tier2.create(host, new CreateGroupOrderRequest(OrderChannel.QR_TABLE, "tbl-tok-1")));
        assertEquals(503, ex.getStatus());
        assertEquals(ErrorCode.FEATURE_UNAVAILABLE, ex.getCode());
    }

    @Test
    void participantCannotDeleteOtherParticipantItemButHostCan() {
        GroupOrder created = service.create(host, new CreateGroupOrderRequest(OrderChannel.QR_TABLE, "tbl-tok-1"));
        assertEquals(8, created.code().length());
        assertEquals(GroupOrderStatus.OPEN, created.status());

        JoinGroupOrderResponse alice = service.join(created.code(), new JoinGroupOrderRequest("Alice"));
        JoinGroupOrderResponse bob = service.join(created.code(), new JoinGroupOrderRequest("Bob"));
        assertTrue(alice.participantToken().length() >= 22);
        assertTrue(bob.participantToken().length() >= 22);
        assertNotEquals(alice.participantToken(), bob.participantToken());

        GroupOrder afterAliceAdd = service.putItem(created.code(), alice.participantToken(), null,
                new CartLineInput(1L, 1, List.of(), "Ít đá"));
        assertEquals(1, afterAliceAdd.items().size());
        String aliceItemKey = afterAliceAdd.items().get(0).itemKey();

        GroupOrder afterBobAdd = service.putItem(created.code(), bob.participantToken(), null,
                new CartLineInput(2L, 2, List.of(), null));
        assertEquals(2, afterBobAdd.items().size());
        String bobItemKey = afterBobAdd.items().stream()
                .filter(i -> !i.itemKey().equals(aliceItemKey)).findFirst().orElseThrow().itemKey();

        // Bob cannot delete Alice's item
        ApiException forbidden = assertThrows(ApiException.class,
                () -> service.deleteItem(created.code(), aliceItemKey, bob.participantToken(), null));
        assertEquals(403, forbidden.getStatus());
        assertEquals(ErrorCode.PERMISSION_DENIED, forbidden.getCode());

        // Alice can delete her own item
        GroupOrder afterAliceDelete = service.deleteItem(created.code(), aliceItemKey, alice.participantToken(), null);
        assertEquals(1, afterAliceDelete.items().size());
        assertEquals(bobItemKey, afterAliceDelete.items().get(0).itemKey());

        // Host can delete Bob's item
        GroupOrder afterHostDelete = service.deleteItem(created.code(), bobItemKey, null, host);
        assertTrue(afterHostDelete.items().isEmpty());
    }

    @Test
    void lockedGroupRejectsJoinAndItemMutations() {
        GroupOrder created = service.create(host, new CreateGroupOrderRequest(OrderChannel.QR_TABLE, "tbl-tok-1"));
        JoinGroupOrderResponse alice = service.join(created.code(), new JoinGroupOrderRequest("Alice"));
        GroupOrder withItem = service.putItem(created.code(), alice.participantToken(), null,
                new CartLineInput(1L, 1, List.of(), null));
        String itemKey = withItem.items().get(0).itemKey();

        // Non-host cannot lock
        ApiException notHost = assertThrows(ApiException.class, () -> service.lock(otherUser, created.code()));
        assertEquals(403, notHost.getStatus());

        GroupOrder locked = service.lock(host, created.code());
        assertEquals(GroupOrderStatus.LOCKED, locked.status());

        ApiException joinEx = assertThrows(ApiException.class,
                () -> service.join(created.code(), new JoinGroupOrderRequest("Charlie")));
        assertEquals(409, joinEx.getStatus());
        assertEquals(ErrorCode.GROUP_ORDER_LOCKED, joinEx.getCode());

        ApiException putEx = assertThrows(ApiException.class,
                () -> service.putItem(created.code(), alice.participantToken(), null,
                        new CartLineInput(2L, 1, List.of(), null)));
        assertEquals(409, putEx.getStatus());
        assertEquals(ErrorCode.GROUP_ORDER_LOCKED, putEx.getCode());

        ApiException delEx = assertThrows(ApiException.class,
                () -> service.deleteItem(created.code(), itemKey, alice.participantToken(), null));
        assertEquals(409, delEx.getStatus());
        assertEquals(ErrorCode.GROUP_ORDER_LOCKED, delEx.getCode());
    }

    @Test
    void expiredGroupReturns410OnMutationsAndExpiredStatusOnGet() {
        GroupOrder created = service.create(host, new CreateGroupOrderRequest(OrderChannel.QR_TABLE, "tbl-tok-1"));
        JoinGroupOrderResponse alice = service.join(created.code(), new JoinGroupOrderRequest("Alice"));
        service.putItem(created.code(), alice.participantToken(), null, new CartLineInput(1L, 1, List.of(), null));

        // Advance time beyond 2 hours TTL
        currentInstant.set(currentInstant.get().plus(Duration.ofHours(2).plusSeconds(1)));

        GroupOrder fetched = service.get(created.code());
        assertEquals(GroupOrderStatus.EXPIRED, fetched.status());

        ApiException joinEx = assertThrows(ApiException.class,
                () -> service.join(created.code(), new JoinGroupOrderRequest("Late")));
        assertEquals(410, joinEx.getStatus());
        assertEquals(ErrorCode.GROUP_ORDER_EXPIRED, joinEx.getCode());

        ApiException putEx = assertThrows(ApiException.class,
                () -> service.putItem(created.code(), alice.participantToken(), null,
                        new CartLineInput(1L, 1, List.of(), null)));
        assertEquals(410, putEx.getStatus());
        assertEquals(ErrorCode.GROUP_ORDER_EXPIRED, putEx.getCode());

        ApiException lockEx = assertThrows(ApiException.class, () -> service.lock(host, created.code()));
        assertEquals(410, lockEx.getStatus());
        assertEquals(ErrorCode.GROUP_ORDER_EXPIRED, lockEx.getCode());

        ApiException checkoutEx = assertThrows(ApiException.class,
                () -> service.checkout(host, created.code(), null));
        assertEquals(410, checkoutEx.getStatus());
        assertEquals(ErrorCode.GROUP_ORDER_EXPIRED, checkoutEx.getCode());
    }

    @Test
    void hostCheckoutSucceedsOnceAndSecondCheckoutReturns409GroupOrderLocked() {
        GroupOrder created = service.create(host, new CreateGroupOrderRequest(OrderChannel.QR_TABLE, "tbl-tok-1"));
        JoinGroupOrderResponse alice = service.join(created.code(), new JoinGroupOrderRequest("Alice"));
        service.putItem(created.code(), alice.participantToken(), null, new CartLineInput(1L, 2, List.of(), null));

        SseEmitter emitter = service.stream(created.code());
        assertNotNull(emitter);
        assertEquals(1, sseHub.getClients().size());

        OrderDto mockOrder = new OrderDto(
                99L, "MC-261221-0099", 1L, OrderChannel.QR_TABLE, ServiceType.DINE_IN,
                OrderStatus.PENDING, PaymentStatus.UNPAID, PaymentMethod.CASH,
                10L, "Host", null, 1L, "Bàn 1", null, null,
                List.of(), 70000L, null, 0L, 0, 0L, 0L, 70000L, 0L,
                null, null, null, null, null, null, null, null, null
        );
        when(orderService.createCustomerOrderFromItems(eq(host), any(CreateOrderRequest.class), anyList()))
                .thenReturn(mockOrder);

        // Non-host cannot checkout
        ApiException notHost = assertThrows(ApiException.class,
                () -> service.checkout(otherUser, created.code(), null));
        assertEquals(403, notHost.getStatus());

        // First checkout succeeds
        OrderDto result = service.checkout(host, created.code(), null);
        assertEquals(99L, result.id());

        GroupOrder afterCheckout = service.get(created.code());
        assertEquals(GroupOrderStatus.CHECKED_OUT, afterCheckout.status());
        assertEquals(99L, afterCheckout.orderId());

        // Second checkout returns 409 GROUP_ORDER_LOCKED
        ApiException secondEx = assertThrows(ApiException.class,
                () -> service.checkout(host, created.code(), null));
        assertEquals(409, secondEx.getStatus());
        assertEquals(ErrorCode.GROUP_ORDER_LOCKED, secondEx.getCode());

        verify(orderService, times(1)).createCustomerOrderFromItems(eq(host), any(), anyList());
    }
}
