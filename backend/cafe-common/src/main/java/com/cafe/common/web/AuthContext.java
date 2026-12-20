package com.cafe.common.web;

import com.cafe.common.error.ApiException;

import java.util.Set;

public record AuthContext(
        Long userId,
        String role,
        Set<String> perms,
        long branchId,
        Long tableId,
        String sessionId
) {
    public static AuthContext anonymous(long branchId) {
        return new AuthContext(null, null, Set.of(), branchId, null, null);
    }

    public boolean isAuthenticated() {
        return userId != null && role != null && !role.isBlank();
    }

    public boolean isGuest() {
        return "GUEST".equals(role);
    }

    public boolean isCustomer() {
        return "CUSTOMER".equals(role);
    }

    public boolean isOwner() {
        return "OWNER".equals(role);
    }

    public boolean hasPerm(String perm) {
        return perms != null && perms.contains(perm);
    }

    public String ownerKey() {
        if (isGuest() && sessionId != null) {
            return "g:" + sessionId;
        }
        if (userId != null) {
            return "u:" + userId;
        }
        throw ApiException.unauthorized("Thiếu thông tin đăng nhập");
    }

    public void requireAuthenticated() {
        if (!isAuthenticated()) {
            throw ApiException.unauthorized("Yêu cầu đăng nhập");
        }
    }

    public void requirePerm(String perm) {
        requireAuthenticated();
        if (!hasPerm(perm)) {
            throw ApiException.forbidden("Thiếu quyền " + perm);
        }
    }

    public void requireAnyRole(String... roles) {
        requireAuthenticated();
        for (String r : roles) {
            if (r.equals(role)) {
                return;
            }
        }
        throw ApiException.forbidden("Vai trò không được phép thực hiện thao tác này");
    }
}

