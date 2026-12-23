package com.example.cafe.store.service;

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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;

@Service
public class ReservationService {
    private static final Logger log = LoggerFactory.getLogger(ReservationService.class);

    public static final int DEFAULT_DURATION_MINUTES = 90;
    public static final int SLOT_STEP_MINUTES = 30;
    public static final int RESERVE_BEFORE_MINUTES = 30;
    public static final int NO_SHOW_GRACE_MINUTES = 15;

    private static final Set<String> ACTIVE_STATUSES = Set.of("PENDING", "CONFIRMED", "SEATED");
    private static final Set<String> SCHEDULE_RESERVE_STATUSES = Set.of("PENDING", "CONFIRMED");
    private static final DateTimeFormatter CODE_DATE_FMT = DateTimeFormatter.ofPattern("yyMMdd");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ReservationRepository reservationRepository;
    private final DiningTableRepository tableRepository;
    private final BranchRepository branchRepository;
    private final BranchConfigCache branchConfigCache;
    private final StoreEventPublisher eventPublisher;
    private final Clock clock;
    private final int appTier;

    public ReservationService(ReservationRepository reservationRepository,
                              DiningTableRepository tableRepository,
                              BranchRepository branchRepository,
                              BranchConfigCache branchConfigCache,
                              StoreEventPublisher eventPublisher,
                              Clock clock,
                              @Value("${app.tier:1}") int appTier) {
        this.reservationRepository = reservationRepository;
        this.tableRepository = tableRepository;
        this.branchRepository = branchRepository;
        this.branchConfigCache = branchConfigCache;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.appTier = appTier;
    }

    /**
     * Hai cửa sổ thời gian [startA, endA) và [startB, endB) chồng nhau khi và chỉ khi
     * startA < endB && startB < endA. Cửa sổ liền kề (endA == startB) KHÔNG chồng nhau.
     */
    public static boolean windowsOverlap(Instant startA, Instant endA, Instant startB, Instant endB) {
        return startA.isBefore(endB) && startB.isBefore(endA);
    }

    @Transactional(readOnly = true)
    public List<ReservationSlot> getAvailability(long branchId, String dateStr, int partySize) {
        requireTier3();
        if (partySize < 1) {
            throw ApiException.validation("Số khách phải lớn hơn 0");
        }
        CachedBranchConfig cfg = branchConfigCache.getBranchConfig(branchId);
        ZonedDateTime nowVn = ZonedDateTime.now(clock.withZone(TimeUtil.VN_ZONE));
        LocalDate requestedDate;
        if (dateStr == null || dateStr.isBlank()) {
            requestedDate = nowVn.toLocalDate();
        } else {
            try {
                requestedDate = LocalDate.parse(dateStr.trim());
            } catch (DateTimeParseException e) {
                throw ApiException.validation("Định dạng ngày phải là YYYY-MM-DD");
            }
        }
        if (requestedDate.isBefore(nowVn.toLocalDate())) {
            return List.of();
        }

        int weekday = requestedDate.getDayOfWeek().getValue();
        OpeningHours oh = cfg.openingHours().stream()
                .filter(h -> h.weekday() == weekday)
                .findFirst()
                .orElse(null);
        if (oh == null || oh.closed()) {
            return List.of();
        }

        List<DiningTable> tables = activeTables(branchId);
        int totalSeats = tables.stream().mapToInt(DiningTable::getSeats).sum();
        List<Reservation> activeReservations = reservationRepository.findByBranchIdAndStatusIn(branchId, ACTIVE_STATUSES);

        LocalTime openTime = LocalTime.parse(oh.open());
        LocalTime closeTime = LocalTime.parse(oh.close());
        OffsetDateTime openDt = requestedDate.atTime(openTime).atZone(TimeUtil.VN_ZONE).toOffsetDateTime();
        OffsetDateTime closeDt = requestedDate.atTime(closeTime).atZone(TimeUtil.VN_ZONE).toOffsetDateTime();
        Instant now = clock.instant();

        List<ReservationSlot> slots = new ArrayList<>();
        OffsetDateTime cursor = openDt;
        while (!cursor.plusMinutes(DEFAULT_DURATION_MINUTES).isAfter(closeDt)) {
            Instant slotStart = cursor.toInstant();
            Instant slotEnd = cursor.plusMinutes(DEFAULT_DURATION_MINUTES).toInstant();
            if (!slotStart.isBefore(now)) {
                List<Reservation> overlapping = overlappingReservations(activeReservations, slotStart, slotEnd);
                int usedSeats = overlapping.stream().mapToInt(Reservation::getPartySize).sum();
                boolean available = totalSeats > 0 && (usedSeats + partySize <= totalSeats);
                int tablesLeft = 0;
                if (available) {
                    Set<Long> busyTableIds = new HashSet<>();
                    for (Reservation r : overlapping) {
                        if (r.getTableId() != null) {
                            busyTableIds.add(r.getTableId());
                        }
                    }
                    int freeTables = (int) tables.stream()
                            .filter(t -> !busyTableIds.contains(t.getId()))
                            .count();
                    tablesLeft = Math.max(1, freeTables);
                }
                slots.add(new ReservationSlot(cursor, available, tablesLeft));
            }
            cursor = cursor.plusMinutes(SLOT_STEP_MINUTES);
        }
        return slots;
    }

