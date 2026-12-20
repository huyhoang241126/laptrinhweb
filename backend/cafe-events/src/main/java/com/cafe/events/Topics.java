package com.cafe.events;

import java.util.List;

/**
 * Hằng số 10 topic nghiệp vụ Kafka (B9). Mọi topic đều có bản .DLT đi kèm.
 */
public final class Topics {

    public static final String ORDER_EVENTS = "order.events";
    public static final String PAYMENT_EVENTS = "payment.events";
    public static final String INVENTORY_EVENTS = "inventory.events";
    public static final String TABLE_EVENTS = "table.events";
    public static final String MENU_EVENTS = "menu.events";
    public static final String USER_EVENTS = "user.events";
    public static final String REVIEW_EVENTS = "review.events";
    public static final String CAMPAIGN_EVENTS = "campaign.events";
    public static final String HR_EVENTS = "hr.events";
    public static final String AUDIT_EVENTS = "audit.events";

    public static final List<String> ALL_TOPICS = List.of(
            ORDER_EVENTS,
            PAYMENT_EVENTS,
            INVENTORY_EVENTS,
            TABLE_EVENTS,
            MENU_EVENTS,
            USER_EVENTS,
            REVIEW_EVENTS,
            CAMPAIGN_EVENTS,
            HR_EVENTS,
            AUDIT_EVENTS
    );

    private Topics() {}

    public static String dlt(String topic) {
        return topic + ".DLT";
    }
}

