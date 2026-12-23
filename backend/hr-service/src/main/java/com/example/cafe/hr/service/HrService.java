package com.example.cafe.hr.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.hr.domain.PayrollCalculator;
import com.example.cafe.hr.dto.HrDtos.*;
import com.example.cafe.hr.entity.AttendanceEntity;
import com.example.cafe.hr.entity.PayrollLineEntity;
import com.example.cafe.hr.entity.ScheduleSlotEntity;
import com.example.cafe.hr.entity.StaffProfileEntity;
import com.example.cafe.hr.entity.SwapRequestEntity;
import com.example.cafe.hr.repository.AttendanceRepository;
import com.example.cafe.hr.repository.PayrollLineRepository;
import com.example.cafe.hr.repository.ScheduleSlotRepository;
import com.example.cafe.hr.repository.StaffProfileRepository;
import com.example.cafe.hr.repository.SwapRequestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class HrService {

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");
    private static final Duration LATE_GRACE_PERIOD = Duration.ofMinutes(10);

    private final StaffProfileRepository staffRepo;
    private final ScheduleSlotRepository slotRepo;
    private final SwapRequestRepository swapRepo;
    private final AttendanceRepository attendanceRepo;
    private final PayrollLineRepository payrollRepo;
    private final OutboxPublisher outboxPublisher;
    private final Clock clock;

    public HrService(StaffProfileRepository staffRepo,
                     ScheduleSlotRepository slotRepo,
                     SwapRequestRepository swapRepo,
                     AttendanceRepository attendanceRepo,
                     PayrollLineRepository payrollRepo,
                     OutboxPublisher outboxPublisher,
                     Clock clock) {
        this.staffRepo = staffRepo;
        this.slotRepo = slotRepo;
        this.swapRepo = swapRepo;
        this.attendanceRepo = attendanceRepo;
        this.payrollRepo = payrollRepo;
        this.outboxPublisher = outboxPublisher;
        this.clock = clock;
    }

    // ---- Staff Profiles ----

    @Transactional(readOnly = true)
    public List<StaffProfileDto> listStaff() {
        return staffRepo.findAllByOrderByUserIdAsc().stream()
                .map(this::toStaffDto)
                .toList();
    }

    @Transactional
    public StaffProfileDto updateStaff(long userId, UpdateStaffProfileRequest req) {
        StaffProfileEntity entity = staffRepo.findById(userId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy hồ sơ nhân viên #" + userId));
        if (req.hourlyRate() != null) {
            entity.setHourlyRate(req.hourlyRate());
        }
        if (req.active() != null) {
            entity.setActive(req.active());
        }
        if (req.phone() != null) {
            entity.setPhone(req.phone());
        }
        if (req.fullName() != null && !req.fullName().isBlank()) {
            entity.setFullName(req.fullName().trim());
        }
        if (req.role() != null && !req.role().isBlank()) {
            entity.setRole(req.role().trim());
        }
        entity.setUpdatedAt(clock.instant());
        return toStaffDto(staffRepo.save(entity));
    }

    // ---- Schedule ----

    @Transactional(readOnly = true)
    public List<ScheduleSlotDto> listSchedule(AuthContext ctx, LocalDate from, LocalDate to, Long userId) {
        Long effectiveUserId;
        if (ctx.hasPerm("SCHEDULE_MANAGE")) {
            effectiveUserId = userId;
        } else {
            if (userId != null && !userId.equals(ctx.userId())) {
                throw ApiException.forbidden("Bạn chỉ được xem lịch làm của chính mình");
            }
            effectiveUserId = ctx.userId();
        }
        LocalDate fromDate = from != null ? from : TimeUtil.todayVn(clock);
        LocalDate toDate = to != null ? to : fromDate.plusDays(6);
        List<ScheduleSlotEntity> slots = slotRepo.findSchedule(effectiveUserId, fromDate, toDate);
        Map<Long, String> names = loadStaffNames();
        return slots.stream().map(s -> toSlotDto(s, names)).toList();
    }

    @Transactional
    public ScheduleSlotDto createScheduleSlot(CreateScheduleSlotRequest req) {
        LocalTime start = parseTime(req.start(), "start");
        LocalTime end = parseTime(req.end(), "end");
        if (!start.isBefore(end)) {
            throw ApiException.validation("Giờ bắt đầu phải trước giờ kết thúc");
        }
        List<ScheduleSlotEntity> overlapping = slotRepo.findOverlapping(
                req.userId(), req.date(), start, end, null);
        if (!overlapping.isEmpty()) {
            throw new ApiException(ErrorCode.CONFLICT, "Nhân viên đã có ca làm trùng giờ");
        }

        Optional<StaffProfileEntity> staffOpt = staffRepo.findById(req.userId());
        String position = (req.position() != null && !req.position().isBlank())
                ? req.position().trim()
                : staffOpt.map(StaffProfileEntity::getRole).orElse("BARISTA");

        Instant now = clock.instant();
        ScheduleSlotEntity slot = new ScheduleSlotEntity();
        slot.setUserId(req.userId());
        slot.setWorkDate(req.date());
        slot.setStartTime(start);
        slot.setEndTime(end);
        slot.setPosition(position);
        slot.setStatus(ScheduleSlotEntity.STATUS_SCHEDULED);
        slot.setCreatedAt(now);
        slot.setUpdatedAt(now);
        ScheduleSlotEntity saved = slotRepo.save(slot);
        return toSlotDto(saved, staffOpt.map(StaffProfileEntity::getFullName).orElse("Staff #" + saved.getUserId()));
    }

    @Transactional
    public ScheduleSlotDto updateScheduleSlot(long id, UpdateScheduleSlotRequest req) {
        ScheduleSlotEntity slot = slotRepo.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ca làm #" + id));

        Long userId = req.userId() != null ? req.userId() : slot.getUserId();
        LocalDate workDate = req.date() != null ? req.date() : slot.getWorkDate();
        LocalTime start = req.start() != null ? parseTime(req.start(), "start") : slot.getStartTime();
        LocalTime end = req.end() != null ? parseTime(req.end(), "end") : slot.getEndTime();
        String position = (req.position() != null && !req.position().isBlank())
                ? req.position().trim() : slot.getPosition();
        String status = (req.status() != null && !req.status().isBlank())
                ? req.status().trim().toUpperCase() : slot.getStatus();

        if (!start.isBefore(end)) {
            throw ApiException.validation("Giờ bắt đầu phải trước giờ kết thúc");
        }
        if (!ScheduleSlotEntity.STATUS_SCHEDULED.equals(status)
                && !ScheduleSlotEntity.STATUS_CANCELLED.equals(status)) {
            throw ApiException.validation("Trạng thái ca không hợp lệ: " + status);
        }
        if (ScheduleSlotEntity.STATUS_SCHEDULED.equals(status)) {
            List<ScheduleSlotEntity> overlapping = slotRepo.findOverlapping(
                    userId, workDate, start, end, slot.getId());
            if (!overlapping.isEmpty()) {
                throw new ApiException(ErrorCode.CONFLICT, "Nhân viên đã có ca làm trùng giờ");
            }
        }

        slot.setUserId(userId);
        slot.setWorkDate(workDate);
        slot.setStartTime(start);
        slot.setEndTime(end);
        slot.setPosition(position);
        slot.setStatus(status);
        slot.setUpdatedAt(clock.instant());
        ScheduleSlotEntity saved = slotRepo.save(slot);
        return toSlotDto(saved, resolveStaffName(saved.getUserId()));
    }

    @Transactional
    public void deleteScheduleSlot(long id) {
        ScheduleSlotEntity slot = slotRepo.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ca làm #" + id));
        ensureSlotNotStarted(slot, "Không thể xoá ca đã bắt đầu");
        swapRepo.deleteBySlotId(slot.getId());
        slotRepo.delete(slot);
    }

    // ---- Swap Requests ----

    @Transactional(readOnly = true)
    public List<SwapRequestDto> listSwapRequests(AuthContext ctx) {
        List<SwapRequestEntity> list = ctx.hasPerm("SCHEDULE_MANAGE")
                ? swapRepo.findAllByOrderByIdDesc()
                : swapRepo.findVisibleForUser(ctx.userId());
        Map<Long, String> names = loadStaffNames();
        Map<Long, ScheduleSlotEntity> slotCache = new HashMap<>();
        return list.stream().map(req -> {
            ScheduleSlotEntity slot = slotCache.computeIfAbsent(
                    req.getSlotId(), sid -> slotRepo.findById(sid).orElse(null));
            return toSwapDto(req, slot, names);
        }).toList();
    }

    @Transactional
    public SwapRequestDto createSwapRequest(AuthContext ctx, CreateSwapRequest req) {
        ScheduleSlotEntity slot = slotRepo.findById(req.slotId())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ca làm #" + req.slotId()));
        if (!ScheduleSlotEntity.STATUS_SCHEDULED.equals(slot.getStatus())) {
            throw new ApiException(ErrorCode.CONFLICT, "Ca làm không ở trạng thái SCHEDULED");
        }
        if (!ctx.hasPerm("SCHEDULE_MANAGE") && !slot.getUserId().equals(ctx.userId())) {
            throw ApiException.forbidden("Chỉ chủ ca làm mới được gửi yêu cầu đổi ca");
        }
        ensureSlotNotStarted(slot, "Không thể đổi ca đã bắt đầu");
        if (req.toUserId() != null && req.toUserId().equals(slot.getUserId())) {
            throw new ApiException(ErrorCode.CONFLICT, "Không thể đổi ca cho chính mình");
        }

        Instant now = clock.instant();
        SwapRequestEntity swap = new SwapRequestEntity();
        swap.setSlotId(slot.getId());
        swap.setFromUserId(slot.getUserId());
        swap.setToUserId(req.toUserId());
        swap.setReason(req.reason().trim());
        swap.setStatus(SwapRequestEntity.STATUS_PENDING);
        swap.setCreatedAt(now);
        swap.setUpdatedAt(now);
        SwapRequestEntity saved = swapRepo.save(swap);

        enqueueSwapEvent(EventPayloads.SWAP_REQUESTED, saved);
        return toSwapDto(saved, slot, loadStaffNames());
    }

    @Transactional
    public SwapRequestDto respondSwapRequest(AuthContext ctx, long id, RespondSwapRequest req) {
        SwapRequestEntity swap = swapRepo.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy yêu cầu đổi ca #" + id));
        ScheduleSlotEntity slot = slotRepo.findById(swap.getSlotId())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ca làm #" + swap.getSlotId()));
        ensureSlotNotStarted(slot, "Không thể đổi ca đã bắt đầu");

        boolean accept = Boolean.TRUE.equals(req.accept());
        if (swap.getFromUserId().equals(ctx.userId())) {
            if (accept) {
                throw new ApiException(ErrorCode.CONFLICT, "Người gửi yêu cầu không thể tự nhận ca của mình");
            }
            if (!SwapRequestEntity.STATUS_PENDING.equals(swap.getStatus())
                    && !SwapRequestEntity.STATUS_ACCEPTED.equals(swap.getStatus())) {
                throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION,
                        "Không thể huỷ yêu cầu đổi ca ở trạng thái " + swap.getStatus());
            }
            swap.setStatus(SwapRequestEntity.STATUS_CANCELLED);
        } else {
            if (!SwapRequestEntity.STATUS_PENDING.equals(swap.getStatus())) {
                throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION,
                        "Yêu cầu đổi ca không ở trạng thái PENDING");
            }
            if (swap.getToUserId() != null && !swap.getToUserId().equals(ctx.userId())) {
                throw ApiException.forbidden("Yêu cầu đổi ca này được gửi cho nhân viên khác");
            }
            if (accept) {
                swap.setToUserId(ctx.userId());
                swap.setStatus(SwapRequestEntity.STATUS_ACCEPTED);
            } else {
                swap.setStatus(SwapRequestEntity.STATUS_REJECTED);
            }
        }
        swap.setUpdatedAt(clock.instant());
        SwapRequestEntity saved = swapRepo.save(swap);
        return toSwapDto(saved, slot, loadStaffNames());
    }

    @Transactional
    public SwapRequestDto decideSwapRequest(AuthContext ctx, long id, DecideSwapRequest req) {
        SwapRequestEntity swap = swapRepo.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy yêu cầu đổi ca #" + id));
        ScheduleSlotEntity slot = slotRepo.findById(swap.getSlotId())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ca làm #" + swap.getSlotId()));

        if (!SwapRequestEntity.STATUS_ACCEPTED.equals(swap.getStatus())) {
            throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION,
                    "Chỉ duyệt được yêu cầu đổi ca ở trạng thái ACCEPTED");
        }
        ensureSlotNotStarted(slot, "Không thể duyệt đổi ca đã bắt đầu");

        Instant now = clock.instant();
        if (Boolean.TRUE.equals(req.approve())) {
            if (swap.getToUserId() == null) {
                throw new ApiException(ErrorCode.CONFLICT, "Chưa có nhân viên nhận ca");
            }
            List<ScheduleSlotEntity> overlapping = slotRepo.findOverlapping(
                    swap.getToUserId(), slot.getWorkDate(), slot.getStartTime(), slot.getEndTime(), slot.getId());
            if (!overlapping.isEmpty()) {
                throw new ApiException(ErrorCode.CONFLICT, "Nhân viên nhận ca đã có ca làm trùng giờ");
            }
            slot.setUserId(swap.getToUserId());
            slot.setUpdatedAt(now);
            slotRepo.save(slot);
            swap.setStatus(SwapRequestEntity.STATUS_APPROVED);
        } else {
            swap.setStatus(SwapRequestEntity.STATUS_REJECTED);
        }

        swap.setDecidedBy(ctx.userId());
        swap.setDecidedAt(now);
        swap.setUpdatedAt(now);
        SwapRequestEntity saved = swapRepo.save(swap);

        enqueueSwapEvent(EventPayloads.SWAP_DECIDED, saved);
        return toSwapDto(saved, slot, loadStaffNames());
    }

    // ---- Attendance ----

    @Transactional
    public AttendanceDto checkIn(AuthContext ctx) {
        Long userId = ctx.userId();
        if (attendanceRepo.findFirstByUserIdAndCheckOutIsNullOrderByCheckInDesc(userId).isPresent()) {
            throw new ApiException(ErrorCode.ALREADY_CHECKED_IN, "Bạn đã chấm công vào ca rồi");
        }

        Instant now = clock.instant();
        ZonedDateTime nowVn = now.atZone(TimeUtil.VN_ZONE);
        LocalDate todayVn = nowVn.toLocalDate();

        boolean late = isCheckInLate(userId, todayVn, nowVn);

        AttendanceEntity entity = new AttendanceEntity();
        entity.setUserId(userId);
        entity.setWorkDate(todayVn);
        entity.setCheckIn(now);
        entity.setCheckOut(null);
        entity.setWorkedMinutes(0);
        entity.setLate(late);
        return toAttendanceDto(attendanceRepo.save(entity));
    }

    @Transactional
    public AttendanceDto checkOut(AuthContext ctx) {
        Long userId = ctx.userId();
        AttendanceEntity entity = attendanceRepo.findFirstByUserIdAndCheckOutIsNullOrderByCheckInDesc(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_CHECKED_IN, "Bạn chưa chấm công vào ca"));

        Instant now = clock.instant();
        int workedMinutes = (int) Math.max(0L, Duration.between(entity.getCheckIn(), now).toMinutes());
        entity.setCheckOut(now);
        entity.setWorkedMinutes(workedMinutes);
        return toAttendanceDto(attendanceRepo.save(entity));
    }

    @Transactional(readOnly = true)
    public List<AttendanceDto> listAttendance(AuthContext ctx, Long userId, LocalDate from, LocalDate to) {
        Long effectiveUserId;
        if (ctx.hasPerm("HR_MANAGE") || ctx.hasPerm("SCHEDULE_MANAGE")) {
            effectiveUserId = userId;
        } else {
            if (userId != null && !userId.equals(ctx.userId())) {
                throw ApiException.forbidden("Bạn chỉ được xem chấm công của chính mình");
            }
            effectiveUserId = ctx.userId();
        }
        LocalDate today = TimeUtil.todayVn(clock);
        LocalDate fromDate = from != null ? from : today.withDayOfMonth(1);
        LocalDate toDate = to != null ? to : today;
        return attendanceRepo.findByFilters(effectiveUserId, fromDate, toDate).stream()
                .map(this::toAttendanceDto)
                .toList();
    }

    // ---- Payroll ----

    @Transactional
    public List<PayrollLineDto> getPayroll(String monthStr) {
        YearMonth ym = parseYearMonth(monthStr);
        String month = ym.toString();
        List<StaffProfileEntity> staffList = staffRepo.findAllByOrderByUserIdAsc();
        return staffList.stream()
                .map(staff -> toPayrollDto(computeOrKeepPayrollLine(staff, ym, month), staff.getFullName()))
                .toList();
    }

    @Transactional
    public List<PayrollLineDto> finalizePayroll(String monthStr) {
        YearMonth ym = parseYearMonth(monthStr);
        String month = ym.toString();
        Instant now = clock.instant();
        List<StaffProfileEntity> staffList = staffRepo.findAllByOrderByUserIdAsc();
        return staffList.stream()
                .map(staff -> {
                    PayrollLineEntity line = computeOrKeepPayrollLine(staff, ym, month);
                    if (!line.isFinalized()) {
                        line.setFinalized(true);
                        line.setFinalizedAt(now);
                        line.setUpdatedAt(now);
                        line = payrollRepo.save(line);
                    }
                    return toPayrollDto(line, staff.getFullName());
                })
                .toList();
    }

    @Transactional
    public PayrollLineDto getMyPayroll(AuthContext ctx, String monthStr) {
        YearMonth ym = parseYearMonth(monthStr);
        String month = ym.toString();
        Long userId = ctx.userId();
        StaffProfileEntity staff = staffRepo.findById(userId).orElse(null);
        long hourlyRate = staff != null ? staff.getHourlyRate() : 0L;
        String name = staff != null ? staff.getFullName() : "Staff #" + userId;

        PayrollLineEntity line = computeOrKeepPayrollLine(userId, hourlyRate, ym, month);
        return toPayrollDto(line, name);
    }

    // ---- Internal Helpers ----

    private PayrollLineEntity computeOrKeepPayrollLine(StaffProfileEntity staff, YearMonth ym, String month) {
        return computeOrKeepPayrollLine(staff.getUserId(), staff.getHourlyRate(), ym, month);
    }

    private PayrollLineEntity computeOrKeepPayrollLine(long userId, long hourlyRate, YearMonth ym, String month) {
        Optional<PayrollLineEntity> existingOpt = payrollRepo.findByUserIdAndMonth(userId, month);
        if (existingOpt.isPresent() && existingOpt.get().isFinalized()) {
            return existingOpt.get();
        }

        Instant monthStart = ym.atDay(1).atStartOfDay(TimeUtil.VN_ZONE).toInstant();
        Instant monthEnd = ym.plusMonths(1).atDay(1).atStartOfDay(TimeUtil.VN_ZONE).toInstant();
        List<PayrollCalculator.AttendanceInterval> intervals = attendanceRepo
                .findCompletedOverlappingRange(userId, monthStart, monthEnd)
                .stream()
                .map(a -> new PayrollCalculator.AttendanceInterval(a.getCheckIn(), a.getCheckOut()))
                .toList();

        PayrollCalculator.PayrollSnapshot snapshot = PayrollCalculator.calculate(ym, hourlyRate, intervals);

        PayrollLineEntity entity = existingOpt.orElseGet(() -> {
            PayrollLineEntity fresh = new PayrollLineEntity();
            fresh.setUserId(userId);
            fresh.setMonth(month);
            fresh.setFinalized(false);
            return fresh;
        });
        entity.setRegularMinutes(snapshot.regularMinutes());
        entity.setOvertimeMinutes(snapshot.overtimeMinutes());
        entity.setHourlyRate(snapshot.hourlyRate());
        entity.setGross(snapshot.gross());
        entity.setNet(snapshot.net());
        entity.setUpdatedAt(clock.instant());
        return payrollRepo.save(entity);
    }

    private boolean isCheckInLate(Long userId, LocalDate todayVn, ZonedDateTime nowVn) {
        List<ScheduleSlotEntity> slots = slotRepo.findByUserIdAndWorkDateAndStatusOrderByStartTimeAsc(
                userId, todayVn, ScheduleSlotEntity.STATUS_SCHEDULED);
        if (slots.isEmpty()) {
            return false;
        }
        LocalTime nowTime = nowVn.toLocalTime();
        ScheduleSlotEntity matched = slots.stream()
                .filter(s -> s.getEndTime().isAfter(nowTime))
                .findFirst()
                .orElse(slots.get(slots.size() - 1));

        Instant slotStart = ZonedDateTime.of(matched.getWorkDate(), matched.getStartTime(), TimeUtil.VN_ZONE)
                .toInstant();
        return Duration.between(slotStart, nowVn.toInstant()).compareTo(LATE_GRACE_PERIOD) > 0;
    }

    private void ensureSlotNotStarted(ScheduleSlotEntity slot, String message) {
        ZonedDateTime nowVn = clock.instant().atZone(TimeUtil.VN_ZONE);
        ZonedDateTime slotStart = ZonedDateTime.of(slot.getWorkDate(), slot.getStartTime(), TimeUtil.VN_ZONE);
        if (!nowVn.isBefore(slotStart)) {
            throw new ApiException(ErrorCode.CONFLICT, message);
        }
    }

    private void enqueueSwapEvent(String eventType, SwapRequestEntity swap) {
        EventPayloads.HrSwapEventPayload payload = new EventPayloads.HrSwapEventPayload(
                swap.getId(),
                swap.getSlotId(),
                swap.getFromUserId(),
                swap.getToUserId(),
                swap.getStatus(),
                swap.getReason()
        );
        outboxPublisher.enqueue(Topics.HR_EVENTS, String.valueOf(swap.getId()), eventType, payload);
    }

    private LocalTime parseTime(String value, String field) {
        try {
            return LocalTime.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw ApiException.validation("Định dạng giờ không hợp lệ cho " + field + ": " + value);
        }
    }

    private YearMonth parseYearMonth(String monthStr) {
        if (monthStr == null || monthStr.isBlank()) {
            return YearMonth.from(TimeUtil.todayVn(clock));
        }
        try {
            return YearMonth.parse(monthStr.trim());
        } catch (DateTimeParseException e) {
            throw ApiException.validation("Tháng không đúng định dạng YYYY-MM: " + monthStr);
        }
    }

    private Map<Long, String> loadStaffNames() {
        Map<Long, String> map = new HashMap<>();
        for (StaffProfileEntity s : staffRepo.findAll()) {
            map.put(s.getUserId(), s.getFullName());
        }
        return map;
    }

    private String resolveStaffName(Long userId) {
        return staffRepo.findById(userId)
                .map(StaffProfileEntity::getFullName)
                .orElse("Staff #" + userId);
    }

    private StaffProfileDto toStaffDto(StaffProfileEntity e) {
        return new StaffProfileDto(
                e.getUserId(), e.getFullName(), e.getRole(), e.getPhone(), e.getHourlyRate(), e.isActive());
    }

    private ScheduleSlotDto toSlotDto(ScheduleSlotEntity s, Map<Long, String> names) {
        return toSlotDto(s, names.getOrDefault(s.getUserId(), "Staff #" + s.getUserId()));
    }

    private ScheduleSlotDto toSlotDto(ScheduleSlotEntity s, String userName) {
        return new ScheduleSlotDto(
                s.getId(),
                s.getUserId(),
                userName,
                s.getWorkDate(),
                s.getStartTime().format(HH_MM),
                s.getEndTime().format(HH_MM),
                s.getPosition(),
                s.getStatus()
        );
    }

    private SwapRequestDto toSwapDto(SwapRequestEntity r, ScheduleSlotEntity slot, Map<Long, String> names) {
        ScheduleSlotDto slotDto = slot != null ? toSlotDto(slot, names) : null;
        return new SwapRequestDto(
                r.getId(), slotDto, r.getFromUserId(), r.getToUserId(), r.getReason(), r.getStatus());
    }

    private AttendanceDto toAttendanceDto(AttendanceEntity a) {
        return new AttendanceDto(
                a.getId(),
                a.getUserId(),
                a.getWorkDate(),
                TimeUtil.toVn(a.getCheckIn()),
                TimeUtil.toVn(a.getCheckOut()),
                a.getWorkedMinutes(),
                a.isLate()
        );
    }

    private PayrollLineDto toPayrollDto(PayrollLineEntity p, String name) {
        return new PayrollLineDto(
                p.getUserId(),
                name,
                p.getMonth(),
                p.getRegularMinutes(),
                p.getOvertimeMinutes(),
                p.getHourlyRate(),
                p.getGross(),
                p.getNet(),
                p.isFinalized()
        );
    }
}
