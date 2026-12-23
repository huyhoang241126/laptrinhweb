package com.cafe.common.error;

/**
 * 11 lý do từ chối voucher theo H3 (dùng chung cho marketing-service và order-service).
 */
public enum VoucherRejectReason {
    NOT_FOUND,
    INACTIVE,
    NOT_STARTED,
    EXPIRED,
    MIN_ORDER,
    TIME_WINDOW,
    WEEKDAY,
    CHANNEL,
    TIER,
    USED_UP,
    USER_LIMIT
}

