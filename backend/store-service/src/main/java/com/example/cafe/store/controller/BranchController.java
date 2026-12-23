package com.example.cafe.store.controller;

import com.cafe.common.error.ApiException;
import com.cafe.common.security.Authenticated;
import com.cafe.common.security.RequirePerm;
import com.cafe.common.web.AuthContext;
import com.example.cafe.store.dto.StoreDtos.BranchDto;
import com.example.cafe.store.dto.StoreDtos.BranchInput;
import com.example.cafe.store.dto.StoreDtos.DeliveryQuote;
import com.example.cafe.store.dto.StoreDtos.PickupSlot;
import com.example.cafe.store.service.BranchService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/store")
public class BranchController {
    private final BranchService branchService;
    private final int appTier;

    public BranchController(BranchService branchService,
                            @Value("${app.tier:1}") int appTier) {
        this.branchService = branchService;
        this.appTier = appTier;
    }

    @GetMapping("/branches")
    public List<BranchDto> listBranches() {
        return branchService.listAll();
    }

    @GetMapping("/branches/{id}")
    public BranchDto getBranch(@PathVariable Long id) {
        return branchService.getById(id);
    }

    @PostMapping("/branches")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePerm("CONFIG_MANAGE")
    public BranchDto createBranch(@Valid @RequestBody BranchInput input, AuthContext user) {
        if (appTier < 3) {
            throw ApiException.featureUnavailable("Tính năng nhiều chi nhánh chỉ khả dụng ở Tầng 3");
        }
        return branchService.create(input, user);
    }

    @PutMapping("/branches/{id}")
    @RequirePerm("CONFIG_MANAGE")
    public BranchDto updateBranch(@PathVariable Long id,
                                  @Valid @RequestBody BranchInput input,
                                  AuthContext user) {
        return branchService.update(id, input, user);
    }

    @GetMapping("/pickup-slots")
    public List<PickupSlot> pickupSlots(@RequestParam(required = false) String date, AuthContext user) {
        return branchService.getPickupSlots(user.branchId(), date);
    }

    @GetMapping("/delivery-quote")
    @Authenticated
    public DeliveryQuote deliveryQuote(@RequestParam double lat,
                                       @RequestParam double lng,
                                       @RequestParam(defaultValue = "0") long subtotal,
                                       @RequestParam(required = false) Long branchId,
                                       AuthContext user) {
        if (appTier < 2) {
            throw ApiException.featureUnavailable("Tính năng giao hàng chưa được bật ở tầng hiện tại");
        }
        long targetBranch = branchId != null ? branchId : user.branchId();
        return branchService.getDeliveryQuote(targetBranch, lat, lng, subtotal);
    }
}
