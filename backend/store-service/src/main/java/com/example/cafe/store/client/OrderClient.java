package com.example.cafe.store.client;

import com.example.cafe.store.dto.StoreDtos.PickupSlotLoad;
import com.example.cafe.store.dto.StoreDtos.ReassignTableRequest;
import com.example.cafe.store.dto.StoreDtos.TableOrderSummary;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "order-service", url = "${clients.order-service.url:}", configuration = FeignConfig.class)
public interface OrderClient {

    @PostMapping("/internal/orders/tables/reassign")
    void reassignTable(@RequestBody ReassignTableRequest request);

    @GetMapping("/internal/orders/table-summaries")
    List<TableOrderSummary> getTableSummaries(@RequestParam("tableIds") String tableIds);

    @GetMapping("/internal/orders/pickup-load")
    List<PickupSlotLoad> getPickupLoad(@RequestParam("branchId") long branchId,
                                       @RequestParam("date") String date);
}
