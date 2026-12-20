package com.example.cafe.product.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public final class ProductDtos {
    private ProductDtos() {}

    public record CategoryDto(Long id, String name, String slug, int sortOrder, boolean active) {}

    public record CategoryInput(
            @NotBlank @Size(max = 80) String name,
            @Size(max = 100) String slug,
            Integer sortOrder,
            Boolean active
    ) {}

    public record OptionDto(Long id, String name, long extraPrice, boolean available, boolean isDefault) {}

    public record OptionGroupDto(
            Long id,
            String code,
            String name,
            String selectionType,
            boolean required,
            int minSelect,
            int maxSelect,
            List<OptionDto> options
    ) {}

    public record OptionInput(
            Long id,
            @NotBlank @Size(max = 80) String name,
            @Min(0) long extraPrice,
            boolean isDefault,
            boolean available
    ) {}

    public record OptionGroupInput(
            @NotBlank @Size(max = 40) String code,
            @NotBlank @Size(max = 80) String name,
            @NotBlank String selectionType,
            boolean required,
            @Min(0) int minSelect,
            @Min(1) int maxSelect,
            @Valid List<OptionInput> options
    ) {}

    public record ProductSummaryDto(
            Long id,
            String name,
            String slug,
            String shortDescription,
            String imageUrl,
            Long categoryId,
            long basePrice,
            List<String> dietaryTags,
            List<String> flavorTags,
            Integer caffeineMg,
            boolean available,
            String unavailableReason,
            double ratingAvg,
            int ratingCount
    ) {}

    public record ProductDto(
            Long id,
            String name,
            String slug,
            String shortDescription,
            String imageUrl,
            Long categoryId,
            long basePrice,
            List<String> dietaryTags,
            List<String> flavorTags,
            Integer caffeineMg,
            boolean available,
            String unavailableReason,
            double ratingAvg,
            int ratingCount,
            String description,
            int prepSeconds,
            List<OptionGroupDto> optionGroups,
            boolean active
    ) {}

    public record ProductInput(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 140) String slug,
            @Size(max = 255) String shortDescription,
            String description,
            @Size(max = 500) String imageUrl,
            @NotNull Long categoryId,
            @Min(0) long basePrice,
            List<String> dietaryTags,
            List<String> flavorTags,
            Integer caffeineMg,
            @Min(0) int prepSeconds,
            List<Long> optionGroupIds,
            boolean active
    ) {}

    public record AvailabilityRequest(@NotNull Boolean available) {}

    public record ImageUploadResponse(String imageUrl) {}

    public record OptionSelection(Long groupId, List<Long> optionIds) {}

    public record CartLineInput(
            @NotNull Long productId,
            @Min(1) int quantity,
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

    public record CheckedLine(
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

    public record ResolveItem(
            int ref,
            long productId,
            List<OptionSelection> selections
    ) {}

    public record ResolveRequest(
            @NotNull @Valid List<ResolveItem> items
    ) {}

    public record ResolvedLine(
            int ref,
            long productId,
            String productName,
            String imageUrl,
            long basePrice,
            List<ChosenOption> chosen,
            long unitPrice,
            int prepSeconds
    ) {}

    public record ResolveProblem(
            int ref,
            String code,
            long productId,
            List<Long> optionIds
    ) {}

    public record ResolveResponse(
            List<ResolvedLine> lines,
            List<ResolveProblem> problems
    ) {}

    public record SummariesRequest(
            List<Long> ids
    ) {}

    public record ProductQueryRequest(
            List<String> flavorTags,
            List<String> dietaryTags,
            String caffeine,
            String sweetness,
            String milk,
            Integer limit
    ) {}
}
