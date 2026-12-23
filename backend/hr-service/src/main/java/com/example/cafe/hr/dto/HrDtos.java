package com.example.cafe.hr.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.OffsetDateTime;

public final class HrDtos {

    private HrDtos() {}

    public record StaffProfileDto(
            long userId,
            String fullName,
            String role,
            String phone,
            long hourlyRate,
            boolean active
    ) {}

    public record UpdateStaffProfileRequest(
            @Min(0) Long hourlyRate,
            Boolean active,
            @Size(max = 32) String phone,
            @Size(max = 120) String fullName,
            @Size(max = 32) String role
    ) {}

    public record ScheduleSlotDto(
            long id,
            long userId,
            String userName,
            LocalDate date,
            String start,
            String end,
            String position,
            String status
    ) {}

    public record CreateScheduleSlotRequest(
            @NotNull Long userId,
            @NotNull LocalDate date,
            @NotBlank String start,
            @NotBlank String end,
            String position
    ) {}

    public record UpdateScheduleSlotRequest(
            Long userId,
            LocalDate date,
            String start,
            String end,
            String position,
            String status
    ) {}

    public record SwapRequestDto(
            long id,
            ScheduleSlotDto slot,
            long fromUserId,
            Long toUserId,
            String reason,
            String status
    ) {}

    public record CreateSwapRequest(
            @NotNull Long slotId,
            Long toUserId,
            @NotBlank @Size(max = 500) String reason
    ) {}

    public record RespondSwapRequest(
            @NotNull Boolean accept
    ) {}

    public record DecideSwapRequest(
            @NotNull Boolean approve
    ) {}

    public record AttendanceDto(
            long id,
            long userId,
            LocalDate date,
            OffsetDateTime checkIn,
            OffsetDateTime checkOut,
            int workedMinutes,
            boolean late
    ) {}

    public record PayrollLineDto(
            long userId,
            String name,
            String month,
            int regularMinutes,
            int overtimeMinutes,
            long hourlyRate,
            long gross,
            long net,
            boolean finalized
    ) {}
}
