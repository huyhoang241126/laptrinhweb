package com.example.cafe.order.controller;

import com.example.cafe.order.dto.OrderDtos.*;
import com.example.cafe.order.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

@RestController
@RequestMapping("/internal/orders")
public class InternalOrderController {
    private final OrderService orderService;

    public InternalOrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping("/{id}")
    public OrderDto getOrder(@PathVariable Long id) {
        return orderService.getInternalOrder(id);
    }

    @GetMapping("/{id}/kds-ticket")
    public KdsTicketDto getKdsTicket(@PathVariable Long id) {
        return orderService.getInternalKdsTicket(id);
    }

    @GetMapping("/by-session/{sessionId}")
    public List<SessionOrderSummary> bySession(@PathVariable String sessionId) {
        return orderService.getOrdersBySession(sessionId);
    }

    @PostMapping("/tables/reassign")
    public ResponseEntity<Void> reassignTable(@Valid @RequestBody ReassignTableRequest req) {
        orderService.reassignTable(req);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/move-session")
    public ResponseEntity<Void> moveSession(@Valid @RequestBody MoveSessionRequest req) {
        orderService.moveSession(req);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/table-summaries")
    public List<TableOrderSummary> tableSummaries(@RequestParam("tableIds") String tableIds) {
        List<Long> ids = Arrays.stream(tableIds.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::parseLong)
                .toList();
        return orderService.getTableSummaries(ids);
    }

    @GetMapping("/pickup-load")
    public List<PickupSlotLoad> pickupLoad(
            @RequestParam(name = "branchId", defaultValue = "1") long branchId,
            @RequestParam(name = "date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return orderService.getPickupLoad(branchId, date);
    }

    @PostMapping("/{id}/payment-status")
    public ResponseEntity<Void> updatePaymentStatus(@PathVariable Long id,
                                                    @Valid @RequestBody UpdatePaymentStatusRequest req) {
        orderService.updatePaymentStatus(id, req);
        return ResponseEntity.noContent().build();
    }
}
