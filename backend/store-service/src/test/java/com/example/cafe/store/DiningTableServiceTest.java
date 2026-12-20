package com.example.cafe.store;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.web.AuthContext;
import com.example.cafe.store.client.OrderClient;
import com.example.cafe.store.client.OrderServiceGateway;
import com.example.cafe.store.dto.StoreDtos.*;
import com.example.cafe.store.entity.DiningTable;
import com.example.cafe.store.event.StoreEventPublisher;
import com.example.cafe.store.repository.BranchRepository;
import com.example.cafe.store.repository.DiningTableRepository;
import com.example.cafe.store.service.BranchConfigCache;
import com.example.cafe.store.service.DiningTableService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DiningTableServiceTest {

    private DiningTableRepository tableRepo;
    private BranchRepository branchRepo;
    private BranchConfigCache branchConfigCache;
    private OrderClient orderClient;
    private OrderServiceGateway orderServiceGateway;
    private StoreEventPublisher eventPublisher;
    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private DiningTableService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        tableRepo = mock(DiningTableRepository.class);
        branchRepo = mock(BranchRepository.class);
        branchConfigCache = mock(BranchConfigCache.class);
        orderClient = mock(OrderClient.class);
        eventPublisher = mock(StoreEventPublisher.class);
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(tableRepo.save(any(DiningTable.class))).thenAnswer(inv -> inv.getArgument(0));
        when(tableRepo.findByMergedIntoId(anyLong())).thenReturn(List.of());

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-18T05:00:00Z"), ZoneOffset.UTC);
        orderServiceGateway = new OrderServiceGateway(orderClient, fixedClock);
        service = new DiningTableService(
                tableRepo, branchRepo, branchConfigCache, orderServiceGateway, eventPublisher,
                redisTemplate, new ObjectMapper(), fixedClock, "http://localhost:8080"
        );
    }

    private DiningTable table(long id, String name, String status, String sessionId) {
        DiningTable t = new DiningTable();
        t.setId(id);
        t.setBranchId(1L);
        t.setName(name);
        t.setZone("Tầng 1");
        t.setSeats(4);
        t.setStatus(status);
        t.setQrToken("tok-" + id);
        t.setSessionId(sessionId);
        t.setOpenOrderIdsJson("[]");
        return t;
    }

    @Test
    void openSessionSetsGuestSessionInRedisAndRejectsMergedChild() {
        // Bàn trống -> tạo UUID mới + ghi Redis guest:session:{sessionId} = tableId TTL 4h
        DiningTable emptyTable = table(1L, "Bàn 1", "EMPTY", null);
        when(tableRepo.findByQrToken("tok-1")).thenReturn(Optional.of(emptyTable));

        TableSession session = service.openSession("tok-1");
        assertEquals(1L, session.tableId());
        assertEquals("Bàn 1", session.tableName());
        assertEquals(1L, session.branchId());
        assertNotNull(session.sessionId());
        verify(valueOps).set("guest:session:" + session.sessionId(), "1", Duration.ofHours(4));

        // Bàn phụ (mergedIntoId != null) -> 404 TABLE_TOKEN_INVALID
        DiningTable mergedChild = table(2L, "Bàn 2", "OCCUPIED", "sess-main");
        mergedChild.setMergedIntoId(1L);
        when(tableRepo.findByQrToken("tok-2")).thenReturn(Optional.of(mergedChild));

        ApiException mergedEx = assertThrows(ApiException.class, () -> service.openSession("tok-2"));
        assertEquals(404, mergedEx.getStatus());
        assertEquals(ErrorCode.TABLE_TOKEN_INVALID, mergedEx.getCode());

        // Token không tồn tại -> 404 TABLE_TOKEN_INVALID
        when(tableRepo.findByQrToken("bad-tok")).thenReturn(Optional.empty());
        ApiException badEx = assertThrows(ApiException.class, () -> service.openSession("bad-tok"));
        assertEquals(404, badEx.getStatus());
        assertEquals(ErrorCode.TABLE_TOKEN_INVALID, badEx.getCode());
    }

    @Test
    void seatAndRequestBillTransitions() {
        DiningTable t1 = table(1L, "Bàn 1", "EMPTY", null);
        when(tableRepo.findById(1L)).thenReturn(Optional.of(t1));

        DiningTableDto seated = service.seat(1L);
        assertEquals("OCCUPIED", seated.status());
        assertNotNull(seated.sessionId());
        verify(valueOps).set("guest:session:" + seated.sessionId(), "1", Duration.ofHours(4));

        // Guest của chính bàn đó gọi request-bill -> AWAITING_PAYMENT
        AuthContext guestOwner = new AuthContext(99L, "GUEST", Set.of(), 1L, 1L, seated.sessionId());
        DiningTableDto billReq = service.requestBill(1L, guestOwner);
        assertEquals("AWAITING_PAYMENT", billReq.status());
        verify(eventPublisher, times(2)).publishTableStatusChanged(any());

        // Guest bàn khác bị từ chối 403
        AuthContext otherGuest = new AuthContext(100L, "GUEST", Set.of(), 1L, 2L, "other-sess");
        ApiException ex = assertThrows(ApiException.class, () -> service.requestBill(1L, otherGuest));
        assertEquals(403, ex.getStatus());
        assertEquals(ErrorCode.PERMISSION_DENIED, ex.getCode());
    }

    @Test
    void releaseBlocksOnOpenOrUnpaidOrdersAndRequiresOrderServiceAndDeletesRedisSession() {
        DiningTable t1 = table(1L, "Bàn 1", "AWAITING_PAYMENT", "sess-1");
        DiningTable child = table(2L, "Bàn 2", "AWAITING_PAYMENT", "sess-1");
        child.setMergedIntoId(1L);
        when(tableRepo.findById(1L)).thenReturn(Optional.of(t1));
        when(tableRepo.findByMergedIntoId(1L)).thenReturn(List.of(child));

        // order-service không phản hồi -> bắt buộc 503 SERVICE_UNAVAILABLE
        doThrow(new RuntimeException("connection refused")).when(orderClient).getTableSummaries("1,2");
        ApiException downEx = assertThrows(ApiException.class, () -> service.release(1L));
        assertEquals(503, downEx.getStatus());
        assertEquals(ErrorCode.SERVICE_UNAVAILABLE, downEx.getCode());

        // Còn openOrders > 0 -> 409 TABLE_HAS_OPEN_ORDERS
        doReturn(List.of(new TableOrderSummary(1L, List.of(10L), 1, 1, 50_000L)))
                .when(orderClient).getTableSummaries("1,2");
        ApiException openEx = assertThrows(ApiException.class, () -> service.release(1L));
        assertEquals(409, openEx.getStatus());
        assertEquals(ErrorCode.TABLE_HAS_OPEN_ORDERS, openEx.getCode());

        // Còn unpaidOrders > 0 -> 409 TABLE_HAS_OPEN_ORDERS
        doReturn(List.of(new TableOrderSummary(1L, List.of(), 0, 1, 50_000L)))
                .when(orderClient).getTableSummaries("1,2");
        ApiException unpaidEx = assertThrows(ApiException.class, () -> service.release(1L));
        assertEquals(409, unpaidEx.getStatus());
        assertEquals(ErrorCode.TABLE_HAS_OPEN_ORDERS, unpaidEx.getCode());

        // Không còn đơn mở / chưa thanh toán -> release thành công, xoá guest:session:*, giải phóng bàn phụ, phát table.events
        doReturn(List.of(new TableOrderSummary(1L, List.of(), 0, 0, 0L)))
                .when(orderClient).getTableSummaries("1,2");
        DiningTableDto released = service.release(1L);
        assertEquals("EMPTY", released.status());
        assertNull(released.sessionId());
        assertEquals("EMPTY", child.getStatus());
        assertNull(child.getMergedIntoId());
        verify(redisTemplate).delete("guest:session:sess-1");
        verify(eventPublisher, times(2)).publishTableStatusChanged(any());
    }

    @Test
    void listByBranchEnrichesSummariesAndFallsBackToMemoryCache() {
        DiningTable t1 = table(1L, "Bàn 1", "OCCUPIED", "sess-1");
        when(tableRepo.findByBranchIdOrderByIdAsc(1L)).thenReturn(List.of(t1));

        // Lần 1: order-service trả về -> làm giàu amountDue & lưu cache 5 phút
        when(orderClient.getTableSummaries("1"))
                .thenReturn(List.of(new TableOrderSummary(1L, List.of(101L), 1, 1, 85_000L)));
        List<DiningTableDto> first = service.listByBranch(1L);
        assertEquals(1, first.size());
        assertEquals(85_000L, first.get(0).amountDue());
        assertEquals(List.of(101L), first.get(0).openOrderIds());

        // Lần 2: order-service lỗi -> fallback lấy lại từ cache 5 phút
        when(orderClient.getTableSummaries("1")).thenThrow(new RuntimeException("timeout"));
        List<DiningTableDto> fallback = service.listByBranch(1L);
        assertEquals(85_000L, fallback.get(0).amountDue());
    }

    @Test
    void moveTableChecksBusyReassignsAndRollsBackOnOrderServiceError() {
        DiningTable src = table(1L, "Bàn 1", "OCCUPIED", "sess-move");
        src.setOpenOrderIdsJson("[101]");
        src.setAmountDue(53000);
        DiningTable busyDest = table(2L, "Bàn 2", "OCCUPIED", "sess-other");
        DiningTable emptyDest = table(3L, "Bàn 3", "EMPTY", null);

        when(tableRepo.findById(1L)).thenReturn(Optional.of(src));
        when(tableRepo.findById(2L)).thenReturn(Optional.of(busyDest));
        when(tableRepo.findById(3L)).thenReturn(Optional.of(emptyDest));

        ApiException busy = assertThrows(ApiException.class, () -> service.move(1L, new MoveTableRequest(2L)));
        assertEquals(409, busy.getStatus());
        assertEquals(ErrorCode.TABLE_BUSY, busy.getCode());

        // Khi order-service reassign lỗi -> 503 SERVICE_UNAVAILABLE, bàn nguồn giữ nguyên
        doThrow(new RuntimeException("order-service down"))
                .when(orderClient).reassignTable(new ReassignTableRequest(1L, 3L, "Bàn 3"));
        ApiException err = assertThrows(ApiException.class, () -> service.move(1L, new MoveTableRequest(3L)));
        assertEquals(503, err.getStatus());
        assertEquals(ErrorCode.SERVICE_UNAVAILABLE, err.getCode());
        assertEquals("OCCUPIED", src.getStatus());

        // Thành công -> cập nhật bàn + Redis guest:session
        doNothing().when(orderClient).reassignTable(new ReassignTableRequest(1L, 3L, "Bàn 3"));
        DiningTableDto moved = service.move(1L, new MoveTableRequest(3L));
        assertEquals(3L, moved.id());
        assertEquals("OCCUPIED", moved.status());
        assertEquals("sess-move", moved.sessionId());
        assertEquals("EMPTY", src.getStatus());
        assertNull(src.getSessionId());
        verify(valueOps).set("guest:session:sess-move", "3", Duration.ofHours(4));
    }
}
