package com.example.cafe.user.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.example.cafe.user.dto.Dtos.ApprovalCode;
import com.example.cafe.user.dto.Dtos.ApprovalRequest;
import com.example.cafe.user.dto.Dtos.ApprovalVerifyRequest;
import com.example.cafe.user.entity.UserEntity;
import com.example.cafe.user.event.UserEventPublisher;
import com.example.cafe.user.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Set;

@Service
public class ApprovalService {
    private static final Logger log = LoggerFactory.getLogger(ApprovalService.class);

    public static final String KEY_PREFIX = "approval:";
    public static final Duration TTL = Duration.ofSeconds(300);
    private static final Set<String> VALID_PURPOSES = Set.of("CANCEL_PAID_ORDER", "REFUND");

    public record ApprovalPayload(String purpose, long orderId, long issuerId) {}

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final UserEventPublisher events;
    private final UserRepository users;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public ApprovalService(StringRedisTemplate redis,
                           ObjectMapper objectMapper,
                           UserEventPublisher events,
                           UserRepository users,
                           Clock clock) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.events = events;
        this.users = users;
        this.clock = clock;
    }

    public ApprovalCode issue(ApprovalRequest req, AuthContext actor) {
        if (!VALID_PURPOSES.contains(req.purpose())) {
            throw ApiException.validation("Mục đích xác nhận không hợp lệ: " + req.purpose());
        }
        long issuerId = (actor != null && actor.userId() != null) ? actor.userId() : 0L;
        String value;
        try {
            value = objectMapper.writeValueAsString(new ApprovalPayload(req.purpose(), req.orderId(), issuerId));
        } catch (Exception e) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "Không thể tạo mã xác nhận");
        }

        String code = null;
        for (int i = 0; i < 10; i++) {
            String candidate = String.format("%06d", random.nextInt(1_000_000));
            Boolean ok = redis.opsForValue().setIfAbsent(KEY_PREFIX + candidate, value, TTL);
            if (Boolean.TRUE.equals(ok)) {
                code = candidate;
                break;
            }
        }
        if (code == null) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "Không thể tạo mã xác nhận");
        }

        String expiresAt = TimeUtil.nowVn(clock).plus(TTL).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        String actorName = issuerId > 0
                ? users.findById(issuerId).map(UserEntity::getFullName).orElse(null)
                : null;
        events.publishAudit(
                actor,
                actorName,
                "APPROVAL_ISSUED",
                "ORDER",
                String.valueOf(req.orderId()),
                null,
                Map.of("purpose", req.purpose(), "orderId", req.orderId(), "issuerId", issuerId),
                null);
        log.info("Issued approval for purpose={} orderId={} issuerId={}", req.purpose(), req.orderId(), issuerId);
        return new ApprovalCode(code, req.purpose(), req.orderId(), expiresAt);
    }

    public void consume(ApprovalVerifyRequest req) {
        String key = KEY_PREFIX + req.code().trim();
        String val = redis.opsForValue().getAndDelete(key);
        if (val == null) {
            throw new ApiException(ErrorCode.APPROVAL_INVALID, "Mã xác nhận không hợp lệ, đã hết hạn hoặc đã sử dụng");
        }
        try {
            ApprovalPayload payload = objectMapper.readValue(val, ApprovalPayload.class);
            if (!req.purpose().equals(payload.purpose()) || payload.orderId() != req.orderId()) {
                throw new ApiException(ErrorCode.APPROVAL_INVALID, "Mã xác nhận không khớp mục đích hoặc đơn hàng");
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(ErrorCode.APPROVAL_INVALID, "Mã xác nhận không hợp lệ, đã hết hạn hoặc đã sử dụng");
        }
    }
}
