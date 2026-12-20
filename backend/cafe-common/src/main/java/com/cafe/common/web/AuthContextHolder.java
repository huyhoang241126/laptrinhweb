package com.cafe.common.web;

public final class AuthContextHolder {

    private static final ThreadLocal<AuthContext> HOLDER = new ThreadLocal<>();

    private AuthContextHolder() {}

    public static void set(AuthContext context) {
        HOLDER.set(context);
    }

    public static AuthContext get() {
        AuthContext ctx = HOLDER.get();
        return ctx == null ? AuthContext.anonymous(1L) : ctx;
    }

    public static void clear() {
        HOLDER.remove();
    }
}

