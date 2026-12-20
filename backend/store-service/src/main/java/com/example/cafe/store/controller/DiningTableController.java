package com.example.cafe.store.controller;

import com.cafe.common.security.Authenticated;
import com.cafe.common.security.RequirePerm;
import com.cafe.common.security.RequireRole;
import com.cafe.common.web.AuthContext;
import com.example.cafe.store.dto.StoreDtos.*;
import com.example.cafe.store.service.DiningTableService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/store/tables")
public class DiningTableController {
    private final DiningTableService tableService;

    public DiningTableController(DiningTableService tableService) {
        this.tableService = tableService;
    }

    @GetMapping("/by-token/{qrToken}")
    public TableLanding byToken(@PathVariable String qrToken) {
        return tableService.getLandingByToken(qrToken);
    }

    @GetMapping("/mine")
    @RequireRole("GUEST")
    public DiningTableDto mine(AuthContext user) {
        return tableService.getMine(user);
    }

    @GetMapping
    @RequirePerm("TABLE_VIEW")
    public List<DiningTableDto> list(AuthContext user) {
        return tableService.listByBranch(user.branchId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePerm("CONFIG_MANAGE")
    public DiningTableDto create(@Valid @RequestBody TableInput input, AuthContext user) {
        return tableService.create(user.branchId(), input, user);
    }

    @PutMapping("/{id}")
    @RequirePerm("CONFIG_MANAGE")
    public DiningTableDto update(@PathVariable Long id, @Valid @RequestBody TableInput input, AuthContext user) {
        return tableService.update(id, input, user);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePerm("CONFIG_MANAGE")
    public void delete(@PathVariable Long id, AuthContext user) {
        tableService.delete(id, user);
    }

    @PutMapping("/layout")
    @RequirePerm("CONFIG_MANAGE")
    public List<DiningTableDto> layout(@Valid @RequestBody LayoutRequest request, AuthContext user) {
        return tableService.updateLayout(user.branchId(), request, user);
    }

    @GetMapping("/{id}/qr")
    @RequirePerm("CONFIG_MANAGE")
    public TableQr getQr(@PathVariable Long id) {
        return tableService.getQr(id);
    }

    @PostMapping("/{id}/qr/rotate")
    @RequirePerm("CONFIG_MANAGE")
    public TableQr rotateQr(@PathVariable Long id, AuthContext user) {
        return tableService.rotateQr(id, user);
    }

    @PostMapping("/{id}/seat")
    @RequirePerm("TABLE_MANAGE")
    public DiningTableDto seat(@PathVariable Long id) {
        return tableService.seat(id);
    }

    @PostMapping("/{id}/request-bill")
    @Authenticated
    public DiningTableDto requestBill(@PathVariable Long id, AuthContext user) {
        return tableService.requestBill(id, user);
    }

    @PostMapping("/{id}/release")
    @RequirePerm("TABLE_MANAGE")
    public DiningTableDto release(@PathVariable Long id) {
        return tableService.release(id);
    }

    @PostMapping("/{id}/move")
    @RequirePerm("TABLE_MANAGE")
    public DiningTableDto move(@PathVariable Long id, @Valid @RequestBody MoveTableRequest request) {
        return tableService.move(id, request);
    }

    @PostMapping("/{id}/merge")
    @RequirePerm("TABLE_MANAGE")
    public DiningTableDto merge(@PathVariable Long id, @Valid @RequestBody MergeTableRequest request) {
        return tableService.merge(id, request);
    }

    @PostMapping("/{id}/unmerge")
    @RequirePerm("TABLE_MANAGE")
    public List<DiningTableDto> unmerge(@PathVariable Long id) {
        return tableService.unmerge(id);
    }
}
