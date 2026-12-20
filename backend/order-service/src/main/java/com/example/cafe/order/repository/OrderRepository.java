package com.example.cafe.order.repository;

import com.example.cafe.order.dto.OrderDtos.OrderChannel;
import com.example.cafe.order.dto.OrderDtos.OrderStatus;
import com.example.cafe.order.entity.OrderEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface OrderRepository extends JpaRepository<OrderEntity, Long>, JpaSpecificationExecutor<OrderEntity> {
    Page<OrderEntity> findByCustomerIdOrderByCreatedAtDesc(Long customerId, Pageable pageable);
    Page<OrderEntity> findByCustomerIdAndStatusOrderByCreatedAtDesc(Long customerId, OrderStatus status, Pageable pageable);
    Page<OrderEntity> findBySessionIdOrderByCreatedAtDesc(String sessionId, Pageable pageable);
    Page<OrderEntity> findBySessionIdAndStatusOrderByCreatedAtDesc(String sessionId, OrderStatus status, Pageable pageable);

    List<OrderEntity> findByStatusOrderByCreatedAtAsc(OrderStatus status);
    List<OrderEntity> findByStatusIn(Collection<OrderStatus> statuses);
    List<OrderEntity> findByStatusAndCreatedAtBefore(OrderStatus status, Instant cutoff);
    List<OrderEntity> findBySessionId(String sessionId);

    List<OrderEntity> findByTableIdAndStatusNotIn(Long tableId, Collection<OrderStatus> excludedStatuses);
    List<OrderEntity> findByTableIdInAndStatusNotIn(Collection<Long> tableIds, Collection<OrderStatus> excludedStatuses);
    List<OrderEntity> findByBranchIdAndChannelAndPickupAtGreaterThanEqualAndPickupAtLessThanAndStatusNotIn(
            Long branchId,
            OrderChannel channel,
            Instant from,
            Instant to,
            Collection<OrderStatus> excludedStatuses
    );
}
