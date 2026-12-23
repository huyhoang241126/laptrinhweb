package com.example.cafe.marketing.controller;

import com.cafe.common.error.ApiException;
import com.cafe.common.security.RequirePerm;
import com.cafe.common.web.PageResponse;
import com.example.cafe.marketing.dto.MarketingDtos.*;
import com.example.cafe.marketing.service.CampaignService;
import com.example.cafe.marketing.service.CrmService;
import com.example.cafe.marketing.service.SettingsService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/crm")
@RequirePerm("CRM_MANAGE")
public class CrmController {
    private final CrmService crmService;
    private final SettingsService settingsService;
    private final CampaignService campaignService;
    private final int appTier;

    public CrmController(CrmService crmService,
                         SettingsService settingsService,
                         CampaignService campaignService,
                         @Value("${app.tier:2}") int appTier) {
        this.crmService = crmService;
        this.settingsService = settingsService;
        this.campaignService = campaignService;
        this.appTier = appTier;
    }

    @GetMapping("/customers")
    public PageResponse<CustomerStatDto> customers(@RequestParam(required = false) String segment,
                                                   @RequestParam(required = false) MemberTier tier,
                                                   @RequestParam(required = false) String q,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        return crmService.listCustomers(segment, tier, q, page, size);
    }

    @GetMapping("/segments")
    public List<SegmentSummaryDto> segments() {
        return crmService.getSegments();
    }

    @GetMapping("/settings")
    public MarketingSettingsDto getSettings() {
        return settingsService.getSettings();
    }

    @PutMapping("/settings")
    public MarketingSettingsDto updateSettings(@Valid @RequestBody MarketingSettingsDto input) {
        return settingsService.updateSettings(input);
    }

    @GetMapping("/campaigns")
    public List<CampaignDto> listCampaigns() {
        requireTier3();
        return campaignService.listCampaigns();
    }

    @PostMapping("/campaigns")
    @ResponseStatus(HttpStatus.CREATED)
    public CampaignDto createCampaign(@Valid @RequestBody CampaignCreateRequest body) {
        requireTier3();
        return campaignService.createCampaign(body);
    }

    @PostMapping("/campaigns/{id}/send")
    public CampaignDto sendCampaign(@PathVariable Long id) {
        requireTier3();
        return campaignService.sendCampaign(id);
    }

    private void requireTier3() {
        if (appTier < 3) {
            throw ApiException.featureUnavailable("Chiến dịch CRM chỉ khả dụng ở Tầng 3");
        }
    }
}
