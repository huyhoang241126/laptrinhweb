package com.example.cafe.order.dto;

import com.example.cafe.order.dto.CartDtos.ChosenOption;
import com.example.cafe.order.dto.CartDtos.OptionSelection;
import com.example.cafe.order.dto.OrderDtos.*;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

public final class GroupOrderDtos {
    private GroupOrderDtos() {}

    public enum GroupOrderStatus { OPEN, LOCKED, CHECKED_OUT, EXPIRED }

    public record CreateGroupOrderRequest(
            @NotNull OrderChannel channel,
            String tableToken
    ) {}

    public record JoinGroupOrderRequest(
            @NotBlank @Size(max = 80) String displayName
    ) {}

    public record CheckoutGroupOrderRequest(
            ServiceType serviceType,
            OffsetDateTime pickupSlotStart,
            DeliveryInput delivery,
            String voucherCode,
            int usePoints,
            PaymentMethod paymentMethod,
            String customerPhone,
            String customerName,
            String note
    ) {}

    public record GroupParticipant(
            String id,
            String displayName,
            boolean isHost,
            OffsetDateTime joinedAt
    ) {}

    public record GroupLine(
            String itemKey,
            String participantId,
            String participantName,
            Long productId,
            String productName,
            String imageUrl,
            List<ChosenOption> chosen,
            int quantity,
            long unitPrice,
            long lineTotal,
            String note,
            boolean available,
            String issue
    ) {}

    public record GroupOrder(
            String code,
            GroupOrderStatus status,
            OrderChannel channel,
            String tableToken,
            List<GroupParticipant> participants,
            List<GroupLine> items,
            long subtotal,
            OffsetDateTime expiresAt,
            Long orderId,
            String shareUrl
    ) {}

    public record JoinGroupOrderResponse(
            String participantToken,
            GroupOrder group
    ) {}

    // Internal Redis storage models

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StoredParticipant(
            String id,
            String displayName,
            boolean isHost,
            String tokenHash,
            String ownerKey,
            Instant joinedAt
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StoredGroupItem(
            String itemKey,
            String participantId,
            Long productId,
            int quantity,
            List<OptionSelection> selections,
            String note
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StoredGroupOrder(
            String code,
            GroupOrderStatus status,
            OrderChannel channel,
            String tableToken,
            String hostOwnerKey,
            String hostParticipantId,
            long branchId,
            Instant expiresAt,
            Long orderId,
            List<StoredParticipant> participants,
            List<StoredGroupItem> items
    ) {}
}
