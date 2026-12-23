package com.example.cafe.marketing.controller;

import com.cafe.common.security.RequireRole;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.example.cafe.marketing.dto.MarketingDtos.*;
import com.example.cafe.marketing.service.LoyaltyService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/loyalty")
@RequireRole("CUSTOMER")
public class LoyaltyController {
    private final LoyaltyService loyaltyService;

    public LoyaltyController(LoyaltyService loyaltyService) {
        this.loyaltyService = loyaltyService;
    }

    @GetMapping("/me")
    public LoyaltyAccountDto me(AuthContext ctx) {
        return loyaltyService.getMyAccount(ctx.userId());
    }

    @GetMapping("/me/history")
    public PageResponse<PointsEntryDto> history(AuthContext ctx,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        return loyaltyService.getHistory(ctx.userId(), page, size);
    }

    @GetMapping("/rewards")
    public List<RewardDto> rewards() {
        return loyaltyService.listActiveRewards();
    }

    @PostMapping("/rewards/{id}/redeem")
    public VoucherDto redeem(AuthContext ctx, @PathVariable Long id) {
        return loyaltyService.redeemReward(ctx.userId(), id);
    }
}
