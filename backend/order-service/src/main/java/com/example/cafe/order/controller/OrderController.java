package com.example.cafe.order.controller;

import com.cafe.common.redis.IdempotencyHelper;
import com.cafe.common.security.Authenticated;
import com.cafe.common.security.RequireRole;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.Headers;
import com.cafe.common.web.PageResponse;
import com.example.cafe.order.dto.OrderDtos.*;
import com.example.cafe.order.service.OrderService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderService orderService;
    private final IdempotencyHelper idempotencyHelper;
    private final ObjectMapper objectMapper;

    public OrderController(OrderService orderService,
                           IdempotencyHelper idempotencyHelper,
                           ObjectMapper objectMapper) {
        this.orderService = orderService;
        this.idempotencyHelper = idempotencyHelper;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/quote")
    @Authenticated
    public PriceQuote quote(AuthContext user, @Valid @RequestBody CreateOrderRequest req) {
        return orderService.quote(user, req);
    }

    @PostMapping
    @RequireRole({"CUSTOMER", "GUEST"})
    public ResponseEntity<OrderDto> createOrder(
            AuthContext user,
            @RequestHeader(value = Headers.IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest req
    ) throws Exception {
        String userKey = user.ownerKey();
        IdempotencyHelper.AcquireResult acq = idempotencyHelper.acquire(userKey, idempotencyKey, req);
        if (acq.replay()) {
            OrderDto body = objectMapper.readValue(acq.bodyJson(), OrderDto.class);
            return ResponseEntity.status(acq.httpStatus())
                    .header(Headers.IDEMPOTENT_REPLAY, "true")
                    .body(body);
        }

        try {
            OrderDto created = orderService.createCustomerOrder(user, req);
            idempotencyHelper.complete(acq.redisKey(), acq.bodyHash(), HttpStatus.CREATED.value(), created);
            return ResponseEntity.status(HttpStatus.CREATED).body(created);
        } catch (RuntimeException ex) {
            idempotencyHelper.release(acq.redisKey());
            throw ex;
        }
    }

    @GetMapping("/me")
    @RequireRole({"CUSTOMER", "GUEST"})
    public PageResponse<OrderSummaryDto> myOrders(
            AuthContext user,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return orderService.myOrders(user, status, page, size);
    }

    @GetMapping("/{id}")
    @Authenticated
    public OrderDto getOrder(AuthContext user, @PathVariable Long id) {
        return orderService.getOrder(user, id);
    }

    @PostMapping("/{id}/cancel")
    @RequireRole({"CUSTOMER", "GUEST"})
    public OrderDto cancelOrder(AuthContext user, @PathVariable Long id,
                                @RequestBody(required = false) CancelRequest req) {
        return orderService.customerCancel(user, id, req != null ? req.reason() : null);
    }

    @PostMapping("/{id}/cancel-request")
    @RequireRole({"CUSTOMER", "GUEST"})
    public ResponseEntity<Void> cancelRequest(AuthContext user, @PathVariable Long id,
                                              @RequestBody(required = false) CancelRequest req) {
        orderService.customerCancelRequest(user, id, req != null ? req.reason() : null);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/{id}/reorder")
    @RequireRole({"CUSTOMER"})
    public ReorderResult reorder(AuthContext user, @PathVariable Long id) {
        return orderService.reorder(user, id);
    }
}
