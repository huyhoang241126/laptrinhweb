package com.example.cafe.order.controller;

import com.cafe.common.redis.IdempotencyHelper;
import com.cafe.common.security.Authenticated;
import com.cafe.common.security.RequirePerm;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.Headers;
import com.cafe.common.web.PageResponse;
import com.example.cafe.order.dto.OrderDtos.*;
import com.example.cafe.order.service.OrderService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/staff/orders")
public class StaffOrderController {
    private final OrderService orderService;
    private final IdempotencyHelper idempotencyHelper;
    private final ObjectMapper objectMapper;

    public StaffOrderController(OrderService orderService,
                                IdempotencyHelper idempotencyHelper,
                                ObjectMapper objectMapper) {
        this.orderService = orderService;
        this.idempotencyHelper = idempotencyHelper;
        this.objectMapper = objectMapper;
    }

    @GetMapping
    @RequirePerm("ORDER_VIEW_ALL")
    public PageResponse<OrderSummaryDto> search(
            AuthContext user,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) OrderChannel channel,
            @RequestParam(required = false) PaymentStatus paymentStatus,
            @RequestParam(required = false) Long tableId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return orderService.searchStaffOrders(user, status, channel, paymentStatus, tableId, from, to, q, page, size);
    }

    @GetMapping("/inbox")
    @RequirePerm("ORDER_CONFIRM")
    public List<OrderDto> inbox(AuthContext user) {
        return orderService.getInbox(user);
    }

    @PostMapping
    @RequirePerm("ORDER_POS_CREATE")
    public ResponseEntity<OrderDto> createPosOrder(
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
            OrderDto created = orderService.createPosOrder(user, req);
            idempotencyHelper.complete(acq.redisKey(), acq.bodyHash(), HttpStatus.CREATED.value(), created);
            return ResponseEntity.status(HttpStatus.CREATED).body(created);
        } catch (RuntimeException ex) {
            idempotencyHelper.release(acq.redisKey());
            throw ex;
        }
    }

    @PostMapping("/{id}/items")
    @RequirePerm("ORDER_POS_CREATE")
    public OrderDto addItems(AuthContext user, @PathVariable Long id,
                             @Valid @RequestBody AddOrderItemsRequest req) {
        return orderService.addItems(user, id, req);
    }

    @DeleteMapping("/{id}/items/{orderItemId}")
    @RequirePerm("ORDER_POS_CREATE")
    public OrderDto voidItem(AuthContext user, @PathVariable Long id, @PathVariable Long orderItemId,
                             @RequestBody(required = false) VoidItemRequest req) {
        return orderService.voidItem(user, id, orderItemId, req != null ? req.reason() : null);
    }

    @PostMapping("/{id}/confirm")
    @RequirePerm("ORDER_CONFIRM")
    public OrderDto confirm(AuthContext user, @PathVariable Long id,
                            @RequestBody(required = false) StaffConfirmRequest req) {
        return orderService.confirmOrder(user, id, req);
    }

    @PostMapping("/{id}/reject")
    @RequirePerm("ORDER_CONFIRM")
    public OrderDto reject(AuthContext user, @PathVariable Long id,
                           @Valid @RequestBody StaffRejectRequest req) {
        return orderService.rejectOrder(user, id, req);
    }

    @PostMapping("/{id}/cancel")
    @RequirePerm("ORDER_CONFIRM")
    public OrderDto cancel(AuthContext user, @PathVariable Long id,
                           @Valid @RequestBody StaffCancelRequest req) {
        return orderService.staffCancelOrder(user, id, req);
    }

    @PostMapping("/{id}/status")
    @RequirePerm("ORDER_HANDOVER")
    public OrderDto updateStatus(AuthContext user, @PathVariable Long id,
                                 @Valid @RequestBody StaffStatusRequest req) {
        return orderService.updateHandoverStatus(user, id, req);
    }

    @GetMapping("/{id}/labels")
    @Authenticated
    public List<CupLabelDto> labels(AuthContext user, @PathVariable Long id) {
        return orderService.getCupLabels(user, id);
    }
}
