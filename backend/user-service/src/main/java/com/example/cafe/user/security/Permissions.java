package com.example.cafe.user.security;

import java.util.*;

/** Bảng quyền mặc định H2 (seed vào DB). */
public final class Permissions {
    private Permissions() {}

    public static final List<String> STAFF_ROLES = List.of("WAITER", "BARISTA", "CASHIER", "SHIFT_MANAGER");
    public static final List<String> ALL_ROLES = List.of("GUEST", "CUSTOMER", "WAITER", "BARISTA", "CASHIER", "SHIFT_MANAGER", "OWNER");

    public static final Map<String, String> DESCRIPTIONS = new LinkedHashMap<>();
    static {
        String[][] d = {
            {"MENU_TOGGLE", "Bật/tắt món và lựa chọn"}, {"MENU_MANAGE", "Quản lý thực đơn"},
            {"ORDER_VIEW_ALL", "Xem mọi đơn hàng"}, {"ORDER_POS_CREATE", "Tạo đơn tại quầy (POS)"},
            {"ORDER_CONFIRM", "Xác nhận/từ chối/huỷ đơn"}, {"ORDER_KDS", "Dùng màn hình bếp (KDS)"},
            {"ORDER_HANDOVER", "Giao đơn / hoàn tất đơn"}, {"TABLE_VIEW", "Xem sơ đồ bàn"},
            {"TABLE_MANAGE", "Vận hành bàn"}, {"PAYMENT_TAKE", "Thu tiền"},
            {"REFUND_EXECUTE", "Thực hiện hoàn tiền"}, {"APPROVAL_ISSUE", "Cấp mã xác nhận"},
            {"SHIFT_OPERATE", "Mở/đóng ca tiền mặt"}, {"SHIFT_VIEW_ALL", "Xem mọi ca"},
            {"CASH_DRAWER_OPEN", "Mở ngăn kéo tiền"}, {"INVENTORY_MANAGE", "Quản lý kho"},
            {"REPORT_VIEW", "Xem báo cáo"}, {"REPORT_FINANCE", "Xem báo cáo tài chính"},
            {"HR_MANAGE", "Quản lý nhân sự"}, {"HR_SELF", "Xem thông tin nhân sự cá nhân"},
            {"SCHEDULE_MANAGE", "Quản lý lịch làm"}, {"STAFF_MANAGE", "Quản lý tài khoản nhân viên"},
            {"AUDIT_VIEW", "Xem nhật ký"}, {"CRM_MANAGE", "Quản lý khách hàng"},
            {"VOUCHER_MANAGE", "Quản lý voucher"}, {"REVIEW_MODERATE", "Kiểm duyệt đánh giá"},
            {"CONFIG_MANAGE", "Cấu hình hệ thống"}, {"RESERVATION_MANAGE", "Quản lý đặt bàn"}};
        for (String[] x : d) DESCRIPTIONS.put(x[0], x[1]);
    }

    public static Map<String, Set<String>> defaults() {
        Map<String, Set<String>> m = new LinkedHashMap<>();
        for (String r : STAFF_ROLES) m.put(r, new LinkedHashSet<>());
        m.put("OWNER", new LinkedHashSet<>());
        add(m, List.of("MENU_TOGGLE", "ORDER_VIEW_ALL", "ORDER_HANDOVER", "TABLE_VIEW", "HR_SELF"), "WAITER", "BARISTA", "CASHIER", "SHIFT_MANAGER", "OWNER");
        add(m, List.of("MENU_MANAGE", "INVENTORY_MANAGE", "REPORT_VIEW", "REPORT_FINANCE", "HR_MANAGE", "STAFF_MANAGE",
                "AUDIT_VIEW", "CRM_MANAGE", "VOUCHER_MANAGE", "CONFIG_MANAGE"), "OWNER");
        add(m, List.of("ORDER_POS_CREATE", "ORDER_CONFIRM", "TABLE_MANAGE", "RESERVATION_MANAGE"), "WAITER", "CASHIER", "SHIFT_MANAGER", "OWNER");
        add(m, List.of("ORDER_KDS"), "BARISTA", "SHIFT_MANAGER", "OWNER");
        add(m, List.of("PAYMENT_TAKE", "SHIFT_OPERATE", "CASH_DRAWER_OPEN"), "CASHIER", "SHIFT_MANAGER", "OWNER");
        add(m, List.of("REFUND_EXECUTE", "APPROVAL_ISSUE", "SHIFT_VIEW_ALL", "SCHEDULE_MANAGE", "REVIEW_MODERATE"), "SHIFT_MANAGER", "OWNER");
        return m;
    }

    private static void add(Map<String, Set<String>> m, List<String> perms, String... roles) {
        for (String r : roles) m.get(r).addAll(perms);
    }
}
