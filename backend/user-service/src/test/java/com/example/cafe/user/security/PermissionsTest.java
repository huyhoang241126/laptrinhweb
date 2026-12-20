package com.example.cafe.user.security;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PermissionsTest {

    @Test
    void ownerHasAllDefinedPermissions() {
        Map<String, Set<String>> defaults = Permissions.defaults();
        assertEquals(28, Permissions.DESCRIPTIONS.size());
        assertEquals(Permissions.DESCRIPTIONS.keySet(), defaults.get("OWNER"));
    }

    @Test
    void staffRolesMatchH2Matrix() {
        Map<String, Set<String>> defaults = Permissions.defaults();

        assertTrue(defaults.get("WAITER").containsAll(Set.of(
                "MENU_TOGGLE", "ORDER_VIEW_ALL", "ORDER_HANDOVER", "TABLE_VIEW", "HR_SELF",
                "ORDER_POS_CREATE", "ORDER_CONFIRM", "TABLE_MANAGE", "RESERVATION_MANAGE")));
        assertFalse(defaults.get("WAITER").contains("ORDER_KDS"));
        assertFalse(defaults.get("WAITER").contains("PAYMENT_TAKE"));
        assertFalse(defaults.get("WAITER").contains("MENU_MANAGE"));

        assertTrue(defaults.get("BARISTA").containsAll(Set.of(
                "MENU_TOGGLE", "ORDER_VIEW_ALL", "ORDER_HANDOVER", "TABLE_VIEW", "HR_SELF", "ORDER_KDS")));
        assertFalse(defaults.get("BARISTA").contains("ORDER_CONFIRM"));
        assertFalse(defaults.get("BARISTA").contains("PAYMENT_TAKE"));

        assertTrue(defaults.get("CASHIER").containsAll(Set.of(
                "MENU_TOGGLE", "ORDER_VIEW_ALL", "ORDER_HANDOVER", "TABLE_VIEW", "HR_SELF",
                "ORDER_POS_CREATE", "ORDER_CONFIRM", "TABLE_MANAGE", "RESERVATION_MANAGE",
                "PAYMENT_TAKE", "SHIFT_OPERATE", "CASH_DRAWER_OPEN")));
        assertFalse(defaults.get("CASHIER").contains("APPROVAL_ISSUE"));

        assertTrue(defaults.get("SHIFT_MANAGER").containsAll(Set.of(
                "ORDER_KDS", "PAYMENT_TAKE", "REFUND_EXECUTE", "APPROVAL_ISSUE",
                "SHIFT_VIEW_ALL", "SCHEDULE_MANAGE", "REVIEW_MODERATE")));
        assertFalse(defaults.get("SHIFT_MANAGER").contains("CONFIG_MANAGE"));
        assertFalse(defaults.get("SHIFT_MANAGER").contains("STAFF_MANAGE"));
    }
}
