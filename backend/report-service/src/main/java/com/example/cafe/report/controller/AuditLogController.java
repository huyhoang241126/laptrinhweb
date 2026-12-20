package com.example.cafe.report.controller;

import com.cafe.common.error.ApiException;
import com.cafe.common.security.RequirePerm;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.PageResponse;
import com.example.cafe.report.dto.ReportDtos.AuditLogDto;
import com.example.cafe.report.service.AuditLogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

@RestController
@RequestMapping("/api/audit-logs")
public class AuditLogController {

    private final AuditLogService auditLogService;

    public AuditLogController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @GetMapping
    @RequirePerm("AUDIT_VIEW")
    public PageResponse<AuditLogDto> list(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Instant fromInstant = parseBound(from, false);
        Instant toInstant = parseBound(to, true);
        return auditLogService.search(action, actorId, entityType, fromInstant, toInstant, page, size);
    }

    @GetMapping("/{id}")
    @RequirePerm("AUDIT_VIEW")
    public AuditLogDto detail(@PathVariable Long id) {
        return auditLogService.getById(id);
    }

    private static Instant parseBound(String raw, boolean endOfDay) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        try {
            return OffsetDateTime.parse(trimmed).toInstant();
        } catch (Exception ignored) {
            try {
                return Instant.parse(trimmed);
            } catch (Exception ignored2) {
                try {
                    LocalDate date = LocalDate.parse(trimmed);
                    return endOfDay
                            ? date.atTime(LocalTime.MAX).atZone(TimeUtil.VN_ZONE).toInstant()
                            : date.atStartOfDay(TimeUtil.VN_ZONE).toInstant();
                } catch (Exception e) {
                    throw ApiException.validation("Định dạng thời gian không hợp lệ: " + raw);
                }
            }
        }
    }
}
