package com.example.cafe.order.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.web.AuthContext;
import com.example.cafe.order.dto.OrderDtos.*;
import com.example.cafe.order.entity.OrderEntity;
import com.example.cafe.order.entity.OrderItemEntity;
import com.example.cafe.order.repository.OrderItemRepository;
import com.example.cafe.order.repository.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

@Service
public class KdsService {
    private final OrderRepository orderRepo;
    private final OrderItemRepository itemRepo;
    private final OrderMapper mapper;
    private final OrderService orderService;
    private final Clock clock;

    public KdsService(OrderRepository orderRepo,
                      OrderItemRepository itemRepo,
                      OrderMapper mapper,
                      OrderService orderService,
                      Clock clock) {
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.mapper = mapper;
        this.orderService = orderService;
        this.clock = clock;
    }

    public List<KdsTicketDto> getTickets(AuthContext user) {
        user.requirePerm("ORDER_KDS");
        List<OrderEntity> active = orderRepo.findByStatusIn(List.of(OrderStatus.CONFIRMED, OrderStatus.PREPARING));
        return active.stream()
                .map(mapper::toKdsTicket)
                .sorted(Comparator.comparing(KdsTicketDto::dueAt))
                .toList();
    }

    @Transactional
    public KdsTicketDto updateItemStatus(AuthContext user, Long orderItemId, PrepStatus to) {
        user.requirePerm("ORDER_KDS");
        OrderItemEntity item = itemRepo.findById(orderItemId).orElseThrow(ApiException::notFound);
        OrderEntity order = orderRepo.findById(item.getOrder().getId()).orElseThrow(ApiException::notFound);

        OrderStatusMachine.validatePrepTransition(order.getStatus(), item.getPrepStatus(), to);

        OrderItemEntity managedItem = order.getItems().stream()
                .filter(i -> i.getId().equals(orderItemId))
                .findFirst()
                .orElseThrow(ApiException::notFound);
        managedItem.setPrepStatus(to);

        Instant now = clock.instant();
        OrderStatus prevStatus = order.getStatus();
        boolean statusChanged = false;
        if (to == PrepStatus.MAKING && order.getStatus() == OrderStatus.CONFIRMED) {
            order.setStatus(OrderStatus.PREPARING);
            statusChanged = true;
        }
        boolean allDone = !order.getItems().isEmpty()
                && order.getItems().stream().allMatch(i -> i.getPrepStatus() == PrepStatus.DONE);
        if (allDone) {
            order.setStatus(OrderStatus.READY);
            order.setReadyAt(now);
            statusChanged = true;
        }
        order.setUpdatedAt(now);
        order = orderRepo.save(order);

        orderService.enqueueOrderItemStatusChanged(order, managedItem);
        if (statusChanged) {
            orderService.recordHistory(order.getId(), prevStatus, order.getStatus(), null, user.userId(), now);
            orderService.enqueueOrderStatusChanged(order, prevStatus);
        }
        return mapper.toKdsTicket(order);
    }

    @Transactional
    public KdsTicketDto bumpOrder(AuthContext user, Long orderId) {
        user.requirePerm("ORDER_KDS");
        OrderEntity order = orderRepo.findById(orderId).orElseThrow(ApiException::notFound);
        OrderStatus prevStatus = order.getStatus();
        if (prevStatus != OrderStatus.CONFIRMED && prevStatus != OrderStatus.PREPARING) {
            throw OrderStatusMachine.invalidTransition(prevStatus, OrderStatus.READY);
        }
        for (OrderItemEntity item : order.getItems()) {
            item.setPrepStatus(PrepStatus.DONE);
        }
        Instant now = clock.instant();
        order.setStatus(OrderStatus.READY);
        order.setReadyAt(now);
        order.setUpdatedAt(now);
        order = orderRepo.save(order);

        orderService.recordHistory(order.getId(), prevStatus, OrderStatus.READY, null, user.userId(), now);
        orderService.enqueueOrderStatusChanged(order, prevStatus);
        return mapper.toKdsTicket(order);
    }
}
