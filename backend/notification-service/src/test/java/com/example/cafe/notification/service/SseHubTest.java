package com.example.cafe.notification.service;

import com.cafe.common.web.AuthContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class SseHubTest {

    private final AuthContext guestTable5 = new AuthContext(900L, "GUEST", Set.of(), 1L, 5L, "sess-5");
    private final AuthContext customer10 = new AuthContext(10L, "CUSTOMER", Set.of(), 1L, null, null);
    private final AuthContext customer11 = new AuthContext(11L, "CUSTOMER", Set.of(), 1L, null, null);
    private final AuthContext waiter = new AuthContext(2L, "WAITER", Set.of("ORDER_CONFIRM", "ORDER_VIEW_ALL", "TABLE_VIEW"), 1L, null, null);
    private final AuthContext barista = new AuthContext(3L, "BARISTA", Set.of("ORDER_KDS", "ORDER_VIEW_ALL"), 1L, null, null);

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void orderNewOnlyTargetsOrderConfirm() {
        var pred = SseHub.forOrderNew();
        assertTrue(pred.test(waiter));
        assertFalse(pred.test(barista));
        assertFalse(pred.test(customer10));
        assertFalse(pred.test(guestTable5));
    }

    @Test
    void orderStatusTargetsOwnerGuestSessionAndOrderViewAll() {
        var predForCustomer = SseHub.forOrderStatus(10L, null);
        assertTrue(predForCustomer.test(customer10));
        assertFalse(predForCustomer.test(customer11));
        assertTrue(predForCustomer.test(waiter));
        assertTrue(predForCustomer.test(barista));
        assertFalse(predForCustomer.test(guestTable5));

        var predForGuest = SseHub.forOrderStatus(null, "sess-5");
        assertTrue(predForGuest.test(guestTable5));
        assertTrue(predForGuest.test(waiter));
        assertTrue(predForGuest.test(barista));
        assertFalse(predForGuest.test(customer10));
    }

    @Test
    void kdsTicketOnlyTargetsOrderKds() {
        var pred = SseHub.forKdsTicket();
        assertTrue(pred.test(barista));
        assertFalse(pred.test(waiter));
        assertFalse(pred.test(customer10));
        assertFalse(pred.test(guestTable5));
    }

    @Test
    void tableStatusTargetsTableViewAndTableGuest() {
        var pred = SseHub.forTableStatus(5L, "sess-5");
        assertTrue(pred.test(waiter));
        assertTrue(pred.test(guestTable5));
        assertFalse(pred.test(barista));
        assertFalse(pred.test(customer10));
    }

    @Test
    void menuAvailabilityTargetsAll() {
        var pred = SseHub.forAll();
        assertTrue(pred.test(waiter));
        assertTrue(pred.test(barista));
        assertTrue(pred.test(customer10));
        assertTrue(pred.test(guestTable5));
    }

    @Test
    void notificationNeverTargetsGuest() {
        assertFalse(SseHub.forUser(900L).test(guestTable5));
        assertTrue(SseHub.forUser(10L).test(customer10));
        assertFalse(SseHub.forUser(10L).test(customer11));
    }

    @Test
    void redisFanoutPublishesToChannelAndDeliversToMatchingClientsWithPerConnectionId() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.convertAndSend(eq(SseHub.FANOUT_CHANNEL), any(String.class))).thenReturn(1L);

        SseHub hub = new SseHub(objectMapper, redis);
        SseEmitter waiterEmitter = mock(SseEmitter.class);
        SseEmitter baristaEmitter = mock(SseEmitter.class);
        hub.register(waiter, waiterEmitter);
        hub.register(barista, baristaEmitter);

        // Publish order.new -> should publish to Redis rt:fanout
        hub.publishOrderNew(Map.of("id", 101L, "code", "MC-261220-0001"));

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(redis).convertAndSend(eq(SseHub.FANOUT_CHANNEL), captor.capture());

        // Simulate receiving fanout message from Redis pub/sub
        hub.onFanoutMessage(captor.getValue());

        // waiter receives initial comment + order.new (2 sends); barista only receives initial comment (1 send)
        verify(waiterEmitter, times(2)).send(any(SseEmitter.SseEventBuilder.class));
        verify(baristaEmitter, times(1)).send(any(SseEmitter.SseEventBuilder.class));

        // Verify per-connection eventId sequence incremented only for waiter
        SseHub.Client waiterClient = hub.getClients().stream().filter(c -> c.user().equals(waiter)).findFirst().orElseThrow();
        SseHub.Client baristaClient = hub.getClients().stream().filter(c -> c.user().equals(barista)).findFirst().orElseThrow();
        assertEquals(1L, waiterClient.eventIdSeq().get());
        assertEquals(0L, baristaClient.eventIdSeq().get());
    }

    @Test
    void fallsBackToLocalDeliveryWhenRedisUnavailable() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.convertAndSend(eq(SseHub.FANOUT_CHANNEL), any(String.class)))
                .thenThrow(new RuntimeException("Redis down"));

        SseHub hub = new SseHub(objectMapper, redis);
        SseEmitter customerEmitter = mock(SseEmitter.class);
        hub.register(customer10, customerEmitter);

        hub.publishMenuAvailability(Map.of("productId", 5L, "available", false));

        // initial comment + fallback local delivery
        verify(customerEmitter, times(2)).send(any(SseEmitter.SseEventBuilder.class));
    }
}
