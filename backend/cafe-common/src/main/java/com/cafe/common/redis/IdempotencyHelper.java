package com.cafe.common.redis;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;

/**
 * Trợ giúp Idempotency trên Redis theo H5.6 & B8: khoá idem:{userKey}:{key}, TTL 24 giờ.
 */
public class IdempotencyHelper {

    public static final Duration TTL = Duration.ofHours(24);
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public IdempotencyHelper(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    public record StoredRecord(String hash, String status, int httpStatus, String bodyJson) {}

    public record AcquireResult(boolean replay, int httpStatus, String bodyJson, String redisKey, String bodyHash) {}

    public AcquireResult acquire(String userKey, String idempotencyKey, Object requestBody) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw ApiException.validation("Thiếu header Idempotency-Key");
        }
        String redisKey = "idem:" + userKey + ":" + idempotencyKey.trim();
        String hash = sha256(requestBody);
        try {
            StoredRecord pending = new StoredRecord(hash, "IN_PROGRESS", 0, null);
            Boolean acquired = redis.opsForValue().setIfAbsent(redisKey, objectMapper.writeValueAsString(pending), TTL);
            if (Boolean.TRUE.equals(acquired)) {
                return new AcquireResult(false, 0, null, redisKey, hash);
            }
            String existingRaw = redis.opsForValue().get(redisKey);
            if (existingRaw == null) {
                throw new ApiException(ErrorCode.CONFLICT, "Yêu cầu trùng khoá đang được xử lý");
            }
            StoredRecord existing = objectMapper.readValue(existingRaw, StoredRecord.class);
            if (!hash.equals(existing.hash())) {
                throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED,
                        "Idempotency-Key đã được dùng với nội dung yêu cầu khác");
            }
            if ("DONE".equals(existing.status())) {
                return new AcquireResult(true, existing.httpStatus(), existing.bodyJson(), redisKey, hash);
            }
            throw new ApiException(ErrorCode.CONFLICT, "Yêu cầu cùng Idempotency-Key đang được xử lý");
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw ApiException.serviceUnavailable("Không thể kiểm tra Idempotency-Key trên Redis");
        }
    }

    public void complete(String redisKey, String bodyHash, int httpStatus, Object responseBody) {
        try {
            String bodyJson = objectMapper.writeValueAsString(responseBody);
            StoredRecord done = new StoredRecord(bodyHash, "DONE", httpStatus, bodyJson);
            redis.opsForValue().set(redisKey, objectMapper.writeValueAsString(done), TTL);
        } catch (Exception ignored) {
            // Best-effort save after commit
        }
    }

    public void release(String redisKey) {
        try {
            redis.delete(redisKey);
        } catch (Exception ignored) {
        }
    }

    public String sha256(Object body) {
        try {
            String json = body == null ? "" : objectMapper.writeValueAsString(body);
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(json.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Cannot hash request body", e);
        }
    }
}

