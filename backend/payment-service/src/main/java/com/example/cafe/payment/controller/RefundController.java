package com.example.cafe.payment.controller;

import com.cafe.common.redis.IdempotencyHelper;
import com.cafe.common.security.RequirePerm;
import com.cafe.common.security.RequireRole;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.Headers;
import com.cafe.common.web.PageResponse;
import com.example.cafe.payment.dto.PaymentDtos.*;
import com.example.cafe.payment.service.RefundService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/refunds")
public class RefundController {
    private final RefundService refundService;
    private final IdempotencyHelper idempotencyHelper;
    private final ObjectMapper objectMapper;

    public RefundController(RefundService refundService,
                            IdempotencyHelper idempotencyHelper,
                            ObjectMapper objectMapper) {
        this.refundService = refundService;
        this.idempotencyHelper = idempotencyHelper;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/request")
    @RequireRole("CUSTOMER")
    public RefundDto requestRefund(AuthContext user, @Valid @RequestBody RefundCustomerRequest req) {
        return refundService.requestRefund(user, req);
    }

    @GetMapping("/mine")
    @RequireRole("CUSTOMER")
    public List<RefundDto> listMyRefunds(AuthContext user) {
        return refundService.listMyRefunds(user);
    }

    @GetMapping
    @RequirePerm("REFUND_EXECUTE")
    public PageResponse<RefundDto> listRefunds(
            AuthContext user,
            @RequestParam(required = false) RefundStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return refundService.listRefunds(user, status, page, size);
    }

    @PostMapping
    @RequirePerm("PAYMENT_TAKE")
    public ResponseEntity<RefundDto> executeDirectRefund(
            AuthContext user,
            @RequestHeader(value = Headers.IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @Valid @RequestBody RefundDirectRequest req
    ) throws Exception {
        Map<String, Object> bodyToHash = new LinkedHashMap<>();
        bodyToHash.put("orderId", req.orderId());
        bodyToHash.put("amount", req.amount());
        bodyToHash.put("reason", req.reason());

        IdempotencyHelper.AcquireResult acq = idempotencyHelper.acquire(user.ownerKey(), idempotencyKey, bodyToHash);
        if (acq.replay()) {
            RefundDto body = objectMapper.readValue(acq.bodyJson(), RefundDto.class);
            return ResponseEntity.status(acq.httpStatus())
                    .header(Headers.IDEMPOTENT_REPLAY, "true")
                    .body(body);
        }

        try {
            RefundDto result = refundService.executeDirectRefund(user, req);
            idempotencyHelper.complete(acq.redisKey(), acq.bodyHash(), 200, result);
            return ResponseEntity.ok(result);
        } catch (RuntimeException e) {
            idempotencyHelper.release(acq.redisKey());
            throw e;
        }
    }

    @PostMapping("/{id}/approve")
    @RequirePerm("REFUND_EXECUTE")
    public RefundDto approveRefund(
            AuthContext user,
            @PathVariable Long id,
            @RequestBody(required = false) RefundDecisionRequest req
    ) {
        return refundService.approveRefund(user, id, req);
    }

    @PostMapping("/{id}/reject")
    @RequirePerm("REFUND_EXECUTE")
    public RefundDto rejectRefund(
            AuthContext user,
            @PathVariable Long id,
            @RequestBody(required = false) RefundDecisionRequest req
    ) {
        return refundService.rejectRefund(user, id, req);
    }
}
