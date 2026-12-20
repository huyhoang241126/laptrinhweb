package com.example.cafe.report.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;

public final class ReportDtos {

    private ReportDtos() {}

    public record OverviewReport(
            LocalDate from,
            LocalDate to,
            long revenue,
            long orderCount,
            long avgOrderValue,
            long discountTotal,
            long refundTotal,
            Map<String, Long> byChannel,
            Map<String, Long> byPaymentMethod,
            Long cogs,
            Long grossProfit,
            Double grossMarginPct
    ) {}

    public record DailyPoint(
            LocalDate date,
            long revenue,
            long orderCount
    ) {}

    public record HourlyPoint(
            int hour,
            long revenue,
            long orderCount
    ) {}

    public record ProductStat(
            long productId,
            String productName,
            long quantity,
            long revenue
    ) {}

    public record RetentionReport(
            LocalDate from,
            LocalDate to,
            long newCustomers,
            long returningCustomers,
            double returningRate
    ) {}

    public record AuditLogDto(
            Long id,
            OffsetDateTime at,
            Long actorId,
            String actorName,
            String actorRole,
            String action,
            String entityType,
            String entityId,
            JsonNode before,
            JsonNode after,
            String reason,
            String traceId
    ) {}
}