    @Transactional
    public ReservationDto create(ReservationCreateRequest req, AuthContext user) {
        requireTier3();
        user.requireAnyRole("CUSTOMER");
        long branchId = req.branchId() != null ? req.branchId() : user.branchId();
        if (!branchRepository.existsById(branchId)) {
            throw ApiException.notFound("Không tìm thấy chi nhánh");
        }

        int durationMinutes = (req.durationMinutes() == null || req.durationMinutes() <= 0)
                ? DEFAULT_DURATION_MINUTES
                : req.durationMinutes();
        Instant startAt = req.startAt().toInstant();
        Instant endAt = startAt.plus(Duration.ofMinutes(durationMinutes));

        List<DiningTable> tables = activeTables(branchId);
        int totalSeats = tables.stream().mapToInt(DiningTable::getSeats).sum();
        List<Reservation> activeReservations = reservationRepository.findByBranchIdAndStatusIn(branchId, ACTIVE_STATUSES);
        List<Reservation> overlapping = overlappingReservations(activeReservations, startAt, endAt);
        int usedSeats = overlapping.stream().mapToInt(Reservation::getPartySize).sum();

        if (totalSeats <= 0 || usedSeats + req.partySize() > totalSeats) {
            throw new ApiException(ErrorCode.RESERVATION_UNAVAILABLE, "Không còn đủ chỗ trống cho khung giờ này");
        }

        Set<Long> busyTableIds = new HashSet<>();
        for (Reservation r : overlapping) {
            if (r.getTableId() != null) {
                busyTableIds.add(r.getTableId());
            }
        }
        Long assignedTableId = tables.stream()
                .filter(t -> !busyTableIds.contains(t.getId()))
                .filter(t -> t.getSeats() >= req.partySize())
                .min(Comparator.comparingInt(DiningTable::getSeats).thenComparingLong(DiningTable::getId))
                .map(DiningTable::getId)
                .orElse(null);

        Reservation r = new Reservation();
        r.setCode(generateCode());
        r.setBranchId(branchId);
        r.setTableId(assignedTableId);
        r.setCustomerId(user.userId());
        r.setCustomerName(req.customerName().trim());
        r.setPhone(req.phone().trim());
        r.setPartySize(req.partySize());
        r.setStartAt(startAt);
        r.setDurationMinutes(durationMinutes);
        r.setStatus("PENDING");
        r.setNote(req.note() == null ? null : req.note().trim());
        r.setCreatedAt(clock.instant());

        return toDto(reservationRepository.save(r));
    }

    @Transactional(readOnly = true)
    public List<ReservationDto> listMine(AuthContext user) {
        requireTier3();
        user.requireAnyRole("CUSTOMER");
        return reservationRepository.findByCustomerIdOrderByStartAtDesc(user.userId()).stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public void cancelByCustomer(Long id, AuthContext user) {
        requireTier3();
        user.requireAuthenticated();
        Reservation r = reservationRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy lịch đặt bàn"));
        if (!Objects.equals(r.getCustomerId(), user.userId())) {
            throw ApiException.forbidden("Bạn không có quyền huỷ lịch hẹn của người khác");
        }
        if ("CANCELLED".equals(r.getStatus())) {
            return;
        }
        if (!"PENDING".equals(r.getStatus()) && !"CONFIRMED".equals(r.getStatus())) {
            throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION,
                    "Không thể huỷ lịch hẹn ở trạng thái " + r.getStatus());
        }
        r.setStatus("CANCELLED");
        reservationRepository.save(r);
        releaseReservedTableIfNeeded(r);
    }

