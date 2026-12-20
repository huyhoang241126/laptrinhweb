package com.example.cafe.store.controller;

import com.example.cafe.store.dto.StoreDtos.*;
import com.example.cafe.store.service.BranchService;
import com.example.cafe.store.service.DiningTableService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal")
public class InternalStoreController {
    private final DiningTableService tableService;
    private final BranchService branchService;

    public InternalStoreController(DiningTableService tableService, BranchService branchService) {
        this.tableService = tableService;
        this.branchService = branchService;
    }

    @PostMapping("/tables/session")
    public TableSession openTableSession(@Valid @RequestBody TableSessionRequest request) {
        return tableService.openSession(request.tableToken());
    }

    @GetMapping("/tables/by-token/{qrToken}")
    public TableSession tableByToken(@PathVariable String qrToken) {
        return tableService.openSession(qrToken);
    }

    @GetMapping("/tables/{id}")
    public InternalTableInfo tableById(@PathVariable Long id) {
        return tableService.internalById(id);
    }

    @GetMapping("/branches/{id}/order-context")
    public BranchOrderContext branchOrderContext(@PathVariable Long id) {
        return branchService.getOrderContext(id);
    }

    @GetMapping("/branches/{id}/payment-config")
    public BranchPaymentConfig branchPaymentConfig(@PathVariable Long id) {
        return branchService.getPaymentConfig(id);
    }

    @GetMapping("/branches/{id}")
    public BranchDto branchById(@PathVariable Long id) {
        return branchService.getById(id);
    }

    @GetMapping("/delivery/quote")
    public DeliveryQuote deliveryQuote(@RequestParam(defaultValue = "1") long branchId,
                                       @RequestParam double lat,
                                       @RequestParam double lng,
                                       @RequestParam(defaultValue = "0") long subtotal) {
        return branchService.getDeliveryQuote(branchId, lat, lng, subtotal);
    }

    @PostMapping("/tables/{id}/order-attached")
    public OrderAttachedResponse orderAttached(@PathVariable Long id, @Valid @RequestBody OrderAttachedRequest req) {
        return tableService.internalOrderAttached(id, req);
    }

    @PostMapping("/tables/{id}/order-updated")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void orderUpdated(@PathVariable Long id, @Valid @RequestBody OrderUpdatedRequest req) {
        tableService.internalOrderUpdated(id, req);
    }
}
