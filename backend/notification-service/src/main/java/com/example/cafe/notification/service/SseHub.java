package com.example.cafe.notification.service;

import com.cafe.common.web.AuthContext;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Quản lý kết nối SSE (H7, B5.8):
 * - Mỗi kết nối giữ AuthContext (userId, role, perms, sessionId, tableId) và bộ đếm `id:` tăng dần riêng.
 * - Gửi `: keepalive` mỗi 20 giây.
 * - Hỗ trợ nhiều bản sao qua Redis pub/sub kênh `rt:fanout`, có fallback đẩy trực tiếp trong bộ nhớ khi Redis chưa kết nối.
 */
@Component
public class SseHub {
    private static final Logger log = LoggerFactory.getLogger(SseHub.class);

    public static final String FANOUT_CHANNEL = "rt:fanout";

    public enum TargetType {
        ORDER_NEW,
        ORDER_STATUS,
        KDS_TICKET,
        TABLE_STATUS,
        MENU_AVAILABILITY,
        INVENTORY_ALERT,
        NOTIFICATION,
        ALL
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FanoutMessage(
            String eventName,
            String dataJson,
            TargetType targetType,
            Long userId,
            Long customerId,
            String sessionId,
            Long tableId
    ) {}

    public record Client(SseEmitter emitter, AuthContext user, AtomicLong eventIdSeq) {
        public long nextEventId() {
            return eventIdSeq.incrementAndGet();
        }
    }

    private final CopyOnWriteArrayList<Client> clients = new CopyOnWriteArrayList<>();
    private final ObjectMapper objectMapper;
    private final StringRedisTemplate redisTemplate;

    @Autowired
    public SseHub(ObjectMapper objectMapper,
                  @Autowired(required = false) StringRedisTemplate redisTemplate) {
        this.objectMapper = objectMapper;
        this.redisTemplate = redisTemplate;
    }

    public SseEmitter register(AuthContext user) {
        SseEmitter emitter = new SseEmitter(0L);
        return register(user, emitter);
    }

    SseEmitter register(AuthContext user, SseEmitter emitter) {
        Client client = new Client(emitter, user, new AtomicLong(0));
        clients.add(client);

        Runnable cleanup = () -> clients.remove(client);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());

        try {
            emitter.send(SseEmitter.event().comment("connected"));
        } catch (IOException e) {
            clients.remove(client);
        }
        return emitter;
    }

    // ==================== PUBLISH (REDIS FANOUT + LOCAL FALLBACK) ====================

    public void publishOrderNew(Object data) {
        publish("order.new", data, TargetType.ORDER_NEW, null, null, null, null);
    }

    public void publishOrderStatus(Object data, Long customerId, String sessionId) {
        publish("order.status", data, TargetType.ORDER_STATUS, null, customerId, sessionId, null);
    }

    public void publishKdsTicket(Object data) {
        publish("kds.ticket", data, TargetType.KDS_TICKET, null, null, null, null);
    }

    public void publishTableStatus(Object data, Long tableId, String sessionId) {
        publish("table.status", data, TargetType.TABLE_STATUS, null, null, sessionId, tableId);
    }

    public void publishMenuAvailability(Object data) {
        publish("menu.availability", data, TargetType.MENU_AVAILABILITY, null, null, null, null);
    }

    public void publishInventoryAlert(Object data) {
        publish("inventory.alert", data, TargetType.INVENTORY_ALERT, null, null, null, null);
    }

    public void publishNotification(Long userId, Object data) {
        publish("notification", data, TargetType.NOTIFICATION, userId, null, null, null);
    }

    private void publish(String eventName,
                         Object data,
                         TargetType targetType,
                         Long userId,
                         Long customerId,
                         String sessionId,
                         Long tableId) {
        String dataJson;
        try {
            dataJson = objectMapper.writeValueAsString(data);
        } catch (Exception e) {
            log.error("Failed to serialize SSE event {}", eventName, e);
            return;
        }
        FanoutMessage msg = new FanoutMessage(eventName, dataJson, targetType, userId, customerId, sessionId, tableId);

        if (redisTemplate != null) {
            try {
                String envelopeJson = objectMapper.writeValueAsString(msg);
                Long receivers = redisTemplate.convertAndSend(FANOUT_CHANNEL, envelopeJson);
                if (receivers != null && receivers > 0L) {
                    return;
                }
                log.debug("Redis channel {} has no active subscribers, falling back to local delivery", FANOUT_CHANNEL);
            } catch (Exception e) {
                log.warn("Redis pub/sub publish to {} failed, falling back to local delivery: {}",
                        FANOUT_CHANNEL, e.getMessage());
            }
        }
        deliverLocal(msg);
    }

