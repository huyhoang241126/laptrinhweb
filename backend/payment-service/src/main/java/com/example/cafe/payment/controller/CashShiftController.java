package com.example.cafe.payment.controller;

import com.cafe.common.security.Authenticated;
import com.cafe.common.security.RequirePerm;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.example.cafe.payment.dto.PaymentDtos.*;
import com.example.cafe.payment.service.CashShiftService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/shifts")
public class CashShiftController {
    private final CashShiftService cashShiftService;

    public CashShiftController(CashShiftService cashShiftService) {
        this.cashShiftService = cashShiftService;
    }

    @PostMapping("/open")
    @RequirePerm("SHIFT_OPERATE")
    public CashShiftDto openShift(AuthContext user, @Valid @RequestBody OpenShiftRequest req) {
        return cashShiftService.openShift(user, req);
    }

    @GetMapping("/current")
    @RequirePerm("SHIFT_OPERATE")
    public CashShiftDto getCurrentShift(AuthContext user) {
        return cashShiftService.getCurrentShift(user);
    }

    @PostMapping("/current/close")
    @RequirePerm("SHIFT_OPERATE")
    public CashShiftDto closeCurrentShift(AuthContext user, @Valid @RequestBody CloseShiftRequest req) {
        return cashShiftService.closeCurrentShift(user, req);
    }

    @PostMapping("/current/drawer-open")
    @RequirePerm("CASH_DRAWER_OPEN")
    public ResponseEntity<Void> openDrawer(AuthContext user, @Valid @RequestBody DrawerOpenRequest req) {
        cashShiftService.openDrawer(user, req);
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    @Authenticated
    public PageResponse<CashShiftDto> listShifts(
            AuthContext user,
            @RequestParam(required = false) Long cashierId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return cashShiftService.listShifts(user, cashierId, from, to, page, size);
    }

    @GetMapping("/{id}")
    @Authenticated
    public CashShiftDto getShift(AuthContext user, @PathVariable Long id) {
        return cashShiftService.getShift(user, id);
    }
}
