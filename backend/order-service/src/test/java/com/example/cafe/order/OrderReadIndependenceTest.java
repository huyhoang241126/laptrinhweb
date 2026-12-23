package com.example.cafe.order;

import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.example.cafe.order.client.MarketingClient;
import com.example.cafe.order.client.ProductClient;
import com.example.cafe.order.client.StoreClient;
import com.example.cafe.order.client.UserClient;
import com.example.cafe.order.dto.CartDtos;
import com.example.cafe.order.dto.OrderDtos.*;
import com.example.cafe.order.entity.OrderEntity;
import com.example.cafe.order.entity.OrderItemEntity;
import com.example.cafe.order.repository.OrderRepository;
import com.example.cafe.order.repository.OrderStatusHistoryRepository;
import com.example.cafe.order.service.CartService;
import com.example.cafe.order.service.OrderCodeGenerator;
import com.example.cafe.order.service.OrderEventPublisher;
import com.example.cafe.order.service.OrderMapper;
import com.example.cafe.order.service.OrderService;
import com.example.cafe.order.service.PickupSlotService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Lab 7 — Database per Service:
 * Kiểm chứng đọc đơn hàng (GET /api/orders/{id}, GET /api/orders/me, danh sách đơn nhân viên)
 * hoàn toàn độc lập với product-service, user-service, store-service (không gọi Feign client nào),
 * và kiểm chứng dữ liệu snapshot khi tạo đơn được lấy từ service chủ quản, không tin body client.
 */
@ExtendWith(MockitoExtension.class)
class OrderReadIndependenceTest {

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

