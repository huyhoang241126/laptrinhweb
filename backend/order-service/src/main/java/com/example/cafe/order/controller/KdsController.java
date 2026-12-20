package com.example.cafe.order.controller;

import com.cafe.common.security.RequirePerm;
import com.cafe.common.web.AuthContext;
import com.example.cafe.order.dto.OrderDtos.KdsItemStatusRequest;
import com.example.cafe.order.dto.OrderDtos.KdsTicketDto;
import com.example.cafe.order.service.KdsService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/kds")
@RequirePerm("ORDER_KDS")
public class KdsController {
    private final KdsService kdsService;

    public KdsController(KdsService kdsService) {
        this.kdsService = kdsService;
    }

    @GetMapping("/tickets")
    public List<KdsTicketDto> getTickets(AuthContext user) {
        return kdsService.getTickets(user);
    }

    @PostMapping("/items/{orderItemId}/status")
    public KdsTicketDto updateItemStatus(AuthContext user, @PathVariable Long orderItemId,
                                         @Valid @RequestBody KdsItemStatusRequest req) {
        return kdsService.updateItemStatus(user, orderItemId, req.to());
    }

    @PostMapping("/orders/{orderId}/bump")
    public KdsTicketDto bumpOrder(AuthContext user, @PathVariable Long orderId) {
        return kdsService.bumpOrder(user, orderId);
    }
}
