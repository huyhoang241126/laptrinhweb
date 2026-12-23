package com.example.cafe.order.service;

import com.example.cafe.order.dto.GroupOrderDtos.GroupOrder;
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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Quản lý kết nối SSE cho đơn nhóm (/api/group-orders/{code}/stream, sự kiện group-order.updated).
 * Đồng bộ đa bản sao qua Redis pub/sub kênh `rt:group`, fallback đẩy trực tiếp RAM khi chưa có subscriber.
 */
@Component
public class GroupOrderSseHub {
    private static final Logger log = LoggerFactory.getLogger(GroupOrderSseHub.class);

    public static final String PUBSUB_CHANNEL = "rt:group";
    public static final String EVENT_NAME = "group-order.updated";

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GroupFanoutMessage(String code, String dataJson) {}

    public record Client(String code, SseEmitter emitter, AtomicLong eventIdSeq) {
        public long nextEventId() {
            return eventIdSeq.incrementAndGet();
        }
    }

    private final CopyOnWriteArrayList<Client> clients = new CopyOnWriteArrayList<>();
    private final ObjectMapper objectMapper;
    private final StringRedisTemplate redisTemplate;

    @Autowired
    public GroupOrderSseHub(ObjectMapper objectMapper,
                            @Autowired(required = false) StringRedisTemplate redisTemplate) {
        this.objectMapper = objectMapper;
        this.redisTemplate = redisTemplate;
    }

    public SseEmitter subscribe(String code) {
        return subscribe(code, new SseEmitter(0L));
    }

    SseEmitter subscribe(String code, SseEmitter emitter) {
        Client client = new Client(code, emitter, new AtomicLong(0));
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

    public void publish(GroupOrder group) {
        if (group == null || group.code() == null) {
            return;
        }
        String dataJson;
        try {
            dataJson = objectMapper.writeValueAsString(group);
        } catch (Exception e) {
            log.error("Failed to serialize group order {} for SSE", group.code(), e);
            return;
        }
        GroupFanoutMessage msg = new GroupFanoutMessage(group.code(), dataJson);

        if (redisTemplate != null) {
            try {
                String envelopeJson = objectMapper.writeValueAsString(msg);
                Long receivers = redisTemplate.convertAndSend(PUBSUB_CHANNEL, envelopeJson);
                if (receivers != null && receivers > 0L) {
                    return;
                }
                log.debug("Redis channel {} has no active subscribers, falling back to local delivery", PUBSUB_CHANNEL);
            } catch (Exception e) {
                log.warn("Redis pub/sub publish to {} failed, falling back to local delivery: {}",
                        PUBSUB_CHANNEL, e.getMessage());
            }
        }
        deliverLocal(msg.code(), msg.dataJson());
    }

    public void onPubSubMessage(String rawJson) {
        try {
            GroupFanoutMessage msg = objectMapper.readValue(rawJson, GroupFanoutMessage.class);
            if (msg != null && msg.code() != null && msg.dataJson() != null) {
                deliverLocal(msg.code(), msg.dataJson());
            }
        } catch (Exception e) {
            log.warn("Failed to parse pub/sub message from {}: {}", PUBSUB_CHANNEL, e.getMessage());
        }
    }

    public void deliverLocal(String code, String dataJson) {
        for (Client client : clients) {
            if (!code.equals(client.code())) continue;
            String id = String.valueOf(client.nextEventId());
            try {
                client.emitter().send(SseEmitter.event()
                        .id(id)
                        .name(EVENT_NAME)
                        .data(dataJson));
            } catch (Exception e) {
                clients.remove(client);
                try {
                    client.emitter().complete();
                } catch (Exception ignored) {
                }
            }
        }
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
                try {
                    client.emitter().complete();
                } catch (Exception ignored) {
                }
            }
        }
    }
}
