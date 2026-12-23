package com.example.cafe.order.service;

import com.cafe.common.web.AuthContext;
import com.example.cafe.order.client.ProductClient;
import com.example.cafe.order.client.StoreClient;
import com.example.cafe.order.client.UserClient;
import com.example.cafe.order.dto.CartDtos;
import com.example.cafe.order.dto.OrderDtos.*;
import com.example.cafe.order.entity.OrderEntity;
import com.example.cafe.order.repository.OrderRepository;
import com.example.cafe.order.repository.OrderStatusHistoryRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderTransactionSyncTest {

    @Mock private OrderRepository orderRepo;
    @Mock private OrderStatusHistoryRepository historyRepo;
    @Mock private OrderCodeGenerator codeGenerator;
    @Mock private CartService cartService;
    @Mock private PickupSlotService pickupSlotService;
    @Mock private ProductClient productClient;
    @Mock private StoreClient storeClient;
    @Mock private UserClient userClient;
    @Mock private OrderEventPublisher eventPublisher;

    private OrderService orderService;
    private Clock clock;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-12-20T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        OrderMapper mapper = new OrderMapper(new ObjectMapper(), clock, 8);
        orderService = new OrderService(
                orderRepo, historyRepo, codeGenerator, cartService, pickupSlotService,
                productClient, storeClient, userClient, mapper, eventPublisher, clock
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

    private CreateOrderRequest pickupRequest() {
        OffsetDateTime slot = OffsetDateTime.parse("2026-12-20T10:30:00+07:00");
        return new CreateOrderRequest(
                OrderChannel.PICKUP, null, null, null, slot, null, null,
                null, 0, PaymentMethod.CASH, null, "Khách Test", "ít đá"
        );
    }

    private void stubHappyPathPickup() {
        CartDtos.StoredCartItem stored = new CartDtos.StoredCartItem("k1", 1L, 1, List.of(), null);
        when(cartService.loadStored(any())).thenReturn(List.of(stored));
        List<StoreClient.OpeningHours> hours = List.of(
                new StoreClient.OpeningHours(7, "07:00", "22:00", false)
        );
        when(storeClient.getBranchOrderContext(1L)).thenReturn(new StoreClient.BranchOrderContext(
                1L, hours, true, new StoreClient.PickupConfig(15, 6, 15), null, 10
        ));
        when(pickupSlotService.reserve(eq(1L), any(), eq(15), eq(6)))
                .thenReturn("pickup:slot:1:202612201030");
        when(productClient.resolve(any())).thenReturn(new ProductClient.ResolveResponse(
                List.of(new ProductClient.ResolvedLine(0, 1L, "Cà phê sữa", null, 29000L, List.of(), 29000L, 120)),
                List.of()
        ));
        when(codeGenerator.nextCode()).thenReturn("MC-261220-0001");
        when(orderRepo.save(any(OrderEntity.class))).thenAnswer(inv -> {
            OrderEntity e = inv.getArgument(0);
            e.setId(99L);
            return e;
        });
    }

    @Test
    void whenCommitSucceeds_cartIsClearedAndSlotIsKept() {
        stubHappyPathPickup();
        AuthContext user = customer();

        orderService.createCustomerOrder(user, pickupRequest());

        verify(cartService, never()).clear(any());
        verify(pickupSlotService, never()).release(any());

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
            sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        }

        verify(cartService, times(1)).clear(user);
        verify(pickupSlotService, never()).release(any());
    }

    @Test
    void whenCommitFails_cartIsPreservedAndSlotIsReleased() {
        stubHappyPathPickup();
        AuthContext user = customer();

        orderService.createCustomerOrder(user, pickupRequest());

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        }

        verify(cartService, never()).clear(any());
        verify(pickupSlotService, times(1)).release("pickup:slot:1:202612201030");
    }
}
