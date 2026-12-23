package com.example.cafe.payment.controller;

import com.cafe.common.error.ApiException;
import com.cafe.common.redis.IdempotencyHelper;
import com.cafe.common.security.Authenticated;
import com.cafe.common.security.RequirePerm;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.Headers;
import com.example.cafe.payment.dto.PaymentDtos.*;
import com.example.cafe.payment.service.BillService;
import com.example.cafe.payment.service.PaymentService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {
    private final PaymentService paymentService;
    private final BillService billService;
    private final IdempotencyHelper idempotencyHelper;
    private final ObjectMapper objectMapper;
    private final boolean mockEnabled;

    public PaymentController(PaymentService paymentService,
                             BillService billService,
                             IdempotencyHelper idempotencyHelper,
                             ObjectMapper objectMapper,
                             @Value("${payment.mock.enabled:false}") boolean mockEnabled) {
        this.paymentService = paymentService;
        this.billService = billService;
        this.idempotencyHelper = idempotencyHelper;
        this.objectMapper = objectMapper;
        this.mockEnabled = mockEnabled;
    }

    @PostMapping("/orders/{orderId}/pay")
    @RequirePerm("PAYMENT_TAKE")
    public ResponseEntity<PaymentDto> pay(
            AuthContext user,
            @PathVariable Long orderId,
            @RequestHeader(value = Headers.IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @Valid @RequestBody PayRequest req
    ) throws Exception {
        Map<String, Object> bodyToHash = new LinkedHashMap<>();
        bodyToHash.put("orderId", orderId);
        bodyToHash.put("req", req);

        IdempotencyHelper.AcquireResult acq = idempotencyHelper.acquire(user.ownerKey(), idempotencyKey, bodyToHash);
        if (acq.replay()) {
            PaymentDto body = objectMapper.readValue(acq.bodyJson(), PaymentDto.class);
            return ResponseEntity.status(acq.httpStatus())
                    .header(Headers.IDEMPOTENT_REPLAY, "true")
                    .body(body);
        }

        try {
            PaymentDto result = paymentService.pay(user, orderId, req);
            idempotencyHelper.complete(acq.redisKey(), acq.bodyHash(), 200, result);
            return ResponseEntity.ok(result);
        } catch (RuntimeException e) {
            idempotencyHelper.release(acq.redisKey());
            throw e;
        }
    }

    @GetMapping("/orders/{orderId}")
    @Authenticated
    public List<PaymentDto> getPayments(AuthContext user, @PathVariable Long orderId) {
        return paymentService.getOrderPayments(user, orderId);
    }

    @GetMapping("/orders/{orderId}/vietqr")
    @Authenticated
    public VietQrPayload getVietQr(AuthContext user, @PathVariable Long orderId) {
        return paymentService.getVietQr(user, orderId);
    }

    @PostMapping("/orders/{orderId}/vietqr/confirm")
    @RequirePerm("PAYMENT_TAKE")
    public ResponseEntity<PaymentDto> confirmVietQr(
            AuthContext user,
            @PathVariable Long orderId,
            @RequestHeader(value = Headers.IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @RequestBody(required = false) VietQrConfirmRequest req
    ) throws Exception {
        String reference = req != null ? req.reference() : null;
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Map<String, Object> bodyToHash = new LinkedHashMap<>();
            bodyToHash.put("orderId", orderId);
            bodyToHash.put("reference", reference);
            IdempotencyHelper.AcquireResult acq = idempotencyHelper.acquire(user.ownerKey(), idempotencyKey, bodyToHash);
            if (acq.replay()) {
                PaymentDto body = objectMapper.readValue(acq.bodyJson(), PaymentDto.class);
                return ResponseEntity.status(acq.httpStatus())
                        .header(Headers.IDEMPOTENT_REPLAY, "true")
                        .body(body);
            }
            try {
                PaymentDto result = paymentService.confirmVietQr(user, orderId, reference);
                idempotencyHelper.complete(acq.redisKey(), acq.bodyHash(), 200, result);
                return ResponseEntity.ok(result);
            } catch (RuntimeException e) {
                idempotencyHelper.release(acq.redisKey());
                throw e;
            }
        }
        return ResponseEntity.ok(paymentService.confirmVietQr(user, orderId, reference));
    }

    @PostMapping("/orders/{orderId}/ewallet")
    @Authenticated
    public EwalletSessionDto initEwallet(
            AuthContext user,
            @PathVariable Long orderId,
            @Valid @RequestBody EwalletInitRequest req
    ) {
        return paymentService.initEwallet(user, orderId, req);
    }

    @PostMapping("/ewallet/callback")
    public ResponseEntity<Void> ewalletCallback(
            @RequestBody String rawBody,
            @RequestHeader(value = "X-Signature", required = false) String signature
    ) {
        paymentService.handleEwalletCallback(rawBody, signature);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/mock/vietqr/{orderId}/simulate")
    public PaymentDto simulateVietQr(@PathVariable Long orderId) {
        if (!mockEnabled) {
            throw ApiException.notFound("Endpoint giả lập đã tắt");
        }
        return paymentService.simulateVietQr(orderId);
    }

    @PostMapping("/mock/ewallet/{paymentId}/complete")
    public ResponseEntity<Void> simulateEwalletComplete(
            @PathVariable Long paymentId,
            @RequestBody(required = false) EwalletMockCompleteRequest req
    ) {
        if (!mockEnabled) {
            throw ApiException.notFound("Endpoint giả lập đã tắt");
        }
        paymentService.simulateEwalletComplete(paymentId, req != null ? req.result() : "SUCCEEDED");
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/orders/{orderId}/invoice")
    @Authenticated
    public InvoiceDto getInvoice(AuthContext user, @PathVariable Long orderId) {
        return paymentService.getInvoice(user, orderId);
    }

    @GetMapping("/orders/{orderId}/bills")
    @RequirePerm("PAYMENT_TAKE")
    public List<BillDto> getBills(AuthContext user, @PathVariable Long orderId) {
        return billService.getBills(user, orderId);
    }

    @PostMapping("/orders/{orderId}/split")
    @RequirePerm("PAYMENT_TAKE")
    public List<BillDto> splitOrder(AuthContext user,
                                    @PathVariable Long orderId,
                                    @Valid @RequestBody SplitBillRequest req) {
        return billService.splitOrder(user, orderId, req);
    }
}
