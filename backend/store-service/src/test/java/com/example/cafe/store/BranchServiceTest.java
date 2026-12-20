package com.example.cafe.store;

import com.cafe.common.web.AuthContext;
import com.example.cafe.store.client.OrderServiceGateway;
import com.example.cafe.store.dto.StoreDtos.*;
import com.example.cafe.store.entity.Branch;
import com.example.cafe.store.event.StoreEventPublisher;
import com.example.cafe.store.repository.BranchRepository;
import com.example.cafe.store.service.BranchConfigCache;
import com.example.cafe.store.service.BranchService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BranchServiceTest {

    private BranchRepository branchRepository;
    private BranchConfigCache branchConfigCache;
    private OrderServiceGateway orderServiceGateway;
    private StoreEventPublisher eventPublisher;
    private BranchService branchService;

    private List<OpeningHours> defaultHours() {
        return List.of(
                new OpeningHours(1, "07:00", "22:00", false),
                new OpeningHours(2, "07:00", "22:00", false),
                new OpeningHours(3, "07:00", "22:00", false),
                new OpeningHours(4, "07:00", "22:00", false),
                new OpeningHours(5, "07:00", "22:00", false),
                new OpeningHours(6, "07:00", "22:00", false),
                new OpeningHours(7, "08:00", "21:00", true) // CN đóng cửa để test
        );
    }

    private CachedBranchConfig sampleConfig() {
        return new CachedBranchConfig(
                1L,
                "Mộc Coffee - Quận 1",
                "123 Lê Lợi, Q1",
                "028 3822 1234",
                10.7731,
                106.7009,
                defaultHours(),
                new VietQrInfo("970436", "Vietcombank", "0071001234567", "MOC COFFEE"),
                new ShippingPolicy(true, 6, List.of(
                        new DeliveryTier(2, 15000),
                        new DeliveryTier(4, 25000),
                        new DeliveryTier(6, 35000)
                ), 200000L, 15, 5),
                new PickupConfig(15, 6, 15),
                10
        );
    }

    @BeforeEach
    void setUp() {
        branchRepository = mock(BranchRepository.class);
        branchConfigCache = mock(BranchConfigCache.class);
        orderServiceGateway = mock(OrderServiceGateway.class);
        eventPublisher = mock(StoreEventPublisher.class);
        // 2026-12-18 (Thứ 6) 10:00:00 +07:00 = 03:00:00Z
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-18T03:00:00Z"), BranchService.VN_ZONE);
        branchService = new BranchService(
                branchRepository, branchConfigCache, orderServiceGateway,
                eventPublisher, new ObjectMapper(), fixedClock
        );
    }

    @Test
    void isOpenNowRespectsVnTimeAndClosedDay() {
        List<OpeningHours> hours = defaultHours();
        ZonedDateTime morningOpen = ZonedDateTime.of(2026, 12, 18, 7, 0, 0, 0, BranchService.VN_ZONE);
        ZonedDateTime beforeOpen = ZonedDateTime.of(2026, 12, 18, 6, 59, 0, 0, BranchService.VN_ZONE);
        ZonedDateTime atClose = ZonedDateTime.of(2026, 12, 18, 22, 0, 0, 0, BranchService.VN_ZONE);
        ZonedDateTime sundayNoon = ZonedDateTime.of(2026, 12, 20, 12, 0, 0, 0, BranchService.VN_ZONE);

        assertTrue(BranchService.computeIsOpenNow(hours, morningOpen));
        assertFalse(BranchService.computeIsOpenNow(hours, beforeOpen));
        assertFalse(BranchService.computeIsOpenNow(hours, atClose));
        assertFalse(BranchService.computeIsOpenNow(hours, sundayNoon));
    }

    @Test
    void pickupSlotsOnlyTodayWithLeadMinutesAndCapacity() {
        List<OpeningHours> hours = defaultHours();
        PickupConfig cfg = new PickupConfig(15, 6, 15);
        // 21:20 -> minStart = 21:35 -> chỉ còn 1 slot 21:45-22:00
        ZonedDateTime nowVn = ZonedDateTime.of(2026, 12, 18, 21, 20, 0, 0, BranchService.VN_ZONE);
        LocalDate today = nowVn.toLocalDate();

        List<PickupSlot> slots = BranchService.generatePickupSlots(hours, cfg, nowVn, today, s -> 6);
        assertEquals(1, slots.size());
        assertEquals(21, slots.get(0).start().getHour());
        assertEquals(45, slots.get(0).start().getMinute());
        assertEquals(22, slots.get(0).end().getHour());
        assertEquals(0, slots.get(0).end().getMinute());
        assertEquals(0, slots.get(0).remaining());
        assertFalse(slots.get(0).available());

        // Ngày khác hôm nay -> []
        assertTrue(BranchService.generatePickupSlots(hours, cfg, nowVn, today.plusDays(1), s -> 0).isEmpty());
        assertTrue(BranchService.generatePickupSlots(hours, cfg, nowVn, today.minusDays(1), s -> 0).isEmpty());
    }

    @Test
    void pickupSlotsUsesOrderServiceLoad() {
        when(branchConfigCache.getBranchConfig(1L)).thenReturn(sampleConfig());
        OffsetDateTime slot1015 = OffsetDateTime.of(2026, 12, 18, 10, 15, 0, 0, ZoneOffset.ofHours(7));
        when(orderServiceGateway.getPickupLoadWithFallback(1L, "2026-12-18"))
                .thenReturn(List.of(new PickupSlotLoad(slot1015, 4)));

        List<PickupSlot> slots = branchService.getPickupSlots(1L, "2026-12-18");
        assertFalse(slots.isEmpty());
        PickupSlot first = slots.get(0);
        assertEquals(slot1015, first.start());
        assertEquals(2, first.remaining()); // max 6 - 4 = 2
        assertTrue(first.available());
    }

    @Test
    void orderContextAndPaymentConfigReturnExpectedFields() {
        when(branchConfigCache.getBranchConfig(1L)).thenReturn(sampleConfig());

        BranchOrderContext ctx = branchService.getOrderContext(1L);
        assertEquals(1L, ctx.branchId());
        assertTrue(ctx.isOpenNow());
        assertEquals(10, ctx.acceptTimeoutMinutes());
        assertEquals(6, ctx.pickup().maxOrdersPerSlot());

        BranchPaymentConfig pay = branchService.getPaymentConfig(1L);
        assertEquals(1L, pay.branchId());
        assertEquals("Mộc Coffee - Quận 1", pay.branchName());
        assertEquals("970436", pay.vietQr().bankBin());
    }

    @Test
    void updateBranchPublishesConfigAudit() {
        Branch existing = new Branch();
        existing.setId(1L);
        existing.setName("Old Name");
        existing.setAddress("Old Addr");
        existing.setPhone("0280000000");
        existing.setLat(10.77);
        existing.setLng(106.70);
        existing.setAcceptTimeoutMinutes(10);

        when(branchRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(branchRepository.save(any(Branch.class))).thenAnswer(inv -> inv.getArgument(0));
        when(branchConfigCache.toCachedConfig(any(Branch.class))).thenReturn(sampleConfig());

        BranchInput input = new BranchInput(
                "Mộc Coffee - Quận 1", "123 Lê Lợi, Q1", "028 3822 1234",
                10.7731, 106.7009, defaultHours(),
                new VietQrInfo("970436", "Vietcombank", "0071001234567", "MOC COFFEE"),
                sampleConfig().shipping(), sampleConfig().pickup(), 10
        );
        AuthContext owner = new AuthContext(1L, "OWNER", Set.of("CONFIG_MANAGE"), 1L, null, null);

        BranchDto updated = branchService.update(1L, input, owner);
        assertEquals("Mộc Coffee - Quận 1", updated.name());
        verify(eventPublisher).publishConfigAudit(eq(owner), eq("BRANCH"), eq("1"), anyMap(), anyMap(), anyString());
    }
}
