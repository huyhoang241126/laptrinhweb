package com.example.cafe.user.controller;

import com.cafe.common.security.RequirePerm;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.example.cafe.user.dto.Dtos.*;
import com.example.cafe.user.service.RoleService;
import com.example.cafe.user.service.StaffService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final StaffService staff;
    private final RoleService roles;

    public AdminController(StaffService staff, RoleService roles) {
        this.staff = staff;
        this.roles = roles;
    }

    @RequirePerm("STAFF_MANAGE")
    @GetMapping("/staff")
    public PageResponse<StaffAccount> listStaff(@RequestParam(required = false) String role,
                                                @RequestParam(required = false) Boolean active,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        return staff.list(role, active, page, size);
    }

    @RequirePerm("STAFF_MANAGE")
    @PostMapping("/staff")
    public ResponseEntity<StaffAccount> createStaff(AuthContext user, @Valid @RequestBody StaffCreateRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(staff.create(req, user.branchId(), user));
    }

    @RequirePerm("STAFF_MANAGE")
    @PutMapping("/staff/{id}")
    public StaffAccount updateStaff(AuthContext user, @PathVariable long id, @Valid @RequestBody StaffUpdateRequest req) {
        return staff.update(id, req, user);
    }

    @RequirePerm("CONFIG_MANAGE")
    @GetMapping("/permissions")
    public List<PermissionInfo> listPermissions() {
        return roles.permissions();
    }

    @RequirePerm("CONFIG_MANAGE")
    @GetMapping("/roles")
    public List<RolePermissions> listRoles() {
        return roles.roles();
    }

    @RequirePerm("CONFIG_MANAGE")
    @PutMapping("/roles/{role}/permissions")
    public RolePermissions updateRolePermissions(AuthContext user,
                                                 @PathVariable String role,
                                                 @Valid @RequestBody RolePermissionsRequest req) {
        return roles.update(role, req.permissions(), user);
    }
}
