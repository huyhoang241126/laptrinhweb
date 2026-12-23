package com.example.cafe.hr;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.hr.client.UserClient;
import com.example.cafe.hr.dto.HrDtos.*;
import com.example.cafe.hr.entity.OutboxEventEntity;
import com.example.cafe.hr.entity.ScheduleSlotEntity;
import com.example.cafe.hr.entity.StaffProfileEntity;
import com.example.cafe.hr.repository.AttendanceRepository;
import com.example.cafe.hr.repository.OutboxEventRepository;
import com.example.cafe.hr.repository.PayrollLineRepository;
import com.example.cafe.hr.repository.ProcessedEventRepository;
import com.example.cafe.hr.repository.ScheduleSlotRepository;
import com.example.cafe.hr.repository.StaffProfileRepository;
import com.example.cafe.hr.repository.SwapRequestRepository;
import com.example.cafe.hr.service.HrService;
import com.example.cafe.hr.service.OutboxPublisher;
import com.example.cafe.hr.service.StaffSyncService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class HrServiceTest {

    @Autowired private StaffProfileRepository staffRepo;
    @Autowired private ScheduleSlotRepository slotRepo;
    @Autowired private SwapRequestRepository swapRepo;
    @Autowired private AttendanceRepository attendanceRepo;
    @Autowired private PayrollLineRepository payrollRepo;
    @Autowired private OutboxEventRepository outboxRepo;
    @Autowired private ProcessedEventRepository processedRepo;
    @Autowired private ObjectMapper objectMapper;

    @MockBean private UserClient userClient;
    @MockBean private KafkaTemplate<String, String> kafkaTemplate;

    private MutableClock mutableClock;
    private HrService hrService;
    private StaffSyncService staffSyncService;

    private static final AuthContext STAFF_1 = new AuthContext(101L, "BARISTA", Set.of("HR_SELF"), 1L, null, null);
    private static final AuthContext STAFF_2 = new AuthContext(102L, "BARISTA", Set.of("HR_SELF"), 1L, null, null);
    private static final AuthContext MANAGER = new AuthContext(1L, "MANAGER", Set.of("HR_MANAGE", "SCHEDULE_MANAGE", "HR_SELF"), 1L, null, null);

    @BeforeEach
    void setUp() {
        swapRepo.deleteAll();
        slotRepo.deleteAll();
        attendanceRepo.deleteAll();
        payrollRepo.deleteAll();
        outboxRepo.deleteAll();
        processedRepo.deleteAll();
        staffRepo.deleteAll();

        mutableClock = new MutableClock(vn(2026, 5, 10, 7, 30));
        OutboxPublisher outboxPublisher = new OutboxPublisher(outboxRepo, objectMapper, mutableClock);
        hrService = new HrService(staffRepo, slotRepo, swapRepo, attendanceRepo, payrollRepo, outboxPublisher, mutableClock);
        staffSyncService = new StaffSyncService(userClient, staffRepo, processedRepo, objectMapper, mutableClock);

        saveStaff(101L, "Nguyễn Văn A", "BARISTA", 30_000L);
        saveStaff(102L, "Trần Thị B", "BARISTA", 35_000L);
    }

    @Test
    void overlappingShiftForSameStaff_throws409Conflict() {
        LocalDate date = LocalDate.of(2026, 5, 11);
        hrService.createScheduleSlot(new CreateScheduleSlotRequest(101L, date, "08:00", "14:00", "BARISTA"));

        ApiException ex = assertThrows(ApiException.class, () ->
                hrService.createScheduleSlot(new CreateScheduleSlotRequest(101L, date, "13:00", "18:00", "BARISTA")));
        assertEquals(ErrorCode.CONFLICT, ex.getCode());
        assertEquals(409, ex.getStatus());

        // Ca nối tiếp không trùng (14:00 - 18:00) được phép
        ScheduleSlotDto adjacent = hrService.createScheduleSlot(
                new CreateScheduleSlotRequest(101L, date, "14:00", "18:00", "BARISTA"));
        assertEquals("14:00", adjacent.start());
    }

    @Test
    void checkInLateBoundary_exact10MinutesNotLate_11MinutesLate() {
        LocalDate today = LocalDate.of(2026, 5, 10);
        hrService.createScheduleSlot(new CreateScheduleSlotRequest(101L, today, "08:00", "16:00", "BARISTA"));
        hrService.createScheduleSlot(new CreateScheduleSlotRequest(102L, today, "08:00", "16:00", "BARISTA"));

        // Đúng 10 phút (08:10) -> late = false
        mutableClock.setInstant(vn(2026, 5, 10, 8, 10));
        AttendanceDto onTime = hrService.checkIn(STAFF_1);
        assertFalse(onTime.late());

        // 11 phút (08:11) -> late = true
        mutableClock.setInstant(vn(2026, 5, 10, 8, 11));
        AttendanceDto late = hrService.checkIn(STAFF_2);
        assertTrue(late.late());
    }

    @Test
    void checkInTwiceThrowsAlreadyCheckedIn_andCheckOutWithoutCheckInThrowsNotCheckedIn() {
        // Chưa vào ca mà ra ca -> 409 NOT_CHECKED_IN
        ApiException notCheckedIn = assertThrows(ApiException.class, () -> hrService.checkOut(STAFF_1));
        assertEquals(ErrorCode.NOT_CHECKED_IN, notCheckedIn.getCode());
        assertEquals(409, notCheckedIn.getStatus());

        // Vào ca lần 1 -> OK
        mutableClock.setInstant(vn(2026, 5, 10, 8, 0));
        hrService.checkIn(STAFF_1);

        // Vào ca lần 2 -> 409 ALREADY_CHECKED_IN
        ApiException alreadyIn = assertThrows(ApiException.class, () -> hrService.checkIn(STAFF_1));
        assertEquals(ErrorCode.ALREADY_CHECKED_IN, alreadyIn.getCode());
        assertEquals(409, alreadyIn.getStatus());

        // Ra ca sau 2 giờ -> workedMinutes = 120
        mutableClock.setInstant(vn(2026, 5, 10, 10, 0));
        AttendanceDto checkedOut = hrService.checkOut(STAFF_1);
        assertEquals(120, checkedOut.workedMinutes());
        assertNotNull(checkedOut.checkOut());
    }

    @Test
    void swapRequest_rejectedWhenShiftAlreadyStarted() {
        LocalDate today = LocalDate.of(2026, 5, 10);
        ScheduleSlotDto slot = hrService.createScheduleSlot(
                new CreateScheduleSlotRequest(101L, today, "08:00", "16:00", "BARISTA"));

        // Đã qua 08:00 (ca đã bắt đầu)
        mutableClock.setInstant(vn(2026, 5, 10, 8, 5));

        ApiException ex = assertThrows(ApiException.class, () ->
                hrService.createSwapRequest(STAFF_1, new CreateSwapRequest(slot.id(), 102L, "Có việc đột xuất")));
        assertEquals(ErrorCode.CONFLICT, ex.getCode());
        assertEquals(409, ex.getStatus());

        // Xoá ca đã bắt đầu cũng bị từ chối 409
        ApiException delEx = assertThrows(ApiException.class, () -> hrService.deleteScheduleSlot(slot.id()));
        assertEquals(ErrorCode.CONFLICT, delEx.getCode());
    }

    @Test
    void swapRequest_lifecycleUpdatesSlotOwnerAndWritesOutbox() {
        LocalDate tomorrow = LocalDate.of(2026, 5, 11);
        ScheduleSlotDto slot = hrService.createScheduleSlot(
                new CreateScheduleSlotRequest(101L, tomorrow, "08:00", "16:00", "BARISTA"));

        SwapRequestDto created = hrService.createSwapRequest(
                STAFF_1, new CreateSwapRequest(slot.id(), 102L, "Đổi ca sáng"));
        assertEquals("PENDING", created.status());

        SwapRequestDto accepted = hrService.respondSwapRequest(
                STAFF_2, created.id(), new RespondSwapRequest(true));
        assertEquals("ACCEPTED", accepted.status());
        assertEquals(102L, accepted.toUserId());

        SwapRequestDto approved = hrService.decideSwapRequest(
                MANAGER, created.id(), new DecideSwapRequest(true));
        assertEquals("APPROVED", approved.status());

        ScheduleSlotEntity updatedSlot = slotRepo.findById(slot.id()).orElseThrow();
        assertEquals(102L, updatedSlot.getUserId());

        List<OutboxEventEntity> events = outboxRepo.findAll();
        assertEquals(2, events.size());
        assertEquals(Topics.HR_EVENTS, events.get(0).getTopic());
        assertEquals(EventPayloads.SWAP_REQUESTED, events.get(0).getEventType());
        assertEquals(Topics.HR_EVENTS, events.get(1).getTopic());
        assertEquals(EventPayloads.SWAP_DECIDED, events.get(1).getEventType());
    }

    @Test
    void payrollFinalize_locksMonthAgainstRecalculation() {
        // STAFF_1 làm 8 giờ ngày 10/05 với lương 30_000/h => 240_000
        mutableClock.setInstant(vn(2026, 5, 10, 8, 0));
        hrService.checkIn(STAFF_1);
        mutableClock.setInstant(vn(2026, 5, 10, 16, 0));
        hrService.checkOut(STAFF_1);

        List<PayrollLineDto> finalized = hrService.finalizePayroll("2026-05");
        PayrollLineDto line1 = finalized.stream().filter(p -> p.userId() == 101L).findFirst().orElseThrow();
        assertTrue(line1.finalized());
        assertEquals(480, line1.regularMinutes());
        assertEquals(240_000L, line1.gross());

        // Đổi hourlyRate và chấm thêm ca trong tháng 5 -> dòng đã finalize vẫn giữ nguyên 240_000
        hrService.updateStaff(101L, new UpdateStaffProfileRequest(50_000L, null, null, null, null));
        mutableClock.setInstant(vn(2026, 5, 12, 8, 0));
        hrService.checkIn(STAFF_1);
        mutableClock.setInstant(vn(2026, 5, 12, 18, 0));
        hrService.checkOut(STAFF_1);

        PayrollLineDto mineAfter = hrService.getMyPayroll(STAFF_1, "2026-05");
        assertTrue(mineAfter.finalized());
        assertEquals(480, mineAfter.regularMinutes());
        assertEquals(0, mineAfter.overtimeMinutes());
        assertEquals(30_000L, mineAfter.hourlyRate());
        assertEquals(240_000L, mineAfter.gross());
    }

    @Test
    void staffSync_handlesStartupFailureGracefully_andConsumesKafkaIdempotently() throws Exception {
        Mockito.when(userClient.listStaff()).thenThrow(new RuntimeException("user-service unavailable"));
        assertDoesNotThrow(() -> staffSyncService.syncAllFromUserService());

        EventPayloads.UserEventPayload payload = new EventPayloads.UserEventPayload(
                201L, "Lê Minh C", "CASHIER", "0901234567", 40_000L, true);
        EventEnvelope<EventPayloads.UserEventPayload> envelope = EventEnvelope.of(
                EventPayloads.STAFF_CHANGED, "user-service", "trace-1", payload, mutableClock);
        String json = objectMapper.writeValueAsString(envelope);

        staffSyncService.handleUserEventMessage(json);
        StaffProfileEntity synced = staffRepo.findById(201L).orElseThrow();
        assertEquals("Lê Minh C", synced.getFullName());
        assertEquals(40_000L, synced.getHourlyRate());

        // Cập nhật thủ công trong HR rồi replay cùng eventId -> không bị ghi đè nhờ processed_event
        hrService.updateStaff(201L, new UpdateStaffProfileRequest(45_000L, null, null, null, null));
        staffSyncService.handleUserEventMessage(json);
        assertEquals(45_000L, staffRepo.findById(201L).orElseThrow().getHourlyRate());
    }

    private void saveStaff(long userId, String fullName, String role, long hourlyRate) {
        StaffProfileEntity e = new StaffProfileEntity();
        e.setUserId(userId);
        e.setFullName(fullName);
        e.setRole(role);
        e.setHourlyRate(hourlyRate);
        e.setActive(true);
        e.setUpdatedAt(mutableClock.instant());
        staffRepo.save(e);
    }

    private static Instant vn(int year, int month, int day, int hour, int minute) {
        return ZonedDateTime.of(year, month, day, hour, minute, 0, 0, TimeUtil.VN_ZONE).toInstant();
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void setInstant(Instant instant) {
            this.current = instant;
        }

        @Override
        public ZoneId getZone() {
            return TimeUtil.VN_ZONE;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(current, zone);
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
