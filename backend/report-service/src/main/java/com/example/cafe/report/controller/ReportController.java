package com.example.cafe.report.controller;

import com.cafe.common.security.RequirePerm;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.example.cafe.report.dto.ReportDtos.DailyPoint;
import com.example.cafe.report.dto.ReportDtos.HourlyPoint;
import com.example.cafe.report.dto.ReportDtos.OverviewReport;
import com.example.cafe.report.dto.ReportDtos.ProductStat;
import com.example.cafe.report.dto.ReportDtos.RetentionReport;
import com.example.cafe.report.service.ReportQueryService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private static final MediaType TEXT_CSV_UTF8 = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final ReportQueryService reportQueryService;
    private final Clock clock;

    public ReportController(ReportQueryService reportQueryService, Clock clock) {
        this.reportQueryService = reportQueryService;
        this.clock = clock;
    }

    @GetMapping("/overview")
    @RequirePerm("REPORT_VIEW")
    public OverviewReport overview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            AuthContext auth) {
        LocalDate effectiveTo = to != null ? to : TimeUtil.todayVn(clock);
        LocalDate effectiveFrom = from != null ? from : effectiveTo;
        boolean hasFinance = auth != null && auth.hasPerm("REPORT_FINANCE");
        return reportQueryService.getOverview(effectiveFrom, effectiveTo, hasFinance);
    }

    @GetMapping("/revenue/daily")
    @RequirePerm("REPORT_VIEW")
    public List<DailyPoint> dailyRevenue(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate effectiveTo = to != null ? to : TimeUtil.todayVn(clock);
        LocalDate effectiveFrom = from != null ? from : effectiveTo;
        return reportQueryService.getDailyRevenue(effectiveFrom, effectiveTo);
    }

    @GetMapping("/revenue/hourly")
    @RequirePerm("REPORT_VIEW")
    public List<HourlyPoint> hourlyRevenue(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate effectiveTo = to != null ? to : TimeUtil.todayVn(clock);
        LocalDate effectiveFrom = from != null ? from : effectiveTo;
        return reportQueryService.getHourlyRevenue(effectiveFrom, effectiveTo);
    }

    @GetMapping("/products")
    @RequirePerm("REPORT_VIEW")
    public List<ProductStat> products(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "top") String sort,
            @RequestParam(defaultValue = "10") int limit) {
        LocalDate effectiveTo = to != null ? to : TimeUtil.todayVn(clock);
        LocalDate effectiveFrom = from != null ? from : effectiveTo;
        return reportQueryService.getProductStats(effectiveFrom, effectiveTo, sort, limit);
    }

    @GetMapping("/retention")
    @RequirePerm("REPORT_VIEW")
    public RetentionReport retention(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate effectiveTo = to != null ? to : TimeUtil.todayVn(clock);
        LocalDate effectiveFrom = from != null ? from : effectiveTo;
        return reportQueryService.getRetention(effectiveFrom, effectiveTo);
    }

    @GetMapping("/export")
    @RequirePerm("REPORT_VIEW")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(defaultValue = "daily") String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate effectiveTo = to != null ? to : TimeUtil.todayVn(clock);
        LocalDate effectiveFrom = from != null ? from : effectiveTo;
        byte[] csv = reportQueryService.exportCsv(type, effectiveFrom, effectiveTo);
        String filename = "report-" + type.toLowerCase() + "-" + effectiveFrom + "-" + effectiveTo + ".csv";
        return ResponseEntity.ok()
                .contentType(TEXT_CSV_UTF8)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(csv);
    }
}