    /**
     * Nhận bản tin từ Redis pub/sub kênh `rt:fanout` và đẩy tới các kết nối SSE trên bản sao này.
     */
    public void onFanoutMessage(String rawJson) {
        try {
            FanoutMessage msg = objectMapper.readValue(rawJson, FanoutMessage.class);
            if (msg != null && msg.eventName() != null && msg.dataJson() != null) {
                deliverLocal(msg);
            }
        } catch (Exception e) {
            log.warn("Failed to parse fanout message from {}: {}", FANOUT_CHANNEL, e.getMessage());
        }
    }

    public void deliverLocal(FanoutMessage msg) {
        Predicate<AuthContext> filter = predicateFor(msg);
        sendToMatchingRaw(msg.eventName(), msg.dataJson(), filter);
    }

    public void sendToMatching(String eventName, Object data, Predicate<AuthContext> filter) {
        String json;
        try {
            json = objectMapper.writeValueAsString(data);
        } catch (Exception e) {
            log.error("Failed to serialize SSE event {}", eventName, e);
            return;
        }
        sendToMatchingRaw(eventName, json, filter);
    }

    private void sendToMatchingRaw(String eventName, String json, Predicate<AuthContext> filter) {
        for (Client client : clients) {
            if (!filter.test(client.user())) continue;
            String id = String.valueOf(client.nextEventId());
            try {
                client.emitter().send(SseEmitter.event()
                        .id(id)
                        .name(eventName)
                        .data(json));
            } catch (Exception e) {
                clients.remove(client);
                try { client.emitter().complete(); } catch (Exception ignored) {}
            }
        }
    }

    public Set<Long> connectedUserIdsWithPerm(String perm) {
        return clients.stream()
                .map(Client::user)
                .filter(u -> !u.isGuest() && u.userId() != null && u.hasPerm(perm))
                .map(AuthContext::userId)
                .collect(Collectors.toSet());
    }

    public List<Client> getClients() {
        return clients;
    }

    @Scheduled(fixedRateString = "${sse.keepalive-ms:20000}")
    public void sendKeepalive() {
        for (Client client : clients) {
            try {
                client.emitter().send(SseEmitter.event().comment("keepalive"));
            } catch (Exception e) {
                clients.remove(client);
                try { client.emitter().complete(); } catch (Exception ignored) {}
            }
        }
    }

    // ==================== H7 ROUTING PREDICATES ====================

    public static Predicate<AuthContext> predicateFor(FanoutMessage msg) {
        return switch (msg.targetType()) {
            case ORDER_NEW -> forOrderNew();
            case ORDER_STATUS -> forOrderStatus(msg.customerId(), msg.sessionId());
            case KDS_TICKET -> forKdsTicket();
            case TABLE_STATUS -> forTableStatus(msg.tableId(), msg.sessionId());
            case MENU_AVAILABILITY, ALL -> forAll();
            case INVENTORY_ALERT -> forInventoryAlert();
            case NOTIFICATION -> forUser(msg.userId());
        };
    }

    public static Predicate<AuthContext> forOrderNew() {
        return u -> u.hasPerm("ORDER_CONFIRM");
    }

    public static Predicate<AuthContext> forOrderStatus(Long customerId, String sessionId) {
        return u -> u.hasPerm("ORDER_VIEW_ALL")
                || (!u.isGuest() && customerId != null && customerId.equals(u.userId()))
                || (u.isGuest() && sessionId != null && sessionId.equals(u.sessionId()));
    }

    public static Predicate<AuthContext> forKdsTicket() {
        return u -> u.hasPerm("ORDER_KDS");
    }

    public static Predicate<AuthContext> forTableStatus(Long tableId, String sessionId) {
        return u -> u.hasPerm("TABLE_VIEW")
                || (u.isGuest() && ((tableId != null && tableId.equals(u.tableId()))
                || (sessionId != null && sessionId.equals(u.sessionId()))));
    }

    public static Predicate<AuthContext> forAll() {
        return u -> true;
    }

    public static Predicate<AuthContext> forInventoryAlert() {
        return u -> u.hasPerm("INVENTORY_MANAGE");
    }

    public static Predicate<AuthContext> forUser(Long userId) {
        return u -> !u.isGuest() && userId != null && userId.equals(u.userId());
    }
}