    @Transactional(readOnly = true)
    public List<ReservationDto> listForStaff(long branchId, String dateStr, String status) {
        requireTier3();
        List<Reservation> list;
        if (dateStr != null && !dateStr.isBlank()) {
            LocalDate date;
            try {
                date = LocalDate.parse(dateStr.trim());
            } catch (DateTimeParseException e) {
                throw ApiException.validation("Định dạng ngày phải là YYYY-MM-DD");
            }
            Instant from = date.atStartOfDay(TimeUtil.VN_ZONE).toInstant();
            Instant to = date.plusDays(1).atStartOfDay(TimeUtil.VN_ZONE).toInstant().minusMillis(1);
            list = reservationRepository.findByBranchIdAndStartAtBetweenOrderByStartAtAsc(branchId, from, to);
        } else {
            list = reservationRepository.findByBranchIdOrderByStartAtDesc(branchId);
        }
        String statusFilter = (status == null || status.isBlank()) ? null : status.trim().toUpperCase(Locale.ROOT);
        return list.stream()
                .filter(r -> statusFilter == null || statusFilter.equals(r.getStatus()))
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public ReservationDto confirm(Long id, Long tableId) {
        requireTier3();
        Reservation r = reservationRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy lịch đặt bàn"));
        if (!"PENDING".equals(r.getStatus())) {
            throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION,
                    "Chỉ có thể xác nhận lịch hẹn ở trạng thái PENDING");
        }
        if (tableId != null) {
            DiningTable table = tableRepository.findById(tableId)
                    .orElseThrow(() -> ApiException.notFound("Không tìm thấy bàn"));
            r.setTableId(table.getId());
        }
        r.setStatus("CONFIRMED");
        return toDto(reservationRepository.save(r));
    }

    @Transactional
    public ReservationDto seat(Long id, Long tableId) {
        requireTier3();
        Reservation r = reservationRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy lịch đặt bàn"));
        if (!"PENDING".equals(r.getStatus()) && !"CONFIRMED".equals(r.getStatus())) {
            throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION,
                    "Không thể nhận bàn cho lịch hẹn ở trạng thái " + r.getStatus());
        }
        if (tableId != null) {
            r.setTableId(tableId);
        }
        r.setStatus("SEATED");
        Reservation saved = reservationRepository.save(r);