    private OrderService orderService;
    private Clock clock;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-12-20T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        OrderMapper mapper = new OrderMapper(new ObjectMapper(), clock, 8);
        orderService = new OrderService(
                orderRepo, historyRepo, codeGenerator, cartService, pickupSlotService,
                productClient, storeClient, userClient, marketingClient, mapper, eventPublisher, clock, 1
        );
    }

    private AuthContext customer() {
        return new AuthContext(10L, "CUSTOMER", Set.of(), 1L, null, null);
    }

    private AuthContext staff() {
        return new AuthContext(20L, "OWNER", Set.of("ORDER_VIEW_ALL"), 1L, null, null);
    }

    private OrderEntity sampleOrder(Long id) {
        Instant now = clock.instant();
        OrderEntity order = new OrderEntity();
        order.setId(id);
        order.setCode("MC-261220-0001");
        order.setBranchId(1L);
        order.setChannel(OrderChannel.PICKUP);
        order.setServiceType(ServiceType.TAKE_AWAY);
        order.setStatus(OrderStatus.CONFIRMED);
        order.setPaymentStatus(PaymentStatus.UNPAID);
        order.setPaymentMethod(PaymentMethod.CASH);
        order.setCustomerId(10L);
        order.setCustomerName("Nguyễn Minh An");
        order.setCustomerPhone("0901234567");
        order.setSubtotal(70000L);
        order.setTotal(70000L);
        order.setCreatedAt(now);
        order.setUpdatedAt(now);

        OrderItemEntity item = new OrderItemEntity();
        item.setId(501L);
        item.setProductId(1L);
        item.setProductName("Cà phê sữa đá");
        item.setQuantity(2);
        item.setUnitPrice(35000L);
        item.setLineTotal(70000L);
        item.setChosenJson("[]");
        item.setPrepStatus(PrepStatus.QUEUED);
        order.addItem(item);
        return order;
    }

    @Test
    void getOrder_readsPurelyFromOrderDb_zeroFeignCalls() {
        OrderEntity saved = sampleOrder(100L);
        when(orderRepo.findById(100L)).thenReturn(Optional.of(saved));

        OrderDto dto = orderService.getOrder(customer(), 100L);

        assertThat(dto.id()).isEqualTo(100L);
        assertThat(dto.customerName()).isEqualTo("Nguyễn Minh An");
        assertThat(dto.customerPhone()).isEqualTo("0901234567");
        assertThat(dto.total()).isEqualTo(70000L);
        assertThat(dto.items()).hasSize(1);
        assertThat(dto.items().get(0).productName()).isEqualTo("Cà phê sữa đá");
        assertThat(dto.items().get(0).unitPrice()).isEqualTo(35000L);
        assertThat(dto.items().get(0).lineTotal()).isEqualTo(70000L);

        verifyNoInteractions(productClient, userClient, storeClient, marketingClient);
    }

    @Test
    void myOrders_readsPurelyFromOrderDb_zeroFeignCalls() {
        OrderEntity saved = sampleOrder(101L);
        Page<OrderEntity> page = new PageImpl<>(List.of(saved));
        when(orderRepo.findByCustomerIdOrderByCreatedAtDesc(eq(10L), any(Pageable.class)))
                .thenReturn(page);

        PageResponse<OrderSummaryDto> result = orderService.myOrders(customer(), null, 0, 20);

        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0).id()).isEqualTo(101L);
        assertThat(result.content().get(0).customerName()).isEqualTo("Nguyễn Minh An");
        assertThat(result.content().get(0).firstItemName()).isEqualTo("Cà phê sữa đá");
        assertThat(result.content().get(0).total()).isEqualTo(70000L);

        verifyNoInteractions(productClient, userClient, storeClient, marketingClient);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchStaffOrders_readsPurelyFromOrderDb_zeroFeignCalls() {
        OrderEntity saved = sampleOrder(102L);
        Page<OrderEntity> page = new PageImpl<>(List.of(saved));
        when(orderRepo.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(page);

        PageResponse<OrderSummaryDto> result = orderService.searchStaffOrders(
                staff(), null, null, null, null, null, null, null, 0, 20
        );

        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0).id()).isEqualTo(102L);
        assertThat(result.content().get(0).total()).isEqualTo(70000L);

        verifyNoInteractions(productClient, userClient, storeClient, marketingClient);
    }

    @Test
    void createCustomerOrder_snapshotsProductAndUserFromAuthoritativeServices_ignoringClientSpoof() {
        CartDtos.StoredCartItem stored = new CartDtos.StoredCartItem("k1", 1L, 2, List.of(), "ít đá");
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
                List.of(new ProductClient.ResolvedLine(0, 1L, "Trà Đào Cam Sả", null, 45000L, List.of(), 45000L, 120)),
                List.of()
        ));
        when(userClient.getUser(10L)).thenReturn(new UserClient.UserInfo(
                10L, "Nguyễn Văn Thật", "real@cafe.local", "0909999888", "CUSTOMER", true, 1L
        ));
        when(codeGenerator.nextCode()).thenReturn("MC-261220-0002");
        when(orderRepo.save(any(OrderEntity.class))).thenAnswer(inv -> {
            OrderEntity e = inv.getArgument(0);
            e.setId(200L);
            return e;
        });

        OffsetDateTime slot = OffsetDateTime.parse("2026-12-20T10:30:00+07:00");
        // Client cố tình truyền tên & SĐT giả mạo trong body
        CreateOrderRequest spoofedReq = new CreateOrderRequest(
                OrderChannel.PICKUP, null, null, null, slot, null, null,
                null, 0, PaymentMethod.CASH, "0000000000", "Tên Giả Mạo", "ít đá"
        );

        OrderDto created = orderService.createCustomerOrder(customer(), spoofedReq);

        assertThat(created.customerName()).isEqualTo("Nguyễn Văn Thật");
        assertThat(created.customerPhone()).isEqualTo("0909999888");
        assertThat(created.items()).hasSize(1);
        assertThat(created.items().get(0).productName()).isEqualTo("Trà Đào Cam Sả");
        assertThat(created.items().get(0).unitPrice()).isEqualTo(45000L);
        assertThat(created.items().get(0).lineTotal()).isEqualTo(90000L);
        assertThat(created.subtotal()).isEqualTo(90000L);
        assertThat(created.total()).isEqualTo(90000L);
    }
}
