package com.example.cafe.order.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public final class CartDtos {
    private CartDtos() {}

    public record OptionSelection(@NotNull Long groupId, @NotNull List<Long> optionIds) {}

    public record CartLineInput(
            @NotNull Long productId,
            @Min(1) int quantity,
            List<OptionSelection> selections,
            String note
    ) {}

    public record UpdateCartLineRequest(
            @Min(0) int quantity,
            List<OptionSelection> selections,
            String note
    ) {}

    public record ChosenOption(
            Long groupId,
            String groupName,
            Long optionId,
            String optionName,
            long extraPrice
    ) {}

    public record CartLine(
            String itemKey,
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

    public record Cart(
            List<CartLine> items,
            int itemCount,
            long subtotal
    ) {}

    public record StoredCartItem(
            String itemKey,
            Long productId,
            int quantity,
            List<OptionSelection> selections,
            String note
    ) {}
}
