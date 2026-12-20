package com.example.cafe.order.service;

import com.cafe.common.util.TimeUtil;
import com.example.cafe.order.dto.CartDtos.ChosenOption;
import com.example.cafe.order.dto.OrderDtos.*;
import com.example.cafe.order.entity.OrderEntity;
import com.example.cafe.order.entity.OrderItemEntity;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Component
public class OrderMapper {

    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final int kdsTargetMinutes;

    public OrderMapper(ObjectMapper objectMapper,
                       Clock clock,
                       @Value("${kds.target-minutes:8}") int kdsTargetMinutes) {
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.kdsTargetMinutes = kdsTargetMinutes;
    }

    public OffsetDateTime toVn(Instant instant) {
        return TimeUtil.toVn(instant);
    }

    public List<ChosenOption> parseChosen(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    public String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "[]";
        }
    }

    public DeliveryInfo parseDelivery(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, DeliveryInfo.class);
        } catch (Exception e) {
            return null;
        }
    }

    public OrderItemDto toItemDto(OrderItemEntity e) {
        return new OrderItemDto(
                e.getId(),
                e.getProductId(),
                e.getProductName(),
                e.getQuantity(),
                e.getUnitPrice(),
                e.getLineTotal(),
                parseChosen(e.getChosenJson()),
                e.getNote(),
                e.getPrepStatus()
        );
    }

    public OrderDto toDto(OrderEntity e) {
        CreatedBy createdBy = e.getCreatedById() != null
                ? new CreatedBy(e.getCreatedById(), e.getCreatedByName())
                : null;
        List<OrderItemDto> items = e.getItems().stream().map(this::toItemDto).toList();
        return new OrderDto(
                e.getId(),
                e.getCode(),
                e.getBranchId(),
                e.getChannel(),
                e.getServiceType(),
                e.getStatus(),
                e.getPaymentStatus(),
                e.getPaymentMethod(),
                e.getCustomerId(),
                e.getCustomerName(),
                e.getCustomerPhone(),
                e.getTableId(),
                e.getTableName(),
                toVn(e.getPickupAt()),
                parseDelivery(e.getDeliveryJson()),
                items,
                e.getSubtotal(),
                e.getVoucherCode(),
                e.getVoucherDiscount(),
                e.getPointsUsed(),
                e.getPointsDiscount(),
                e.getDeliveryFee(),
                e.getTotal(),
                e.getRefundedTotal(),
                e.getNote(),
                e.getEtaMinutes(),
                e.getReason(),
                createdBy,
                toVn(e.getCreatedAt()),
                toVn(e.getConfirmedAt()),
                toVn(e.getReadyAt()),
                toVn(e.getCompletedAt()),
                toVn(e.getUpdatedAt())
        );
    }

    public OrderSummaryDto toSummary(OrderEntity e) {
        int itemCount = e.getItems().stream().mapToInt(OrderItemEntity::getQuantity).sum();
        String firstItem = e.getItems().isEmpty() ? "" : e.getItems().get(0).getProductName();
        return new OrderSummaryDto(
                e.getId(),
                e.getCode(),
                e.getChannel(),
                e.getServiceType(),
                e.getStatus(),
                e.getPaymentStatus(),
                e.getTableName(),
                e.getCustomerName(),
                e.getTotal(),
                itemCount,
                firstItem,
                toVn(e.getCreatedAt()),
                toVn(e.getPickupAt())
        );
    }

    public String buildOrderLabel(OrderEntity e) {
        if (e.getServiceType() == ServiceType.DINE_IN && e.getTableName() != null && !e.getTableName().isBlank()) {
            return e.getTableName();
        }
        if (e.getServiceType() == ServiceType.DELIVERY) {
            return "Giao · " + e.getCustomerName();
        }
        return "Mang đi · " + e.getCustomerName();
    }

    public List<String> formatOptionStrings(List<ChosenOption> chosen) {
        return chosen.stream().map(ChosenOption::optionName).toList();
    }

    public KdsTicketDto toKdsTicket(OrderEntity e) {
        Instant baseTime = e.getConfirmedAt() != null ? e.getConfirmedAt() : e.getCreatedAt();
        Instant dueInstant = (e.getChannel() == OrderChannel.PICKUP && e.getPickupAt() != null)
                ? e.getPickupAt()
                : baseTime.plus(Duration.ofMinutes(kdsTargetMinutes));
        long minutesLeft = Duration.between(clock.instant(), dueInstant).toMinutes();
        String priority = minutesLeft <= 5 ? "RUSH" : "NORMAL";

        List<KdsItemDto> kdsItems = e.getItems().stream().map(it -> new KdsItemDto(
                it.getId(),
                it.getProductName(),
                it.getQuantity(),
                formatOptionStrings(parseChosen(it.getChosenJson())),
                it.getNote(),
                it.getPrepStatus()
        )).toList();

        return new KdsTicketDto(
                e.getId(),
                e.getCode(),
                e.getChannel(),
                e.getServiceType(),
                buildOrderLabel(e),
                toVn(e.getCreatedAt()),
                toVn(dueInstant),
                priority,
                e.getNote(),
                kdsItems
        );
    }

    public List<CupLabelDto> toCupLabels(OrderEntity e) {
        int totalCups = e.getItems().stream().mapToInt(OrderItemEntity::getQuantity).sum();
        List<CupLabelDto> labels = new ArrayList<>(totalCups);
        String orderLabel = buildOrderLabel(e);
        OffsetDateTime printedAt = TimeUtil.nowVn(clock);
        int seq = 0;
        for (OrderItemEntity item : e.getItems()) {
            List<String> opts = formatOptionStrings(parseChosen(item.getChosenJson()));
            for (int i = 0; i < item.getQuantity(); i++) {
                seq++;
                labels.add(new CupLabelDto(
                        e.getCode(),
                        seq + "/" + totalCups,
                        item.getProductName(),
                        opts,
                        item.getNote(),
                        orderLabel,
                        printedAt
                ));
            }
        }
        return labels;
    }
}
