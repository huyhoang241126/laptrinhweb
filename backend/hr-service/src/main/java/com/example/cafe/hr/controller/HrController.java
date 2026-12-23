package com.example.cafe.hr.controller;

import com.cafe.common.security.RequirePerm;
import com.cafe.common.web.AuthContext;
import com.example.cafe.hr.dto.HrDtos.*;
import com.example.cafe.hr.service.HrService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/hr")
public class HrController {

    private final HrService hrService;

    public HrController(HrService hrService) {
        this.hrService = hrService;
    }

    // ---- Staff ----

    @GetMapping("/staff")
    @RequirePerm("HR_MANAGE")
    public List<StaffProfileDto> listStaff() {
        return hrService.listStaff();
    }

    @PutMapping("/staff/{userId}")
    @RequirePerm("HR_MANAGE")
    public StaffProfileDto updateStaff(@PathVariable long userId,
                                       @Valid @RequestBody UpdateStaffProfileRequest req) {
        return hrService.updateStaff(userId, req);
    }

    // ---- Schedule ----

    @GetMapping("/schedule")
    @RequirePerm({"HR_SELF", "SCHEDULE_MANAGE"})
    public List<ScheduleSlotDto> listSchedule(
            AuthContext ctx,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long userId) {
        return hrService.listSchedule(ctx, from, to, userId);
    }

    @PostMapping("/schedule")
    @RequirePerm("SCHEDULE_MANAGE")
    public ResponseEntity<ScheduleSlotDto> createScheduleSlot(@Valid @RequestBody CreateScheduleSlotRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(hrService.createScheduleSlot(req));
    }

    @PutMapping("/schedule/{id}")
    @RequirePerm("SCHEDULE_MANAGE")
    public ScheduleSlotDto updateScheduleSlot(@PathVariable long id,
                                              @Valid @RequestBody UpdateScheduleSlotRequest req) {
        return hrService.updateScheduleSlot(id, req);
    }

    @DeleteMapping("/schedule/{id}")
    @RequirePerm("SCHEDULE_MANAGE")
    public ResponseEntity<Void> deleteScheduleSlot(@PathVariable long id) {
        hrService.deleteScheduleSlot(id);
        return ResponseEntity.noContent().build();
    }

    // ---- Swap Requests ----

    @GetMapping("/swap-requests")
    @RequirePerm({"HR_SELF", "SCHEDULE_MANAGE"})
    public List<SwapRequestDto> listSwapRequests(AuthContext ctx) {
        return hrService.listSwapRequests(ctx);
    }

    @PostMapping("/swap-requests")
    @RequirePerm({"HR_SELF", "SCHEDULE_MANAGE"})
    public ResponseEntity<SwapRequestDto> createSwapRequest(AuthContext ctx,
                                                            @Valid @RequestBody CreateSwapRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(hrService.createSwapRequest(ctx, req));
    }

    @PostMapping("/swap-requests/{id}/respond")
    @RequirePerm("HR_SELF")
    public SwapRequestDto respondSwapRequest(AuthContext ctx,
                                             @PathVariable long id,
                                             @Valid @RequestBody RespondSwapRequest req) {
        return hrService.respondSwapRequest(ctx, id, req);
    }

    @PostMapping("/swap-requests/{id}/decide")
    @RequirePerm("SCHEDULE_MANAGE")
    public SwapRequestDto decideSwapRequest(AuthContext ctx,
                                            @PathVariable long id,
                                            @Valid @RequestBody DecideSwapRequest req) {
        return hrService.decideSwapRequest(ctx, id, req);
    }

    // ---- Attendance ----

    @PostMapping("/attendance/check-in")
    @RequirePerm("HR_SELF")
    public ResponseEntity<AttendanceDto> checkIn(AuthContext ctx) {
        return ResponseEntity.status(HttpStatus.CREATED).body(hrService.checkIn(ctx));
    }

    @PostMapping("/attendance/check-out")
    @RequirePerm("HR_SELF")
    public AttendanceDto checkOut(AuthContext ctx) {
        return hrService.checkOut(ctx);
    }

    @GetMapping("/attendance")
    @RequirePerm({"HR_SELF", "HR_MANAGE", "SCHEDULE_MANAGE"})
    public List<AttendanceDto> listAttendance(
            AuthContext ctx,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return hrService.listAttendance(ctx, userId, from, to);
    }

    // ---- Payroll ----

    @GetMapping("/payroll")
    @RequirePerm("HR_MANAGE")
    public List<PayrollLineDto> getPayroll(@RequestParam(required = false) String month) {
        return hrService.getPayroll(month);
    }

    @PostMapping("/payroll/{month}/finalize")
    @RequirePerm("HR_MANAGE")
    public List<PayrollLineDto> finalizePayroll(@PathVariable String month) {
        return hrService.finalizePayroll(month);
    }

    @GetMapping("/payroll/mine")
    @RequirePerm("HR_SELF")
    public PayrollLineDto getMyPayroll(AuthContext ctx, @RequestParam(required = false) String month) {
        return hrService.getMyPayroll(ctx, month);
    }
}
