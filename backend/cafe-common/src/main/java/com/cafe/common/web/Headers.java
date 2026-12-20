package com.cafe.common.web;

public final class Headers {
    public static final String USER_ID = "X-User-Id";
    public static final String USER_ROLE = "X-User-Role";
    public static final String USER_PERMS = "X-User-Perms";
    public static final String BRANCH_ID = "X-Branch-Id";
    public static final String TABLE_ID = "X-Table-Id";
    public static final String SESSION_ID = "X-Session-Id";
    public static final String CORRELATION_ID = "X-Correlation-Id";
    public static final String INSTANCE_ID = "X-Instance-Id";
    public static final String INTERNAL_SECRET = "X-Internal-Secret";
    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    public static final String IDEMPOTENT_REPLAY = "Idempotent-Replay";
    public static final String PARTICIPANT_TOKEN = "X-Participant-Token";

    private Headers() {}
}

