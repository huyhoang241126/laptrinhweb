package com.example.cafe.order.controller;

import com.cafe.common.redis.IdempotencyHelper;
import com.cafe.common.security.RequireRole;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.Headers;
import com.example.cafe.order.dto.CartDtos.CartLineInput;
import com.example.cafe.order.dto.GroupOrderDtos.*;
import com.example.cafe.order.dto.OrderDtos.OrderDto;
import com.example.cafe.order.service.GroupOrderService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/group-orders")
public class GroupOrderController {
    public static final String PARTICIPANT_TOKEN_HEADER = "X-Participant-Token";

    private final GroupOrderService groupOrderService;
    private final IdempotencyHelper idempotencyHelper;
    private final ObjectMapper objectMapper;

    public GroupOrderController(GroupOrderService groupOrderService,
                                IdempotencyHelper idempotencyHelper,
                                ObjectMapper objectMapper) {
        this.groupOrderService = groupOrderService;
        this.idempotencyHelper = idempotencyHelper;
        this.objectMapper = objectMapper;
    }

    @PostMapping
    @RequireRole({"CUSTOMER", "GUEST"})
    public ResponseEntity<GroupOrder> create(AuthContext user,
                                             @Valid @RequestBody CreateGroupOrderRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(groupOrderService.create(user, req));
    }

    @GetMapping("/{code}")
    public GroupOrder get(@PathVariable String code) {
        return groupOrderService.get(code);
    }

    @PostMapping("/{code}/join")
    public JoinGroupOrderResponse join(@PathVariable String code,
                                       @Valid @RequestBody JoinGroupOrderRequest req) {
        return groupOrderService.join(code, req);
    }

    @PutMapping("/{code}/items")
    public GroupOrder putItem(
            @PathVariable String code,
            @RequestHeader(value = PARTICIPANT_TOKEN_HEADER, required = false) String participantToken,
            AuthContext user,
            @Valid @RequestBody CartLineInput req
    ) {
        return groupOrderService.putItem(code, participantToken, user, req);
    }

    @DeleteMapping("/{code}/items/{itemKey}")
    public GroupOrder deleteItem(
            @PathVariable String code,
            @PathVariable String itemKey,
            @RequestHeader(value = PARTICIPANT_TOKEN_HEADER, required = false) String participantToken,
            AuthContext user
    ) {
        return groupOrderService.deleteItem(code, itemKey, participantToken, user);
    }

    @PostMapping("/{code}/lock")
    @RequireRole({"CUSTOMER", "GUEST"})
    public GroupOrder lock(AuthContext user, @PathVariable String code) {
        return groupOrderService.lock(user, code);
    }

    @PostMapping("/{code}/checkout")
    @RequireRole({"CUSTOMER", "GUEST"})
    public ResponseEntity<OrderDto> checkout(
            AuthContext user,
            @PathVariable String code,
            @RequestHeader(value = Headers.IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @RequestBody(required = false) CheckoutGroupOrderRequest req
    ) throws Exception {
        Map<String, Object> bodyToHash = new LinkedHashMap<>();
        bodyToHash.put("code", code);
        bodyToHash.put("req", req);

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            IdempotencyHelper.AcquireResult acq = idempotencyHelper.acquire(user.ownerKey(), idempotencyKey, bodyToHash);
            if (acq.replay()) {
                OrderDto body = objectMapper.readValue(acq.bodyJson(), OrderDto.class);
                return ResponseEntity.status(acq.httpStatus())
                        .header(Headers.IDEMPOTENT_REPLAY, "true")
                        .body(body);
            }
            try {
                OrderDto created = groupOrderService.checkout(user, code, req);
                idempotencyHelper.complete(acq.redisKey(), acq.bodyHash(), HttpStatus.CREATED.value(), created);
                return ResponseEntity.status(HttpStatus.CREATED).body(created);
            } catch (RuntimeException ex) {
                idempotencyHelper.release(acq.redisKey());
                throw ex;
            }
        }
        OrderDto created = groupOrderService.checkout(user, code, req);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping(value = "/{code}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable String code) {
        return groupOrderService.stream(code);
    }
}
