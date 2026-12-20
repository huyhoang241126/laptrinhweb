package com.example.cafe.user.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.example.cafe.user.dto.Dtos.StaffAccount;
import com.example.cafe.user.dto.Dtos.StaffCreateRequest;
import com.example.cafe.user.dto.Dtos.StaffUpdateRequest;
import com.example.cafe.user.entity.UserEntity;
import com.example.cafe.user.event.UserEventPublisher;
import com.example.cafe.user.repository.UserRepository;
import com.example.cafe.user.security.Permissions;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class StaffService {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final UserEventPublisher events;
    private final Clock clock;

    public StaffService(UserRepository users, PasswordEncoder encoder, UserEventPublisher events, Clock clock) {
        this.users = users;
        this.encoder = encoder;
        this.events = events;
        this.clock = clock;
    }

    public PageResponse<StaffAccount> list(String role, Boolean active, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<UserEntity> all = users.findByRoleInOrderByIdAsc(Permissions.STAFF_ROLES).stream()
                .filter(u -> role == null || role.isBlank() || role.equals(u.getRole()))
                .filter(u -> active == null || active.equals(u.isActive()))
                .toList();
        int total = all.size();
        int from = Math.min(safePage * safeSize, total);
        int to = Math.min(from + safeSize, total);
        List<StaffAccount> content = all.subList(from, to).stream().map(this::toDto).toList();
        return PageResponse.of(content, safePage, safeSize, total);
    }

    @Transactional
    public StaffAccount create(StaffCreateRequest req, long branchId, AuthContext actor) {
        if (!Permissions.STAFF_ROLES.contains(req.role())) {
            throw ApiException.validation("Vai trò nhân viên chỉ được phép: " + String.join(", ", Permissions.STAFF_ROLES));
        }
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ApiException(ErrorCode.EMAIL_TAKEN, "Email đã được sử dụng");
        }
        String phone = req.phone() == null || req.phone().isBlank() ? null : req.phone().trim();
        if (phone != null && users.existsByPhone(phone)) {
            throw new ApiException(ErrorCode.PHONE_TAKEN, "Số điện thoại đã được sử dụng");
        }
        UserEntity u = new UserEntity();
        u.setFullName(req.fullName().trim());
        u.setEmail(email);
        u.setPhone(phone);
        u.setPasswordHash(encoder.encode(req.password()));
        u.setRole(req.role());
        u.setStatus("ACTIVE");
        u.setHourlyRate(req.hourlyRate());
        u.setBranchId(branchId);
        UserEntity saved = users.save(u);
        events.publishStaffChanged(saved);
        events.publishAudit(actor, resolveActorName(actor), "STAFF_CHANGE", "USER",
                String.valueOf(saved.getId()), null, snapshot(saved), null);
        return toDto(saved);
    }

    @Transactional
    public StaffAccount update(long id, StaffUpdateRequest req, AuthContext actor) {
        UserEntity u = users.findById(id)
                .filter(x -> Permissions.STAFF_ROLES.contains(x.getRole()))
                .orElseThrow(ApiException::notFound);
        Map<String, Object> before = snapshot(u);

        if (req.fullName() != null && !req.fullName().isBlank()) {
            u.setFullName(req.fullName().trim());
        }
        if (req.phone() != null) {
            String phone = req.phone().isBlank() ? null : req.phone().trim();
            if (phone != null && !phone.equals(u.getPhone()) && users.existsByPhone(phone)) {
                throw new ApiException(ErrorCode.PHONE_TAKEN, "Số điện thoại đã được sử dụng");
            }
            u.setPhone(phone);
        }
        if (req.role() != null && !req.role().isBlank()) {
            if (!Permissions.STAFF_ROLES.contains(req.role())) {
                throw ApiException.validation("Vai trò nhân viên chỉ được phép: " + String.join(", ", Permissions.STAFF_ROLES));
            }
            u.setRole(req.role());
        }
        if (req.active() != null) {
            u.setStatus(req.active() ? "ACTIVE" : "LOCKED");
        }
        if (req.hourlyRate() != null) {
            u.setHourlyRate(req.hourlyRate());
        }
        if (req.password() != null && !req.password().isBlank()) {
            u.setPasswordHash(encoder.encode(req.password()));
        }
        UserEntity saved = users.save(u);
        events.publishStaffChanged(saved);
        events.publishAudit(actor, resolveActorName(actor), "STAFF_CHANGE", "USER",
                String.valueOf(saved.getId()), before, snapshot(saved), null);
        return toDto(saved);
    }

    private String resolveActorName(AuthContext actor) {
        if (actor == null || actor.userId() == null) {
            return null;
        }
        return users.findById(actor.userId()).map(UserEntity::getFullName).orElse(null);
    }

    private Map<String, Object> snapshot(UserEntity u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fullName", u.getFullName());
        m.put("role", u.getRole());
        m.put("active", u.isActive());
        m.put("hourlyRate", u.getHourlyRate());
        m.put("branchId", u.getBranchId());
        return m;
    }

    private StaffAccount toDto(UserEntity u) {
        Instant created = u.getCreatedAt() == null ? clock.instant() : u.getCreatedAt();
        String createdAt = TimeUtil.toVn(created).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        return new StaffAccount(u.getId(), u.getFullName(), u.getEmail(), u.getPhone(),
                u.getRole(), u.isActive(), u.getHourlyRate(), createdAt);
    }
}
