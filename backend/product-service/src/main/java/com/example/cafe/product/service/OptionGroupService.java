package com.example.cafe.product.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.example.cafe.product.config.CacheConfig;
import com.example.cafe.product.dto.ProductDtos.*;
import com.example.cafe.product.entity.OptionGroup;
import com.example.cafe.product.entity.OptionItem;
import com.example.cafe.product.entity.Product;
import com.example.cafe.product.entity.ProductOptionGroup;
import com.example.cafe.product.repository.OptionGroupRepository;
import com.example.cafe.product.repository.OptionItemRepository;
import com.example.cafe.product.repository.ProductOptionGroupRepository;
import com.example.cafe.product.repository.ProductRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class OptionGroupService {
    private final OptionGroupRepository groupRepository;
    private final OptionItemRepository optionRepository;
    private final ProductOptionGroupRepository pogRepository;
    private final ProductRepository productRepository;
    private final MenuEventPublisher eventPublisher;

    public OptionGroupService(OptionGroupRepository groupRepository,
                              OptionItemRepository optionRepository,
                              ProductOptionGroupRepository pogRepository,
                              ProductRepository productRepository,
                              MenuEventPublisher eventPublisher) {
        this.groupRepository = groupRepository;
        this.optionRepository = optionRepository;
        this.pogRepository = pogRepository;
        this.productRepository = productRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public List<OptionGroupDto> listAll() {
        return groupRepository.findAllByOrderBySortOrderAscIdAsc().stream()
                .map(OptionGroupService::toDto)
                .toList();
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.MENU_CACHE, allEntries = true)
    public OptionGroupDto create(OptionGroupInput input) {
        validateInput(input);
        String code = input.code().trim().toUpperCase(Locale.ROOT);
        if (groupRepository.existsByCodeIgnoreCase(code)) {
            throw new ApiException(ErrorCode.CONFLICT, "Mã nhóm tuỳ chọn đã tồn tại");
        }
        OptionGroup g = new OptionGroup();
        g.setCode(code);
        g.setName(input.name().trim());
        g.setSelectionType(input.selectionType().trim().toUpperCase(Locale.ROOT));
        g.setRequired(input.required());
        g.setMinSelect(input.minSelect());
        g.setMaxSelect(input.maxSelect());
        if (input.options() != null) {
            int idx = 1;
            for (OptionInput oi : input.options()) {
                OptionItem item = new OptionItem();
                item.setGroup(g);
                item.setName(oi.name().trim());
                item.setExtraPrice(oi.extraPrice());
                item.setDefault(oi.isDefault());
                item.setAvailable(oi.available());
                item.setSortOrder(idx++);
                g.getOptions().add(item);
            }
        }
        return toDto(groupRepository.save(g));
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.MENU_CACHE, allEntries = true),
            @CacheEvict(cacheNames = CacheConfig.PRODUCT_CACHE, allEntries = true)
    })
    public OptionGroupDto update(Long id, OptionGroupInput input) {
        validateInput(input);
        OptionGroup g = groupRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy nhóm tuỳ chọn"));
        String code = input.code().trim().toUpperCase(Locale.ROOT);
        if (groupRepository.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            throw new ApiException(ErrorCode.CONFLICT, "Mã nhóm tuỳ chọn đã tồn tại");
        }
        g.setCode(code);
        g.setName(input.name().trim());
        g.setSelectionType(input.selectionType().trim().toUpperCase(Locale.ROOT));
        g.setRequired(input.required());
        g.setMinSelect(input.minSelect());
        g.setMaxSelect(input.maxSelect());

        Map<Long, OptionItem> existingById = g.getOptions().stream()
                .filter(o -> o.getId() != null)
                .collect(Collectors.toMap(OptionItem::getId, Function.identity()));
        List<OptionItem> updated = new ArrayList<>();
        if (input.options() != null) {
            int idx = 1;
            for (OptionInput oi : input.options()) {
                OptionItem item = (oi.id() != null && existingById.containsKey(oi.id()))
                        ? existingById.get(oi.id())
                        : new OptionItem();
                item.setGroup(g);
                item.setName(oi.name().trim());
                item.setExtraPrice(oi.extraPrice());
                item.setDefault(oi.isDefault());
                item.setAvailable(oi.available());
                item.setSortOrder(idx++);
                updated.add(item);
            }
        }
        g.getOptions().clear();
        g.getOptions().addAll(updated);
        return toDto(groupRepository.save(g));
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.MENU_CACHE, allEntries = true),
            @CacheEvict(cacheNames = CacheConfig.PRODUCT_CACHE, allEntries = true)
    })
    public void delete(Long id) {
        OptionGroup g = groupRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy nhóm tuỳ chọn"));
        if (pogRepository.existsByGroupId(id)) {
            throw new ApiException(ErrorCode.CONFLICT, "Nhóm tuỳ chọn đang được gắn với món");
        }
        groupRepository.delete(g);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.MENU_CACHE, allEntries = true),
            @CacheEvict(cacheNames = CacheConfig.PRODUCT_CACHE, allEntries = true)
    })
    public OptionDto toggleOptionAvailability(Long optionId, boolean available) {
        OptionItem item = optionRepository.findById(optionId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy tuỳ chọn"));
        item.setAvailable(available);
        OptionItem saved = optionRepository.save(item);
        Long groupId = saved.getGroup().getId();

        // Phát sự kiện PRODUCT_AVAILABILITY_CHANGED cho tất cả món đang dùng nhóm này
        List<ProductOptionGroup> links = pogRepository.findByGroupId(groupId);
        if (!links.isEmpty()) {
            List<Long> productIds = links.stream().map(ProductOptionGroup::getProductId).distinct().toList();
            List<Product> products = productRepository.findAllById(productIds);
            Map<Long, List<OptionGroup>> groupsByProduct = loadGroupsForProducts(productIds);
            for (Product p : products) {
                if (!p.isActive()) continue;
                List<OptionGroup> groups = groupsByProduct.getOrDefault(p.getId(), List.of());
                ProductService.Availability avail = ProductService.computeAvailability(p, groups);
                eventPublisher.publishAvailability(p.getId(), avail.available(), avail.unavailableReason());
            }
        }
        return toOptionDto(saved);
    }

    private Map<Long, List<OptionGroup>> loadGroupsForProducts(List<Long> productIds) {
        List<ProductOptionGroup> allLinks = pogRepository.findByProductIdInOrderBySortOrderAsc(productIds);
        Set<Long> groupIds = allLinks.stream().map(ProductOptionGroup::getGroupId).collect(Collectors.toSet());
        Map<Long, OptionGroup> groupMap = groupRepository.findAllById(groupIds).stream()
                .collect(Collectors.toMap(OptionGroup::getId, Function.identity()));
        Map<Long, List<OptionGroup>> result = new HashMap<>();
        for (ProductOptionGroup link : allLinks) {
            OptionGroup g = groupMap.get(link.getGroupId());
            if (g != null) {
                result.computeIfAbsent(link.getProductId(), k -> new ArrayList<>()).add(g);
            }
        }
        return result;
    }

    private void validateInput(OptionGroupInput input) {
        String type = input.selectionType().trim().toUpperCase(Locale.ROOT);
        if (!type.equals("SINGLE") && !type.equals("MULTI")) {
            throw ApiException.validation("selectionType phải là SINGLE hoặc MULTI");
        }
        if (input.minSelect() > input.maxSelect()) {
            throw ApiException.validation("minSelect không được lớn hơn maxSelect");
        }
        if (type.equals("SINGLE") && input.maxSelect() > 1) {
            throw ApiException.validation("Nhóm SINGLE chỉ được maxSelect = 1");
        }
    }

    public static OptionGroupDto toDto(OptionGroup g) {
        List<OptionDto> opts = g.getOptions().stream().map(OptionGroupService::toOptionDto).toList();
        return new OptionGroupDto(g.getId(), g.getCode(), g.getName(), g.getSelectionType(),
                g.isRequired(), g.getMinSelect(), g.getMaxSelect(), opts);
    }

    public static OptionDto toOptionDto(OptionItem o) {
        return new OptionDto(o.getId(), o.getName(), o.getExtraPrice(), o.isAvailable(), o.isDefault());
    }
}
