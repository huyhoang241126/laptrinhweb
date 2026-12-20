package com.example.cafe.product.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.example.cafe.product.dto.ProductDtos.*;
import com.example.cafe.product.entity.OptionGroup;
import com.example.cafe.product.entity.OptionItem;
import com.example.cafe.product.entity.Product;
import com.example.cafe.product.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PriceCheckService {
    private final ProductRepository productRepository;
    private final ProductService productService;

    public PriceCheckService(ProductRepository productRepository, ProductService productService) {
        this.productRepository = productRepository;
        this.productService = productService;
    }

    @Transactional(readOnly = true)
    public ResolveResponse resolve(ResolveRequest request) {
        if (request == null || request.items() == null || request.items().isEmpty()) {
            return new ResolveResponse(List.of(), List.of());
        }
        Set<Long> productIds = request.items().stream()
                .map(ResolveItem::productId)
                .collect(Collectors.toSet());
        List<Product> foundProducts = productRepository.findAllById(productIds);
        Map<Long, Product> productMap = foundProducts.stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        Map<Long, List<OptionGroup>> groupsMap = productService.loadGroupsMap(foundProducts);

        return evaluateResolve(request.items(), productMap, groupsMap);
    }

    /**
     * Hàm thuần chuẩn hoá theo B5.11: không ném lỗi nghiệp vụ mà gom vào problems
     * (PRODUCT_UNAVAILABLE, OPTION_UNAVAILABLE, OPTION_INVALID, NOT_FOUND).
     */
    public static ResolveResponse evaluateResolve(
            List<ResolveItem> items,
            Map<Long, Product> productMap,
            Map<Long, List<OptionGroup>> groupsMap
    ) {
        if (items == null || items.isEmpty()) {
            return new ResolveResponse(List.of(), List.of());
        }

        List<ResolvedLine> lines = new ArrayList<>();
        List<ResolveProblem> problems = new ArrayList<>();

        for (ResolveItem item : items) {
            Product product = productMap.get(item.productId());
            if (product == null) {
                problems.add(new ResolveProblem(item.ref(), ErrorCode.NOT_FOUND.name(), item.productId(), List.of()));
                continue;
            }

            List<OptionGroup> productGroups = groupsMap.getOrDefault(product.getId(), List.of());
            Map<Long, OptionGroup> groupById = productGroups.stream()
                    .collect(Collectors.toMap(OptionGroup::getId, Function.identity(), (a, b) -> a, LinkedHashMap::new));

            Map<Long, List<Long>> selectedByGroup = new LinkedHashMap<>();
            List<Long> invalidOptionIds = new ArrayList<>();
            boolean optionInvalid = false;

            if (item.selections() != null) {
                for (OptionSelection sel : item.selections()) {
                    if (sel.groupId() == null || !groupById.containsKey(sel.groupId())) {
                        optionInvalid = true;
                        if (sel.optionIds() != null) {
                            invalidOptionIds.addAll(sel.optionIds().stream().filter(Objects::nonNull).toList());
                        }
                        continue;
                    }
                    if (selectedByGroup.containsKey(sel.groupId())) {
                        optionInvalid = true;
                        continue;
                    }
                    List<Long> optIds = sel.optionIds() == null ? List.of()
                            : sel.optionIds().stream().filter(Objects::nonNull).distinct().toList();
                    selectedByGroup.put(sel.groupId(), optIds);
                }
            }

            List<ChosenOption> chosen = new ArrayList<>();
            List<Long> unavailableOptionIds = new ArrayList<>();
            long extraSum = 0;

            for (OptionGroup group : productGroups) {
                List<Long> chosenIds = selectedByGroup.getOrDefault(group.getId(), List.of());
                int count = chosenIds.size();

                if (group.isRequired() && (count == 0 || count < Math.max(1, group.getMinSelect()))) {
                    optionInvalid = true;
                    continue;
                }
                if (!group.isRequired() && count > 0 && count < group.getMinSelect()) {
                    optionInvalid = true;
                    continue;
                }
                if (count > group.getMaxSelect()) {
                    optionInvalid = true;
                    continue;
                }
                if ("SINGLE".equalsIgnoreCase(group.getSelectionType()) && count > 1) {
                    optionInvalid = true;
                    continue;
                }

                Map<Long, OptionItem> optionMap = group.getOptions().stream()
                        .collect(Collectors.toMap(OptionItem::getId, Function.identity()));
                for (Long optId : chosenIds) {
                    OptionItem opt = optionMap.get(optId);
                    if (opt == null) {
                        optionInvalid = true;
                        invalidOptionIds.add(optId);
                        continue;
                    }
                    if (!opt.isAvailable()) {
                        unavailableOptionIds.add(opt.getId());
                    }
                    extraSum += opt.getExtraPrice();
                    chosen.add(new ChosenOption(group.getId(), group.getName(), opt.getId(), opt.getName(), opt.getExtraPrice()));
                }
            }

            if (optionInvalid) {
                problems.add(new ResolveProblem(
                        item.ref(),
                        ErrorCode.OPTION_INVALID.name(),
                        product.getId(),
                        invalidOptionIds.stream().distinct().toList()
                ));
                continue;
            }

            ProductService.Availability avail = ProductService.computeAvailability(product, productGroups);
            if (!avail.available()) {
                problems.add(new ResolveProblem(item.ref(), ErrorCode.PRODUCT_UNAVAILABLE.name(), product.getId(), List.of()));
            }
            if (!unavailableOptionIds.isEmpty()) {
                problems.add(new ResolveProblem(
                        item.ref(),
                        ErrorCode.OPTION_UNAVAILABLE.name(),
                        product.getId(),
                        unavailableOptionIds.stream().distinct().toList()
                ));
            }

            long unitPrice = product.getBasePrice() + extraSum;
            lines.add(new ResolvedLine(
                    item.ref(),
                    product.getId(),
                    product.getName(),
                    product.getImageUrl(),
                    product.getBasePrice(),
                    chosen,
                    unitPrice,
                    product.getPrepSeconds()
            ));
        }

        return new ResolveResponse(lines, problems);
    }

    /**
     * Tương thích tạm cho order-service (/internal/products/price-check), gọi chung hàm resolve.
     */
    @Transactional(readOnly = true)
    public List<CheckedLine> check(List<CartLineInput> lines, boolean strict) {
        if (lines == null || lines.isEmpty()) {
            return List.of();
        }
        Set<Long> productIds = lines.stream().map(CartLineInput::productId).collect(Collectors.toSet());
        List<Product> foundProducts = productRepository.findAllById(productIds);
        Map<Long, Product> productMap = foundProducts.stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        Map<Long, List<OptionGroup>> groupsMap = productService.loadGroupsMap(foundProducts);

        return evaluate(lines, productMap, groupsMap, strict);
    }

    /** Hàm thuần dùng chung evaluateResolve cho price-check. */
    public static List<CheckedLine> evaluate(
            List<CartLineInput> lines,
            Map<Long, Product> productMap,
            Map<Long, List<OptionGroup>> groupsMap,
            boolean strict
    ) {
        if (lines == null || lines.isEmpty()) {
            return List.of();
        }
        List<ResolveItem> resolveItems = new ArrayList<>(lines.size());
        for (int i = 0; i < lines.size(); i++) {
            CartLineInput line = lines.get(i);
            if (line.quantity() < 1) {
                throw ApiException.validation("Số lượng món phải lớn hơn 0");
            }
            resolveItems.add(new ResolveItem(i, line.productId(), line.selections()));
        }

        ResolveResponse resolved = evaluateResolve(resolveItems, productMap, groupsMap);

        Map<Integer, List<ResolveProblem>> problemsByRef = new HashMap<>();
        Set<Long> unavailableProductIds = new LinkedHashSet<>();
        Set<Long> unavailableOptionIds = new LinkedHashSet<>();

        for (ResolveProblem prob : resolved.problems()) {
            if (ErrorCode.NOT_FOUND.name().equals(prob.code())) {
                throw ApiException.notFound("Không tìm thấy món #" + prob.productId());
            }
            if (ErrorCode.OPTION_INVALID.name().equals(prob.code())) {
                throw new ApiException(ErrorCode.OPTION_INVALID, "Tuỳ chọn không hợp lệ cho món #" + prob.productId());
            }
            if (ErrorCode.PRODUCT_UNAVAILABLE.name().equals(prob.code())) {
                unavailableProductIds.add(prob.productId());
            }
            if (ErrorCode.OPTION_UNAVAILABLE.name().equals(prob.code()) && prob.optionIds() != null) {
                unavailableOptionIds.addAll(prob.optionIds());
            }
            problemsByRef.computeIfAbsent(prob.ref(), k -> new ArrayList<>()).add(prob);
        }

        if (strict) {
            if (!unavailableProductIds.isEmpty()) {
                throw new ApiException(ErrorCode.PRODUCT_UNAVAILABLE, "Có món đã hết hàng",
                        Map.of("productIds", new ArrayList<>(unavailableProductIds)));
            }
            if (!unavailableOptionIds.isEmpty()) {
                throw new ApiException(ErrorCode.OPTION_UNAVAILABLE, "Có tuỳ chọn đã hết hàng",
                        Map.of("optionIds", new ArrayList<>(unavailableOptionIds)));
            }
        }

        Map<Integer, ResolvedLine> lineByRef = resolved.lines().stream()
                .collect(Collectors.toMap(ResolvedLine::ref, Function.identity()));

        List<CheckedLine> result = new ArrayList<>(lines.size());
        for (int i = 0; i < lines.size(); i++) {
            CartLineInput input = lines.get(i);
            ResolvedLine rl = lineByRef.get(i);
            List<ResolveProblem> refProblems = problemsByRef.getOrDefault(i, List.of());
            boolean hasProdUnavail = refProblems.stream().anyMatch(p -> ErrorCode.PRODUCT_UNAVAILABLE.name().equals(p.code()));
            boolean hasOptUnavail = refProblems.stream().anyMatch(p -> ErrorCode.OPTION_UNAVAILABLE.name().equals(p.code()));

            String issue = null;
            if (hasProdUnavail) {
                issue = ErrorCode.PRODUCT_UNAVAILABLE.name();
            } else if (hasOptUnavail) {
                issue = ErrorCode.OPTION_UNAVAILABLE.name();
            }

            result.add(new CheckedLine(
                    rl.productId(),
                    rl.productName(),
                    rl.imageUrl(),
                    rl.chosen(),
                    input.quantity(),
                    rl.unitPrice(),
                    rl.unitPrice() * input.quantity(),
                    input.note(),
                    issue == null,
                    issue
            ));
        }

        return result;
    }
}
