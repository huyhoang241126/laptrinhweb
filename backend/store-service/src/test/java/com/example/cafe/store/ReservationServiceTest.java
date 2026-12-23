package com.example.cafe.store;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.example.cafe.store.dto.StoreDtos.*;
import com.example.cafe.store.entity.DiningTable;
import com.example.cafe.store.entity.Reservation;
import com.example.cafe.store.event.StoreEventPublisher;
import com.example.cafe.store.repository.BranchRepository;
import com.example.cafe.store.repository.DiningTableRepository;
import com.example.cafe.store.repository.ReservationRepository;
import com.example.cafe.store.service.BranchConfigCache;
import com.example.cafe.store.service.ReservationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReservationServiceTest {

    @Mock
    private ReservationRepository reservationRepository;

    @Mock
    private DiningTableRepository tableRepository;

    @Mock
    private BranchRepository branchRepository;

    @Mock
    private BranchConfigCache branchConfigCache;

    @Mock
    private StoreEventPublisher eventPublisher;

    private Instant currentInstant;
    private Clock mutableClock;
    private ReservationService service;

    @BeforeEach
    void setUp() {
        // 2026-12-21 09:00:00 +07:00
        currentInstant = LocalDateTime.of(2026, 12, 21, 9, 0)
                .atZone(TimeUtil.VN_ZONE).toInstant();
        mutableClock = new Clock() {
            @Override
            public ZoneId getZone() {
                return TimeUtil.VN_ZONE;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return Clock.fixed(currentInstant, zone);
            }

            @Override
            public Instant instant() {
                return currentInstant;
            }
        };
        service = new ReservationService(
                reservationRepository, tableRepository, branchRepository,
                branchConfigCache, eventPublisher, mutableClock, 3);
    }

    @Test
    void adjacentTimeWindowsDoNotOverlapAndBookingSucceeds() {
        // Branch has 1 table with 4 seats
        DiningTable table = table(1L, 1L, "Bàn 1", 4, "EMPTY");
        when(branchRepository.existsById(1L)).thenReturn(true);
        when(tableRepository.findByBranchIdOrderByIdAsc(1L)).thenReturn(List.of(table));

        // Existing reservation: 10:00 -> 11:30 for 4 guests (full capacity)
        OffsetDateTime existingStart = OffsetDateTime.of(2026, 12, 21, 10, 0, 0, 0, ZoneOffset.ofHours(7));
        Reservation existing = reservation(10L, 1L, 1L, 4, existingStart.toInstant(), 90, "CONFIRMED");
        when(reservationRepository.findByBranchIdAndStatusIn(eq(1L), anyCollection()))
                .thenReturn(List.of(existing));
        when(reservationRepository.save(any(Reservation.class))).thenAnswer(inv -> {
            Reservation r = inv.getArgument(0);
            r.setId(11L);
            return r;
        });

        // New reservation starts right at 11:30 -> 13:00 (adjacent, NOT overlapping)
        OffsetDateTime adjacentStart = OffsetDateTime.of(2026, 12, 21, 11, 30, 0, 0, ZoneOffset.ofHours(7));
        assertThat(ReservationService.windowsOverlap(
                existingStart.toInstant(), existingStart.plusMinutes(90).toInstant(),
                adjacentStart.toInstant(), adjacentStart.plusMinutes(90).toInstant()
        )).isFalse();

        AuthContext customer = new AuthContext(100L, "CUSTOMER", Set.of(), 1L, null, null);
        ReservationDto created = service.create(
                new ReservationCreateRequest(1L, "Minh", "0901234567", 4, adjacentStart, 90, "Gần cửa sổ"),
                customer
        );

        assertThat(created.id()).isEqualTo(11L);
        assertThat(created.status()).isEqualTo("PENDING");
        assertThat(created.tableId()).isEqualTo(1L);
    }

    @Test
    void overlappingReservationExceedingSeatsThrows409ReservationUnavailable() {
        DiningTable table = table(1L, 1L, "Bàn 1", 4, "EMPTY");
        when(branchRepository.existsById(1L)).thenReturn(true);
        when(tableRepository.findByBranchIdOrderByIdAsc(1L)).thenReturn(List.of(table));

        // Existing reservation: 10:00 -> 11:30 for 3 guests
        OffsetDateTime existingStart = OffsetDateTime.of(2026, 12, 21, 10, 0, 0, 0, ZoneOffset.ofHours(7));
        Reservation existing = reservation(10L, 1L, 1L, 3, existingStart.toInstant(), 90, "CONFIRMED");
        when(reservationRepository.findByBranchIdAndStatusIn(eq(1L), anyCollection()))
                .thenReturn(List.of(existing));

        // New reservation: 11:00 -> 12:30 for 2 guests (3 + 2 = 5 > 4 seats)
        OffsetDateTime overlapStart = OffsetDateTime.of(2026, 12, 21, 11, 0, 0, 0, ZoneOffset.ofHours(7));
        AuthContext customer = new AuthContext(101L, "CUSTOMER", Set.of(), 1L, null, null);

        assertThatThrownBy(() -> service.create(
                new ReservationCreateRequest(1L, "Lan", "0909998888", 2, overlapStart, 90, null),
                customer))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(409);
                    assertThat(apiEx.getCode()).isEqualTo(ErrorCode.RESERVATION_UNAVAILABLE);
                });

        verify(reservationRepository, never()).save(any());
    }

    @Test
    void scheduledJobMarksTableReserved30MinBeforeAndReleasesEmptyOnNoShow() {
        OffsetDateTime startAt = OffsetDateTime.of(2026, 12, 21, 10, 0, 0, 0, ZoneOffset.ofHours(7));
        DiningTable table = table(5L, 1L, "Bàn 5", 4, "EMPTY");
        Reservation res = reservation(20L, 1L, 5L, 4, startAt.toInstant(), 90, "CONFIRMED");

        when(tableRepository.findById(5L)).thenReturn(Optional.of(table));
        when(tableRepository.save(any(DiningTable.class))).thenAnswer(inv -> inv.getArgument(0));
        when(reservationRepository.save(any(Reservation.class))).thenAnswer(inv -> inv.getArgument(0));

        // 1) Advance clock to 09:30 (exactly 30 minutes before 10:00)
        currentInstant = OffsetDateTime.of(2026, 12, 21, 9, 30, 0, 0, ZoneOffset.ofHours(7)).toInstant();
        when(reservationRepository.findByStatusInAndStartAtLessThanEqual(anyCollection(), any()))
                .thenReturn(List.of());
        when(reservationRepository.findByStatusInAndStartAtBetween(anyCollection(), any(), any()))
                .thenReturn(List.of(res));

        service.processScheduledTransitions();

        assertThat(table.getStatus()).isEqualTo("RESERVED");
        ArgumentCaptor<DiningTableDto> eventCaptor = ArgumentCaptor.forClass(DiningTableDto.class);
        verify(eventPublisher, times(1)).publishTableStatusChanged(eventCaptor.capture());
        assertThat(eventCaptor.getValue().id()).isEqualTo(5L);
        assertThat(eventCaptor.getValue().status()).isEqualTo("RESERVED");

        // 2) Advance clock to 10:15 (15 minutes past startAt -> no-show)
        currentInstant = OffsetDateTime.of(2026, 12, 21, 10, 15, 0, 0, ZoneOffset.ofHours(7)).toInstant();
        when(reservationRepository.findByStatusInAndStartAtLessThanEqual(anyCollection(), any()))
                .thenReturn(List.of(res));
        when(reservationRepository.findByStatusInAndStartAtBetween(anyCollection(), any(), any()))
                .thenReturn(List.of());

        service.processScheduledTransitions();

        assertThat(res.getStatus()).isEqualTo("NO_SHOW");
        assertThat(table.getStatus()).isEqualTo("EMPTY");
        verify(eventPublisher, times(2)).publishTableStatusChanged(eventCaptor.capture());
        assertThat(eventCaptor.getValue().status()).isEqualTo("EMPTY");
    }

    @Test
    void tierBelow3Returns503FeatureUnavailableAndSkipsScheduledJob() {
        ReservationService tier2Service = new ReservationService(
                reservationRepository, tableRepository, branchRepository,
                branchConfigCache, eventPublisher, mutableClock, 2);

        assertThatThrownBy(() -> tier2Service.getAvailability(1L, "2026-12-21", 2))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(503);
                    assertThat(apiEx.getCode()).isEqualTo(ErrorCode.FEATURE_UNAVAILABLE);
                });

        tier2Service.processScheduledTransitions();
        verifyNoInteractions(reservationRepository, tableRepository, eventPublisher);
    }

    private static DiningTable table(Long id, Long branchId, String name, int seats, String status) {
        DiningTable t = new DiningTable();
        t.setId(id);
        t.setBranchId(branchId);
        t.setName(name);
        t.setZone("Tầng 1");
        t.setSeats(seats);
        t.setStatus(status);
        t.setQrToken("qr-" + id);
        return t;
    }

    private static Reservation reservation(Long id, Long branchId, Long tableId, int partySize,
                                           Instant startAt, int durationMinutes, String status) {
        Reservation r = new Reservation();
        r.setId(id);
        r.setCode("RS-261221-" + id);
        r.setBranchId(branchId);
        r.setTableId(tableId);
        r.setCustomerId(100L);
        r.setCustomerName("Khách");
        r.setPhone("0900000000");
        r.setPartySize(partySize);
        r.setStartAt(startAt);
        r.setDurationMinutes(durationMinutes);
        r.setStatus(status);
        r.setCreatedAt(startAt.minusSeconds(3600));
        return r;
    }
}