        if (saved.getTableId() != null) {
            tableRepository.findById(saved.getTableId()).ifPresent(table -> {
                if (!"OCCUPIED".equals(table.getStatus())) {
                    table.setStatus("OCCUPIED");
                    if (table.getOpenedAt() == null) {
                        table.setOpenedAt(clock.instant());
                    }
                    DiningTable updated = tableRepository.save(table);
                    eventPublisher.publishTableStatusChanged(toSimpleTableDto(updated));
                }
            });
        }
        return toDto(saved);
    }

    @Transactional
    public ReservationDto cancelByStaff(Long id) {
        requireTier3();
        Reservation r = reservationRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy lịch đặt bàn"));
        if (!"PENDING".equals(r.getStatus()) && !"CONFIRMED".equals(r.getStatus())) {
            throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION,
                    "Không thể huỷ lịch hẹn ở trạng thái " + r.getStatus());
        }
        r.setStatus("CANCELLED");
        Reservation saved = reservationRepository.save(r);
        releaseReservedTableIfNeeded(saved);
        return toDto(saved);
    }

    @Transactional
    public ReservationDto markNoShow(Long id) {
        requireTier3();
        Reservation r = reservationRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy lịch đặt bàn"));
        if (!"PENDING".equals(r.getStatus()) && !"CONFIRMED".equals(r.getStatus())) {
            throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION,
                    "Không thể đánh dấu vắng mặt cho lịch hẹn ở trạng thái " + r.getStatus());
        }
        r.setStatus("NO_SHOW");
        Reservation saved = reservationRepository.save(r);
        releaseReservedTableIfNeeded(saved);
        return toDto(saved);
    }

    /**
     * Tác vụ định kỳ mỗi phút (chỉ chạy khi app.tier >= 3):
     * 1) Chuyển bàn sang RESERVED từ 30 phút trước giờ hẹn và phát table.events.
     * 2) Chuyển lịch quá giờ no-show sang NO_SHOW, trả bàn RESERVED về EMPTY và phát table.events.
     */
    @Scheduled(fixedDelay = 60000)
    @Transactional
    public void processScheduledTransitions() {
        if (appTier < 3) {
            return;
        }
        Instant now = clock.instant();

        // 1. Quá giờ no-show -> NO_SHOW & trả bàn RESERVED về EMPTY
        Instant noShowCutoff = now.minus(Duration.ofMinutes(NO_SHOW_GRACE_MINUTES));
        List<Reservation> overdue = reservationRepository.findByStatusInAndStartAtLessThanEqual(
                SCHEDULE_RESERVE_STATUSES, noShowCutoff);
        for (Reservation r : overdue) {
            r.setStatus("NO_SHOW");
            reservationRepository.save(r);
            releaseReservedTableIfNeeded(r);
            log.info("Reservation {} marked NO_SHOW at {}", r.getCode(), now);
        }

        // 2. Trong vòng 30 phút trước giờ hẹn -> đặt bàn RESERVED
        Instant reserveHorizon = now.plus(Duration.ofMinutes(RESERVE_BEFORE_MINUTES));
        List<Reservation> upcoming = reservationRepository.findByStatusInAndStartAtBetween(
                SCHEDULE_RESERVE_STATUSES, noShowCutoff.plusMillis(1), reserveHorizon);
        for (Reservation r : upcoming) {
            if (r.getTableId() == null) {
                continue;
            }
            tableRepository.findById(r.getTableId()).ifPresent(table -> {
                if ("EMPTY".equals(table.getStatus())) {
                    table.setStatus("RESERVED");
                    DiningTable updated = tableRepository.save(table);
                    eventPublisher.publishTableStatusChanged(toSimpleTableDto(updated));
                    log.info("Table {} marked RESERVED for reservation {}", updated.getId(), r.getCode());
                }
            });
        }
    }

    private void releaseReservedTableIfNeeded(Reservation r) {
        if (r.getTableId() == null) {
            return;
        }
        tableRepository.findById(r.getTableId()).ifPresent(table -> {
            if ("RESERVED".equals(table.getStatus())) {
                table.setStatus("EMPTY");
                DiningTable updated = tableRepository.save(table);
                eventPublisher.publishTableStatusChanged(toSimpleTableDto(updated));
            }
        });
    }

    private List<DiningTable> activeTables(long branchId) {
        return tableRepository.findByBranchIdOrderByIdAsc(branchId).stream()
                .filter(t -> t.getMergedIntoId() == null)
                .toList();
    }

    private List<Reservation> overlappingReservations(List<Reservation> activeReservations,
                                                      Instant startAt,
                                                      Instant endAt) {
        List<Reservation> result = new ArrayList<>();
        for (Reservation r : activeReservations) {
            Instant rStart = r.getStartAt();
            Instant rEnd = rStart.plus(Duration.ofMinutes(Math.max(1, r.getDurationMinutes())));
            if (windowsOverlap(startAt, endAt, rStart, rEnd)) {
                result.add(r);
            }
        }
        return result;
    }

    private String generateCode() {
        String datePart = ZonedDateTime.now(clock.withZone(TimeUtil.VN_ZONE)).format(CODE_DATE_FMT);
        int rand = 1000 + RANDOM.nextInt(9000);
        return "RS-" + datePart + "-" + rand;
    }

    private void requireTier3() {
        if (appTier < 3) {
            throw ApiException.featureUnavailable("Tính năng đặt bàn chỉ khả dụng ở Tầng 3");
        }
    }

    private ReservationDto toDto(Reservation r) {
        return new ReservationDto(
                r.getId(),
                r.getCode(),
                r.getBranchId(),
                r.getTableId(),
                r.getCustomerName(),
                r.getPhone(),
                r.getPartySize(),
                TimeUtil.toVn(r.getStartAt()),
                r.getDurationMinutes(),
                r.getStatus(),
                r.getNote(),
                TimeUtil.toVn(r.getCreatedAt())
        );
    }

    private DiningTableDto toSimpleTableDto(DiningTable t) {
        return new DiningTableDto(
                t.getId(),
                t.getName(),
                t.getZone(),
                t.getSeats(),
                t.getStatus(),
                t.getX(),
                t.getY(),
                t.getMergedIntoId(),
                List.of(),
                t.getSessionId(),
                List.of(),
                t.getAmountDue(),
                TimeUtil.toVn(t.getOpenedAt())
        );
    }
}
