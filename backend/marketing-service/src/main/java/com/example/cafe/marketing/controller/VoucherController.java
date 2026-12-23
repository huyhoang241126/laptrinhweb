package com.example.cafe.marketing.controller;

import com.cafe.common.security.RequirePerm;
import com.cafe.common.security.RequireRole;
import com.cafe.common.web.AuthContext;
import com.example.cafe.marketing.dto.MarketingDtos.*;
import com.example.cafe.marketing.service.VoucherService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/vouchers")
public class VoucherController {
    private final VoucherService voucherService;

    public VoucherController(VoucherService voucherService) {
        this.voucherService = voucherService;
    }

    @GetMapping("/mine")
    @RequireRole("CUSTOMER")
    public List<VoucherDto> mine(AuthContext ctx) {
        return voucherService.listMine(ctx.userId());
    }

    @PostMapping("/validate")
    @RequireRole("CUSTOMER")
    public VoucherValidationDto validate(AuthContext ctx, @Valid @RequestBody VoucherValidateRequest req) {
        return voucherService.validateForUser(ctx.userId(), req);
    }

    @GetMapping
    @RequirePerm("VOUCHER_MANAGE")
    public List<VoucherDto> list(@RequestParam(required = false) Boolean active) {
        return voucherService.listAll(active);
    }

    @GetMapping("/{id}")
    @RequirePerm("VOUCHER_MANAGE")
    public VoucherDto get(@PathVariable Long id) {
        return voucherService.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePerm("VOUCHER_MANAGE")
    public VoucherDto create(@Valid @RequestBody VoucherInput input) {
        return voucherService.create(input);
    }

    @PutMapping("/{id}")
    @RequirePerm("VOUCHER_MANAGE")
    public VoucherDto update(@PathVariable Long id, @Valid @RequestBody VoucherInput input) {
        return voucherService.update(id, input);
    }

    @PatchMapping("/{id}/active")
    @RequirePerm("VOUCHER_MANAGE")
    public VoucherDto setActive(@PathVariable Long id, @Valid @RequestBody VoucherActiveRequest req) {
        return voucherService.setActive(id, req.active());
    }
}
