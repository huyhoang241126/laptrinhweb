package com.example.cafe.report.controller;

import com.example.cafe.report.service.ReportIngestionService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/internal/reports")
public class InternalReportController {

    private final ReportIngestionService ingestionService;

    public InternalReportController(ReportIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @PostMapping("/rebuild")
    public Map<String, String> rebuild() {
        ingestionService.rebuildFacts();
        return Map.of("status", "REBUILT");
    }
}
