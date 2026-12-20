package com.example.cafe.user.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.web.AuthContext;
import com.example.cafe.user.config.CacheConfig;
import com.example.cafe.user.dto.Dtos.PermissionInfo;
import com.example.cafe.user.dto.Dtos.RolePermissions;
import com.example.cafe.user.entity.UserEntity;
import com.example.cafe.user.event.UserEventPublisher;
import com.example.cafe.user.repository.UserRepository;
import com.example.cafe.user.security.Permissions;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class RoleService {
    private static final Set<String> LOCKED = Set.of("OWNER", "GUEST", "CUSTOMER");

    private final JdbcTemplate jdbc;
    private final UserEventPublisher events;
    private final UserRepository users;

    public RoleService(JdbcTemplate jdbc, UserEventPublisher events, UserRepository users) {
        this.jdbc = jdbc;
        this.events = events;
        this.users = users;
    }

    @Cacheable(cacheNames = CacheConfig.ROLE_PERMS_CACHE, key = "#role")
    public List<String> permsOf(String role) {
        if ("GUEST".equals(role) || "CUSTOMER".equals(role)) {
            return List.of();
        }
        return jdbc.queryForList(
                "SELECT permission FROM role_permissions WHERE role = ? ORDER BY permission",
                String.class, role);
    }

    public List<PermissionInfo> permissions() {
        return jdbc.query("SELECT code, description FROM permissions ORDER BY code",
                (rs, i) -> new PermissionInfo(rs.getString(1), rs.getString(2)));
    }

    public List<RolePermissions> roles() {
        List<RolePermissions> out = new ArrayList<>();
        for (String r : Permissions.ALL_ROLES) {
            out.add(new RolePermissions(r, permsOf(r)));
        }
        return out;
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.ROLE_PERMS_CACHE, key = "#role")
    public RolePermissions update(String role, List<String> perms, AuthContext actor) {
        if (!Permissions.ALL_ROLES.contains(role)) {
            throw ApiException.validation("Vai trò không tồn tại: " + role);
        }
        if (LOCKED.contains(role)) {
            throw new ApiException(ErrorCode.PERMISSION_DENIED, "Không được sửa quyền vai trò " + role);
        }
        Set<String> valid = Permissions.DESCRIPTIONS.keySet();
        Set<String> clean = new TreeSet<>();
        for (String p : perms) {
            if (!valid.contains(p)) {
                throw ApiException.validation("Quyền không hợp lệ: " + p);
            }
            clean.add(p);
        }
        List<String> before = jdbc.queryForList(
                "SELECT permission FROM role_permissions WHERE role = ? ORDER BY permission",
                String.class, role);
        jdbc.update("DELETE FROM role_permissions WHERE role = ?", role);
        for (String p : clean) {
            jdbc.update("INSERT INTO role_permissions(role, permission) VALUES (?, ?)", role, p);
        }
        List<String> after = new ArrayList<>(clean);
        String actorName = (actor != null && actor.userId() != null)
                ? users.findById(actor.userId()).map(UserEntity::getFullName).orElse(null)
                : null;
        events.publishAudit(
                actor,
                actorName,
                "PERMISSION_CHANGE",
                "ROLE",
                role,
                Map.of("permissions", before),
                Map.of("permissions", after),
                null);
        return new RolePermissions(role, after);
    }
}
