package com.example.cafe.store.controller;

import com.cafe.common.security.Authenticated;
import com.cafe.common.security.RequirePerm;
import com.cafe.common.security.RequireRole;
import com.cafe.common.web.AuthContext;
import com.example.cafe.store.dto.StoreDtos.*;
import com.example.cafe.store.service.ReservationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/store/reservations")
public class ReservationController {
    private final ReservationService reservationService;

    public ReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @GetMapping("/availability")
    public List<ReservationSlot> availability(@RequestParam(required = false) String date,
                                              @RequestParam(defaultValue = "2") int partySize,
                                              @RequestParam(required = false) Long branchId,
                                              AuthContext user) {
        long targetBranch = branchId != null ? branchId : user.branchId();
        return reservationService.getAvailability(targetBranch, date, partySize);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequireRole("CUSTOMER")
    public ReservationDto create(@Valid @RequestBody ReservationCreateRequest request, AuthContext user) {
        return reservationService.create(request, user);
    }

    @GetMapping("/mine")
    @RequireRole("CUSTOMER")
    public List<ReservationDto> listMine(AuthContext user) {
        return reservationService.listMine(user);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Authenticated
    public void cancelMine(@PathVariable Long id, AuthContext user) {
        reservationService.cancelByCustomer(id, user);
    }

    @GetMapping
    @RequirePerm("RESERVATION_MANAGE")
    public List<ReservationDto> listForStaff(@RequestParam(required = false) String date,
                                             @RequestParam(required = false) String status,
                                             AuthContext user) {
        return reservationService.listForStaff(user.branchId(), date, status);
    }

    @PostMapping("/{id}/confirm")
    @RequirePerm("RESERVATION_MANAGE")
    public ReservationDto confirm(@PathVariable Long id,
                                  @RequestBody(required = false) ReservationTableAssignRequest body) {
        return reservationService.confirm(id, body == null ? null : body.tableId());
    }

    @PostMapping("/{id}/seat")
    @RequirePerm("RESERVATION_MANAGE")
    public ReservationDto seat(@PathVariable Long id,
                               @RequestBody(required = false) ReservationTableAssignRequest body) {
        return reservationService.seat(id, body == null ? null : body.tableId());
    }

    @PostMapping("/{id}/cancel")
    @RequirePerm("RESERVATION_MANAGE")
    public ReservationDto cancel(@PathVariable Long id) {
        return reservationService.cancelByStaff(id);
    }

    @PostMapping("/{id}/no-show")
    @RequirePerm("RESERVATION_MANAGE")
    public ReservationDto noShow(@PathVariable Long id) {
        return reservationService.markNoShow(id);
    }
}
