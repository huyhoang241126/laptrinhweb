package com.example.cafe.user.controller;

import com.cafe.common.error.ApiException;
import com.example.cafe.user.dto.Dtos.ApprovalVerifyRequest;
import com.example.cafe.user.entity.UserEntity;
import com.example.cafe.user.repository.UserRepository;
import com.example.cafe.user.security.Permissions;
import com.example.cafe.user.service.ApprovalService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/internal")
public class InternalController {
    public record InternalUser(long id, String fullName, String email, String phone, String role, boolean active, long branchId) {}
    public record InternalPhoneUser(long id, String fullName, String phone) {}
    public record UserIdsResponse(List<Long> userIds) {}
    public record StaffProfile(long id, String fullName, String email, String phone, String role, Long hourlyRate, boolean active, long branchId) {}

    private final ApprovalService approvals;
    private final UserRepository users;
    private final JdbcTemplate jdbc;

    public InternalController(ApprovalService approvals, UserRepository users, JdbcTemplate jdbc) {
        this.approvals = approvals;
        this.users = users;
        this.jdbc = jdbc;
    }

    @PostMapping("/approvals/consume")
    public ResponseEntity<Void> consumeApproval(@Valid @RequestBody ApprovalVerifyRequest req) {
        approvals.consume(req);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/users/{id}")
    public InternalUser getUser(@PathVariable long id) {
        UserEntity u = users.findById(id).orElseThrow(ApiException::notFound);
        return new InternalUser(u.getId(), u.getFullName(), u.getEmail(), u.getPhone(), u.getRole(), u.isActive(), u.getBranchId());
    }

    @GetMapping("/users/by-phone")
    public InternalPhoneUser getUserByPhone(@RequestParam String phone) {
        UserEntity u = users.findByPhone(phone.trim()).orElseThrow(ApiException::notFound);
        return new InternalPhoneUser(u.getId(), u.getFullName(), u.getPhone());
    }

    @GetMapping("/users/by-permission")
    public UserIdsResponse getUserIdsByPermission(@RequestParam String perm) {
        List<Long> ids = jdbc.queryForList(
                "SELECT u.id FROM users u JOIN role_permissions rp ON u.role = rp.role " +
                "WHERE rp.permission = ? AND u.status = 'ACTIVE' ORDER BY u.id",
                Long.class, perm);
        return new UserIdsResponse(ids);
    }

    @GetMapping("/users/staff")
    public List<StaffProfile> listStaff() {
        return users.findByRoleInOrderByIdAsc(Permissions.STAFF_ROLES).stream()
                .map(u -> new StaffProfile(
                        u.getId(), u.getFullName(), u.getEmail(), u.getPhone(),
                        u.getRole(), u.getHourlyRate(), u.isActive(), u.getBranchId()))
                .toList();
    }
}
