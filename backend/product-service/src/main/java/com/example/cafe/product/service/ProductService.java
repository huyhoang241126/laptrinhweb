package com.example.cafe.product.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.example.cafe.product.config.CacheConfig;
import com.example.cafe.product.dto.ProductDtos.*;
import com.example.cafe.product.entity.OptionGroup;
import com.example.cafe.product.entity.OptionItem;
import com.example.cafe.product.entity.Product;
import com.example.cafe.product.entity.ProductOptionGroup;
import com.example.cafe.product.repository.CategoryRepository;
import com.example.cafe.product.repository.OptionGroupRepository;
import com.example.cafe.product.repository.ProductOptionGroupRepository;
import com.example.cafe.product.repository.ProductRepository;
import com.example.cafe.product.util.TextNormalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ProductService {
    private static final Logger log = LoggerFactory.getLogger(ProductService.class);

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final OptionGroupRepository optionGroupRepository;
    private final ProductOptionGroupRepository pogRepository;
    private final MenuEventPublisher eventPublisher;
    private final ImageStorageService imageStorageService;

    public ProductService(ProductRepository productRepository,
                          CategoryRepository categoryRepository,
                          OptionGroupRepository optionGroupRepository,
                          ProductOptionGroupRepository pogRepository,
                          MenuEventPublisher eventPublisher,
                          ImageStorageService imageStorageService) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.optionGroupRepository = optionGroupRepository;
        this.pogRepository = pogRepository;
        this.eventPublisher = eventPublisher;
        this.imageStorageService = imageStorageService;
    }

    public record Availability(boolean available, String unavailableReason) {}

    public static Availability computeAvailability(Product p, List<OptionGroup> groups) {
        if (!p.isActive() || !p.isManualAvailable()) {
            return new Availability(false, "MANUAL");
        }
        if (p.isOutOfStock()) {
            return new Availability(false, "OUT_OF_STOCK");
        }
        if (groups != null) {
            for (OptionGroup g : groups) {
                if (g.isRequired()) {
                    boolean anyAvailable = g.getOptions().stream().anyMatch(OptionItem::isAvailable);
                    if (!anyAvailable) {
                        return new Availability(false, "OUT_OF_STOCK");
                    }
                }
            }
        }
        return new Availability(true, null);
    }

    @Transactional(readOnly = true)
    @Cacheable(
            cacheNames = CacheConfig.MENU_CACHE,
            key = "'search:' + #categoryId + ':' + #q + ':' + #minPrice + ':' + #maxPrice + ':' + #tagsCsv + ':' + #flavorsCsv + ':' + #availableOnly + ':' + #sort + ':' + #page + ':' + #size",
            sync = true
    )
    public PageResponse<ProductSummaryDto> search(
            Long categoryId,
            String q,
            Long minPrice,
            Long maxPrice,
            String tagsCsv,
            String flavorsCsv,
            Boolean availableOnly,
            String sort,
            int page,
            int size
    ) {
        log.debug("Cache miss: loading menu search from DB (categoryId={}, q={}, page={}, size={})",
                categoryId, q, page, size);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));

        List<Product> activeProducts = productRepository.findByActiveTrue();
        Map<Long, List<OptionGroup>> groupsByProduct = loadGroupsMap(activeProducts);

        List<ProductSummaryDto> filtered = filterAndSort(
                activeProducts, groupsByProduct, categoryId, q, minPrice, maxPrice,
                TextNormalizer.parseCsv(tagsCsv), TextNormalizer.parseCsv(flavorsCsv),
                Boolean.TRUE.equals(availableOnly), sort
        );
        int from = Math.min(safePage * safeSize, filtered.size());
        int to = Math.min(from + safeSize, filtered.size());
        return PageResponse.of(new ArrayList<>(filtered.subList(from, to)), safePage, safeSize, filtered.size());
    }

    /** Hàm thuần giúp tái sử dụng và unit test dễ dàng. */
    public static List<ProductSummaryDto> filterAndSort(
            List<Product> products,
            Map<Long, List<OptionGroup>> groupsByProduct,
            Long categoryId,
            String q,
            Long minPrice,
            Long maxPrice,
            List<String> requiredTags,
            List<String> requiredFlavors,
            boolean availableOnly,
            String sort
    ) {
        String qNorm = TextNormalizer.normalize(q);
        Set<String> reqTags = requiredTags.stream().map(s -> s.toUpperCase(Locale.ROOT)).collect(Collectors.toSet());
        Set<String> reqFlavors = requiredFlavors.stream().map(s -> s.toUpperCase(Locale.ROOT)).collect(Collectors.toSet());

        List<ProductSummaryDto> list = new ArrayList<>();
        for (Product p : products) {
            if (!p.isActive()) continue;
            if (categoryId != null && !categoryId.equals(p.getCategoryId())) continue;
            if (minPrice != null && p.getBasePrice() < minPrice) continue;
            if (maxPrice != null && p.getBasePrice() > maxPrice) continue;

            if (!qNorm.isEmpty()) {
                String nameNorm = p.getNameSearch() != null && !p.getNameSearch().isBlank()
                        ? p.getNameSearch()
                        : TextNormalizer.normalize(p.getName());
                String descNorm = TextNormalizer.normalize(p.getShortDescription());
                if (!nameNorm.contains(qNorm) && !descNorm.contains(qNorm)) continue;
            }

            List<String> pTags = TextNormalizer.parseCsv(p.getDietaryTags());
            if (!reqTags.isEmpty()) {
                Set<String> upperTags = pTags.stream().map(s -> s.toUpperCase(Locale.ROOT)).collect(Collectors.toSet());
                if (!upperTags.containsAll(reqTags)) continue;
            }

            List<String> pFlavors = TextNormalizer.parseCsv(p.getFlavorTags());
            if (!reqFlavors.isEmpty()) {
                Set<String> upperFlavors = pFlavors.stream().map(s -> s.toUpperCase(Locale.ROOT)).collect(Collectors.toSet());
                if (!upperFlavors.containsAll(reqFlavors)) continue;
            }

            List<OptionGroup> groups = groupsByProduct.getOrDefault(p.getId(), List.of());
            Availability avail = computeAvailability(p, groups);
            if (availableOnly && !avail.available()) continue;

            list.add(toSummaryDto(p, avail));
        }

        Comparator<ProductSummaryDto> secondary = switch (sort == null ? "" : sort.trim().toLowerCase(Locale.ROOT)) {
            case "name,asc" -> Comparator.comparing(d -> TextNormalizer.normalize(d.name()));
            case "name,desc" -> Comparator.comparing((ProductSummaryDto d) -> TextNormalizer.normalize(d.name())).reversed();
            case "price,asc" -> Comparator.comparingLong(ProductSummaryDto::basePrice);
            case "price,desc" -> Comparator.comparingLong(ProductSummaryDto::basePrice).reversed();
            case "rating,desc" -> Comparator.comparingDouble(ProductSummaryDto::ratingAvg).reversed()
                    .thenComparing(Comparator.comparingInt(ProductSummaryDto::ratingCount).reversed());
            case "rating,asc" -> Comparator.comparingDouble(ProductSummaryDto::ratingAvg);
            default -> Comparator.comparingLong(ProductSummaryDto::id);
        };

        // Mặc định món còn hàng lên trước
        list.sort(Comparator.comparing(ProductSummaryDto::available).reversed().thenComparing(secondary));
        return list;
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.PRODUCT_CACHE, key = "#id", sync = true)
    public ProductDto getById(Long id) {
        log.debug("Cache miss: loading product id={} from DB", id);
        Product p = productRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy món"));
        if (!p.isActive()) {
            throw ApiException.notFound("Không tìm thấy món");
        }
        List<OptionGroup> groups = loadGroupsForProduct(p.getId());
        return toDetailDto(p, groups);
    }

    @Transactional(readOnly = true)
    public ProductDto getByIdForAdmin(Long id) {
        Product p = productRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy món"));
        List<OptionGroup> groups = loadGroupsForProduct(p.getId());
        return toDetailDto(p, groups);
    }

    @Transactional(readOnly = true)
    public List<ProductSummaryDto> getSummaries(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Long> distinctIds = ids.stream().filter(Objects::nonNull).distinct().toList();
        List<Product> found = productRepository.findAllById(distinctIds);
        Map<Long, Product> byId = found.stream()
                .filter(Product::isActive)
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        Map<Long, List<OptionGroup>> groupsMap = loadGroupsMap(new ArrayList<>(byId.values()));

        List<ProductSummaryDto> result = new ArrayList<>();
        for (Long id : distinctIds) {
            Product p = byId.get(id);
            if (p != null) {
                Availability avail = computeAvailability(p, groupsMap.getOrDefault(p.getId(), List.of()));
                result.add(toSummaryDto(p, avail));
            }
        }
        return result;
    }

    @Transactional(readOnly = true)
    public List<ProductSummaryDto> queryForQuiz(ProductQueryRequest req) {
        List<Product> active = productRepository.findByActiveTrue();
        Map<Long, List<OptionGroup>> groupsMap = loadGroupsMap(active);
        return queryForQuizPure(active, groupsMap, req);
    }

    public static List<ProductSummaryDto> queryForQuizPure(
            List<Product> products,
            Map<Long, List<OptionGroup>> groupsMap,
            ProductQueryRequest req
    ) {
        int limit = (req != null && req.limit() != null && req.limit() > 0) ? Math.min(req.limit(), 50) : 10;
        Set<String> reqFlavors = (req == null || req.flavorTags() == null) ? Set.of()
                : req.flavorTags().stream().filter(Objects::nonNull)
                        .map(s -> s.trim().toUpperCase(Locale.ROOT)).filter(s -> !s.isEmpty())
                        .collect(Collectors.toSet());
        Set<String> reqDietary = (req == null || req.dietaryTags() == null) ? Set.of()
                : req.dietaryTags().stream().filter(Objects::nonNull)
                        .map(s -> s.trim().toUpperCase(Locale.ROOT)).filter(s -> !s.isEmpty())
                        .collect(Collectors.toSet());
        String caffeine = req == null || req.caffeine() == null ? "" : req.caffeine().trim().toUpperCase(Locale.ROOT);
        String sweetness = req == null || req.sweetness() == null ? "" : req.sweetness().trim().toUpperCase(Locale.ROOT);
        String milk = req == null || req.milk() == null ? "" : req.milk().trim().toUpperCase(Locale.ROOT);

        record Scored(ProductSummaryDto dto, int score, int popularity) {}
        List<Scored> scored = new ArrayList<>();

        for (Product p : products) {
            if (!p.isActive()) continue;
            Availability avail = computeAvailability(p, groupsMap.getOrDefault(p.getId(), List.of()));
            if (!avail.available()) continue;

            Set<String> pDietary = TextNormalizer.parseCsv(p.getDietaryTags()).stream()
                    .map(s -> s.toUpperCase(Locale.ROOT)).collect(Collectors.toSet());
            Set<String> pFlavors = TextNormalizer.parseCsv(p.getFlavorTags()).stream()
                    .map(s -> s.toUpperCase(Locale.ROOT)).collect(Collectors.toSet());

            if (!reqDietary.isEmpty() && !pDietary.containsAll(reqDietary)) {
                continue;
            }

            int caf = p.getCaffeineMg() == null ? 0 : p.getCaffeineMg();
            if ("NONE".equals(caffeine) || "ZERO".equals(caffeine) || "CAFFEINE_FREE".equals(caffeine)) {
                if (caf > 0) continue;
            } else if ("LOW".equals(caffeine)) {
                if (caf > 50) continue;
            } else if ("MEDIUM".equals(caffeine)) {
                if (caf < 25 || caf > 95) continue;
            } else if ("HIGH".equals(caffeine)) {
                if (caf < 75) continue;
            }

            if (("NONE".equals(milk) || "NO".equals(milk) || "DAIRY_FREE".equals(milk))
                    && (pFlavors.contains("MILKY") || pFlavors.contains("CREAMY")) && !pDietary.contains("DAIRY_FREE")) {
                continue;
            }

            int score = 0;
            for (String f : reqFlavors) {
                if (pFlavors.contains(f)) score += 3;
            }
            if ("LOW".equals(sweetness) && (pDietary.contains("LOW_SUGAR") || !pFlavors.contains("SWEET"))) {
                score += 2;
            } else if (("HIGH".equals(sweetness) || "SWEET".equals(sweetness)) && pFlavors.contains("SWEET")) {
                score += 2;
            }
            if (("YES".equals(milk) || "MILKY".equals(milk) || "HIGH".equals(milk))
                    && (pFlavors.contains("MILKY") || pFlavors.contains("CREAMY"))) {
                score += 2;
            }

            scored.add(new Scored(toSummaryDto(p, avail), score, p.getPopularityScore()));
        }

        scored.sort(Comparator.comparingInt(Scored::score).reversed()
                .thenComparing(Comparator.comparingInt(Scored::popularity).reversed())
                .thenComparing(s -> s.dto().ratingAvg(), Comparator.reverseOrder()));

        return scored.stream().limit(limit).map(Scored::dto).toList();
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.MENU_CACHE, allEntries = true)
    public ProductDto create(ProductInput input) {
        if (!categoryRepository.existsById(input.categoryId())) {
            throw ApiException.validation("Danh mục không tồn tại");
        }
        String name = input.name().trim();
        String slug = (input.slug() == null || input.slug().isBlank())
                ? TextNormalizer.slugify(name)
                : TextNormalizer.slugify(input.slug());
        if (productRepository.existsBySlugIgnoreCase(slug)) {
            throw new ApiException(ErrorCode.CONFLICT, "Slug món đã tồn tại");
        }

        Product p = new Product();
        applyInput(p, input, name, slug);
        Product saved = productRepository.save(p);
        List<OptionGroup> groups = syncOptionGroups(saved.getId(), input.optionGroupIds());
        eventPublisher.publishProductChanged(saved, "CREATED");
        return toDetailDto(saved, groups);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.MENU_CACHE, allEntries = true),
            @CacheEvict(cacheNames = CacheConfig.PRODUCT_CACHE, key = "#id")
    })
    public ProductDto update(Long id, ProductInput input, AuthContext actor) {
        Product p = productRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy món"));
        if (!categoryRepository.existsById(input.categoryId())) {
            throw ApiException.validation("Danh mục không tồn tại");
        }
        String name = input.name().trim();
        String slug = (input.slug() == null || input.slug().isBlank())
                ? TextNormalizer.slugify(name)
                : TextNormalizer.slugify(input.slug());
        if (productRepository.existsBySlugIgnoreCaseAndIdNot(slug, id)) {
            throw new ApiException(ErrorCode.CONFLICT, "Slug món đã tồn tại");
        }

        long oldPrice = p.getBasePrice();
        applyInput(p, input, name, slug);
        Product saved = productRepository.save(p);
        eventPublisher.publishProductChanged(saved, "UPDATED");
        if (oldPrice != saved.getBasePrice()) {
            log.info("AUDIT PRICE_CHANGE productId={} actorId={} oldPrice={} newPrice={}",
                    saved.getId(), actor != null ? actor.userId() : null, oldPrice, saved.getBasePrice());
            eventPublisher.publishAudit(
                    actor,
                    "PRICE_CHANGE",
                    "PRODUCT",
                    String.valueOf(saved.getId()),
                    Map.of("name", saved.getName(), "basePrice", oldPrice),
                    Map.of("name", saved.getName(), "basePrice", saved.getBasePrice()),
                    null
            );
        }
        List<OptionGroup> groups = syncOptionGroups(saved.getId(), input.optionGroupIds());
        return toDetailDto(saved, groups);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.MENU_CACHE, allEntries = true),
            @CacheEvict(cacheNames = CacheConfig.PRODUCT_CACHE, key = "#id")
    })
    public void softDelete(Long id, AuthContext actor) {
        Product p = productRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy món"));
        Map<String, Object> before = Map.of(
                "name", p.getName(),
                "basePrice", p.getBasePrice(),
                "active", p.isActive()
        );
        p.setActive(false);
        Product saved = productRepository.save(p);
        eventPublisher.publishProductChanged(saved, "DELETED");
        eventPublisher.publishAudit(
                actor,
                "MENU_DELETE",
                "PRODUCT",
                String.valueOf(saved.getId()),
                before,
                Map.of("name", saved.getName(), "basePrice", saved.getBasePrice(), "active", false),
                null
        );
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.MENU_CACHE, allEntries = true),
            @CacheEvict(cacheNames = CacheConfig.PRODUCT_CACHE, key = "#id")
    })
    public ImageUploadResponse uploadImage(Long id, MultipartFile file) {
        Product p = productRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy món"));
        String imageUrl = imageStorageService.storeProductImage(id, file);
        p.setImageUrl(imageUrl);
        Product saved = productRepository.save(p);
        eventPublisher.publishProductChanged(saved, "IMAGE_UPDATED");
        return new ImageUploadResponse(imageUrl);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.MENU_CACHE, allEntries = true),
            @CacheEvict(cacheNames = CacheConfig.PRODUCT_CACHE, key = "#id")
    })
    public ProductSummaryDto toggleAvailability(Long id, boolean available) {
        Product p = productRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy món"));
        p.setManualAvailable(available);
        Product saved = productRepository.save(p);
        List<OptionGroup> groups = loadGroupsForProduct(saved.getId());
        Availability computed = computeAvailability(saved, groups);
        eventPublisher.publishAvailability(saved.getId(), computed.available(), computed.unavailableReason());
        return toSummaryDto(saved, computed);
    }

    public List<OptionGroup> loadGroupsForProduct(Long productId) {
        List<ProductOptionGroup> links = pogRepository.findByProductIdOrderBySortOrderAsc(productId);
        if (links.isEmpty()) return List.of();
        List<Long> groupIds = links.stream().map(ProductOptionGroup::getGroupId).toList();
        Map<Long, OptionGroup> map = optionGroupRepository.findAllById(groupIds).stream()
                .collect(Collectors.toMap(OptionGroup::getId, Function.identity()));
        List<OptionGroup> result = new ArrayList<>();
        for (ProductOptionGroup l : links) {
            OptionGroup g = map.get(l.getGroupId());
            if (g != null) result.add(g);
        }
        return result;
    }

    public Map<Long, List<OptionGroup>> loadGroupsMap(List<Product> products) {
        if (products.isEmpty()) return Map.of();
        List<Long> ids = products.stream().map(Product::getId).toList();
        List<ProductOptionGroup> links = pogRepository.findByProductIdInOrderBySortOrderAsc(ids);
        if (links.isEmpty()) return Map.of();
        Set<Long> groupIds = links.stream().map(ProductOptionGroup::getGroupId).collect(Collectors.toSet());
        Map<Long, OptionGroup> groupMap = optionGroupRepository.findAllById(groupIds).stream()
                .collect(Collectors.toMap(OptionGroup::getId, Function.identity()));
        Map<Long, List<OptionGroup>> result = new HashMap<>();
        for (ProductOptionGroup l : links) {
            OptionGroup g = groupMap.get(l.getGroupId());
            if (g != null) {
                result.computeIfAbsent(l.getProductId(), k -> new ArrayList<>()).add(g);
            }
        }
        return result;
    }

    private void applyInput(Product p, ProductInput input, String name, String slug) {
        p.setName(name);
        p.setNameSearch(TextNormalizer.normalize(name));
        p.setSlug(slug);
        p.setShortDescription(input.shortDescription() == null ? "" : input.shortDescription().trim());
        p.setDescription(input.description() == null ? "" : input.description().trim());
        p.setImageUrl(input.imageUrl());
        p.setCategoryId(input.categoryId());
        p.setBasePrice(input.basePrice());
        p.setDietaryTags(TextNormalizer.toCsv(input.dietaryTags()));
        p.setFlavorTags(TextNormalizer.toCsv(input.flavorTags()));
        p.setCaffeineMg(input.caffeineMg());
        p.setPrepSeconds(input.prepSeconds());
        p.setActive(input.active());
    }

    private List<OptionGroup> syncOptionGroups(Long productId, List<Long> groupIds) {
        pogRepository.deleteByProductId(productId);
        pogRepository.flush();
        if (groupIds == null || groupIds.isEmpty()) return List.of();
        List<Long> uniqueIds = groupIds.stream().filter(Objects::nonNull).distinct().toList();
        Map<Long, OptionGroup> found = optionGroupRepository.findAllById(uniqueIds).stream()
                .collect(Collectors.toMap(OptionGroup::getId, Function.identity()));
        List<OptionGroup> ordered = new ArrayList<>();
        int idx = 1;
        for (Long gid : uniqueIds) {
            OptionGroup g = found.get(gid);
            if (g == null) {
                throw ApiException.validation("Nhóm tuỳ chọn không tồn tại: " + gid);
            }
            pogRepository.save(new ProductOptionGroup(productId, gid, idx++));
            ordered.add(g);
        }
        return ordered;
    }

    public static ProductSummaryDto toSummaryDto(Product p, Availability avail) {
        return new ProductSummaryDto(
                p.getId(), p.getName(), p.getSlug(), p.getShortDescription(), p.getImageUrl(),
                p.getCategoryId(), p.getBasePrice(),
                TextNormalizer.parseCsv(p.getDietaryTags()),
                TextNormalizer.parseCsv(p.getFlavorTags()),
                p.getCaffeineMg(),
                avail.available(), avail.unavailableReason(),
                p.getRatingAvg(), p.getRatingCount()
        );
    }

    public static ProductDto toDetailDto(Product p, List<OptionGroup> groups) {
        Availability avail = computeAvailability(p, groups);
        List<OptionGroupDto> groupDtos = groups.stream().map(OptionGroupService::toDto).toList();
        return new ProductDto(
                p.getId(), p.getName(), p.getSlug(), p.getShortDescription(), p.getImageUrl(),
                p.getCategoryId(), p.getBasePrice(),
                TextNormalizer.parseCsv(p.getDietaryTags()),
                TextNormalizer.parseCsv(p.getFlavorTags()),
                p.getCaffeineMg(),
                avail.available(), avail.unavailableReason(),
                p.getRatingAvg(), p.getRatingCount(),
                p.getDescription(), p.getPrepSeconds(),
                groupDtos, p.isActive()
        );
    }
}
