package com.example.cafe.marketing.controller;

import com.cafe.common.security.RequirePerm;
import com.example.cafe.marketing.dto.MarketingDtos.RewardDto;
import com.example.cafe.marketing.dto.MarketingDtos.RewardInput;
import com.example.cafe.marketing.service.LoyaltyService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/rewards")
@RequirePerm("VOUCHER_MANAGE")
public class AdminRewardController {
    private final LoyaltyService loyaltyService;

    public AdminRewardController(LoyaltyService loyaltyService) {
        this.loyaltyService = loyaltyService;
    }

    @GetMapping
    public List<RewardDto> list() {
        return loyaltyService.listAllRewards();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RewardDto create(@Valid @RequestBody RewardInput input) {
        return loyaltyService.createReward(input);
    }

    @PutMapping("/{id}")
    public RewardDto update(@PathVariable Long id, @Valid @RequestBody RewardInput input) {
        return loyaltyService.updateReward(id, input);
    }
}
