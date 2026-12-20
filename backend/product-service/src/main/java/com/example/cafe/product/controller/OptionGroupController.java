package com.example.cafe.product.controller;

import com.cafe.common.security.RequirePerm;
import com.example.cafe.product.dto.ProductDtos.AvailabilityRequest;
import com.example.cafe.product.dto.ProductDtos.OptionDto;
import com.example.cafe.product.dto.ProductDtos.OptionGroupDto;
import com.example.cafe.product.dto.ProductDtos.OptionGroupInput;
import com.example.cafe.product.service.OptionGroupService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class OptionGroupController {
    private final OptionGroupService optionGroupService;

    public OptionGroupController(OptionGroupService optionGroupService) {
        this.optionGroupService = optionGroupService;
    }

    @GetMapping("/api/option-groups")
    @RequirePerm({"MENU_MANAGE", "MENU_TOGGLE"})
    public List<OptionGroupDto> list() {
        return optionGroupService.listAll();
    }

    @PostMapping("/api/option-groups")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePerm("MENU_MANAGE")
    public OptionGroupDto create(@Valid @RequestBody OptionGroupInput input) {
        return optionGroupService.create(input);
    }

    @PutMapping("/api/option-groups/{id}")
    @RequirePerm("MENU_MANAGE")
    public OptionGroupDto update(@PathVariable Long id, @Valid @RequestBody OptionGroupInput input) {
        return optionGroupService.update(id, input);
    }

    @DeleteMapping("/api/option-groups/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePerm("MENU_MANAGE")
    public void delete(@PathVariable Long id) {
        optionGroupService.delete(id);
    }

    @PatchMapping("/api/options/{id}/availability")
    @RequirePerm("MENU_TOGGLE")
    public OptionDto toggleOption(@PathVariable Long id, @Valid @RequestBody AvailabilityRequest body) {
        return optionGroupService.toggleOptionAvailability(id, body.available());
    }
}
