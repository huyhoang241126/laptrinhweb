package com.example.cafe.product.service;

import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.product.config.CacheConfig;
import com.example.cafe.product.entity.OptionGroup;
import com.example.cafe.product.entity.OptionItem;
import com.example.cafe.product.entity.ProcessedEventEntity;
import com.example.cafe.product.entity.ProcessedEventId;
import com.example.cafe.product.entity.Product;
import com.example.cafe.product.entity.ProductOptionGroup;
import com.example.cafe.product.repository.OptionGroupRepository;
import com.example.cafe.product.repository.OptionItemRepository;
import com.example.cafe.product.repository.ProcessedEventRepository;
import com.example.cafe.product.repository.ProductOptionGroupRepository;
import com.example.cafe.product.repository.ProductRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Kafka consumer Tầng 2 cho product-service (B6.1, H8.2, H8.4):
 * - Nghe `inventory.events` (`AVAILABILITY_CHANGE`): cập nhật `product.outOfStock` & `option.stockUnavailable`,
 *   xoá cache `menu`/`product`, phát `menu.events` `PRODUCT_AVAILABILITY_CHANGED` cho mọi món bị ảnh hưởng.
 * - Nghe `review.events` (`REVIEW_CREATED` / `REVIEW_UPDATED`): cập nhật `ratingAvg`/`ratingCount` trên sản phẩm,
 *   xoá cache `product`/`menu`.
 * - Idempotent qua bảng `processed_event`.
 */
@Component
public class InventoryAndReviewConsumer {
    private static final Logger log = LoggerFactory.getLogger(InventoryAndReviewConsumer.class);

    public static final String INVENTORY_CONSUMER_ID = "product-inventory-consumer";
    public static final String REVIEW_CONSUMER_ID = "product-review-consumer";

    private final ObjectMapper objectMapper;
    private final ProductRepository productRepository;
    private final OptionItemRepository optionItemRepository;
    private final OptionGroupRepository optionGroupRepository;
    private final ProductOptionGroupRepository pogRepository;
    private final ProcessedEventRepository processedEventRepo;
    private final MenuEventPublisher eventPublisher;
    private final CacheManager cacheManager;
    private final Clock clock;

    @Autowired
    public InventoryAndReviewConsumer(ObjectMapper objectMapper,
                                      ProductRepository productRepository,
                                      OptionItemRepository optionItemRepository,
                                      OptionGroupRepository optionGroupRepository,
                                      ProductOptionGroupRepository pogRepository,
                                      ProcessedEventRepository processedEventRepo,
                                      MenuEventPublisher eventPublisher,
                                      @Autowired(required = false) CacheManager cacheManager,
                                      Clock clock) {
        this.objectMapper = objectMapper;
        this.productRepository = productRepository;
        this.optionItemRepository = optionItemRepository;
        this.optionGroupRepository = optionGroupRepository;
        this.pogRepository = pogRepository;
        this.processedEventRepo = processedEventRepo;
        this.eventPublisher = eventPublisher;
        this.cacheManager = cacheManager;
        this.clock = clock;
    }

    @KafkaListener(
            id = INVENTORY_CONSUMER_ID,
            topics = Topics.INVENTORY_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:product-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    @Transactional
    public void onInventoryEvent(String message) throws Exception {
        processEnvelope(message, INVENTORY_CONSUMER_ID, this::handleInventoryEvent);
    }

    @KafkaListener(
            id = REVIEW_CONSUMER_ID,
            topics = Topics.REVIEW_EVENTS,
            groupId = "${spring.kafka.consumer.group-id:product-service}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    @Transactional
    public void onReviewEvent(String message) throws Exception {
        processEnvelope(message, REVIEW_CONSUMER_ID, this::handleReviewEvent);
    }

    @FunctionalInterface
    private interface EnvelopeHandler {
        void handle(EventEnvelope<JsonNode> envelope) throws Exception;
    }

    private void processEnvelope(String message, String consumerName, EnvelopeHandler handler) throws Exception {
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Empty Kafka message");
        }
        EventEnvelope<JsonNode> envelope = objectMapper.readValue(
                message, new TypeReference<EventEnvelope<JsonNode>>() {}
        );
        if (envelope == null || envelope.eventId() == null || envelope.eventId().isBlank()) {
            throw new IllegalArgumentException("Missing eventId in EventEnvelope");
        }
        if (envelope.eventType() == null || envelope.eventType().isBlank()) {
            throw new IllegalArgumentException("Missing eventType in EventEnvelope");
        }

        String previousTraceId = MDC.get("traceId");
        try {
            if (envelope.traceId() != null && !envelope.traceId().isBlank()) {
                MDC.put("traceId", envelope.traceId());
            }

            ProcessedEventId pk = new ProcessedEventId(envelope.eventId(), consumerName);
            if (processedEventRepo.existsById(pk)) {
                log.debug("Duplicate event {} for consumer {} ignored", envelope.eventId(), consumerName);
                return;
            }

            handler.handle(envelope);
            processedEventRepo.save(new ProcessedEventEntity(envelope.eventId(), consumerName, clock.instant()));
        } finally {
            if (previousTraceId != null) {
                MDC.put("traceId", previousTraceId);
            } else {
                MDC.remove("traceId");
            }
        }
    }

    private void handleInventoryEvent(EventEnvelope<JsonNode> envelope) throws Exception {
        if (!EventPayloads.AVAILABILITY_CHANGE.equals(envelope.eventType())) {
            log.debug("Ignored inventory.events eventType={}", envelope.eventType());
            return;
        }
        JsonNode raw = envelope.payload();
        if (raw == null || raw.isNull()) return;

        EventPayloads.AvailabilityChangePayload payload = objectMapper.treeToValue(
                raw, EventPayloads.AvailabilityChangePayload.class);
        if (payload == null) return;

        boolean stockUnavailable = !payload.available();
        Set<Long> affectedProductIds = new LinkedHashSet<>();
        Map<Long, Product> loadedProducts = new LinkedHashMap<>();

        if (payload.productIds() != null && !payload.productIds().isEmpty()) {
            List<Long> pids = payload.productIds().stream().filter(Objects::nonNull).distinct().toList();
            if (!pids.isEmpty()) {
                List<Product> products = productRepository.findAllById(pids);
                for (Product p : products) {
                    p.setOutOfStock(stockUnavailable);
                    Product saved = productRepository.save(p);
                    loadedProducts.put(saved.getId(), saved);
                    affectedProductIds.add(saved.getId());
                }
            }
        }

        Set<Long> affectedGroupIds = new LinkedHashSet<>();
        if (payload.optionIds() != null && !payload.optionIds().isEmpty()) {
            List<Long> oids = payload.optionIds().stream().filter(Objects::nonNull).distinct().toList();
            if (!oids.isEmpty()) {
                List<OptionItem> options = optionItemRepository.findAllById(oids);
                for (OptionItem opt : options) {
                    opt.setStockUnavailable(stockUnavailable);
                    OptionItem saved = optionItemRepository.save(opt);
                    if (saved.getGroup() != null && saved.getGroup().getId() != null) {
                        affectedGroupIds.add(saved.getGroup().getId());
                    }
                }
            }
        }

        for (Long groupId : affectedGroupIds) {
            List<ProductOptionGroup> links = pogRepository.findByGroupId(groupId);
            for (ProductOptionGroup link : links) {
                if (link.getProductId() != null) {
                    affectedProductIds.add(link.getProductId());
                }
            }
        }

        if (affectedProductIds.isEmpty()) {
            return;
        }

        List<Long> missingProductIds = affectedProductIds.stream()
                .filter(id -> !loadedProducts.containsKey(id))
                .toList();
        if (!missingProductIds.isEmpty()) {
            for (Product p : productRepository.findAllById(missingProductIds)) {
                loadedProducts.put(p.getId(), p);
            }
        }

        evictCaches(affectedProductIds);

        List<Long> activeIds = affectedProductIds.stream()
                .map(loadedProducts::get)
                .filter(p -> p != null && p.isActive())
                .map(Product::getId)
                .toList();
        if (activeIds.isEmpty()) {
            return;
        }

        Map<Long, List<OptionGroup>> groupsByProduct = loadGroupsForProducts(activeIds);
        for (Long pid : activeIds) {
            Product p = loadedProducts.get(pid);
            List<OptionGroup> groups = groupsByProduct.getOrDefault(pid, List.of());
            ProductService.Availability avail = ProductService.computeAvailability(p, groups);
            eventPublisher.publishAvailability(p.getId(), avail.available(), avail.unavailableReason());
        }
    }

    private void handleReviewEvent(EventEnvelope<JsonNode> envelope) throws Exception {
        String eventType = envelope.eventType();
        if (!EventPayloads.REVIEW_CREATED.equals(eventType) && !EventPayloads.REVIEW_UPDATED.equals(eventType)) {
            log.debug("Ignored review.events eventType={}", eventType);
            return;
        }
        JsonNode raw = envelope.payload();
        if (raw == null || raw.isNull()) return;

        EventPayloads.ReviewEventPayload payload = objectMapper.treeToValue(
                raw, EventPayloads.ReviewEventPayload.class);
        if (payload == null || payload.productId() == null) {
            return;
        }

        Product product = productRepository.findById(payload.productId()).orElse(null);
        if (product == null) {
            return;
        }

        if (EventPayloads.REVIEW_CREATED.equals(eventType)) {
            if (payload.hidden()) {
                return;
            }
            int oldCount = product.getRatingCount();
            double oldAvg = product.getRatingAvg();
            int newCount = oldCount + 1;
            double newAvg = round2((oldAvg * oldCount + payload.rating()) / newCount);
            product.setRatingCount(newCount);
            product.setRatingAvg(newAvg);
            productRepository.save(product);
            evictCaches(List.of(product.getId()));
        } else {
            // REVIEW_UPDATED
            if (!payload.hidden()) {
                if (product.getRatingCount() == 0) {
                    product.setRatingCount(1);
                    product.setRatingAvg(round2(payload.rating()));
                    productRepository.save(product);
                }
                evictCaches(List.of(product.getId()));
            } else if (product.getRatingCount() > 0) {
                int oldCount = product.getRatingCount();
                if (oldCount <= 1) {
                    product.setRatingCount(0);
                    product.setRatingAvg(0.0);
                } else {
                    int newCount = oldCount - 1;
                    double avg = (product.getRatingAvg() * oldCount - payload.rating()) / newCount;
                    product.setRatingCount(newCount);
                    product.setRatingAvg(Math.max(0.0, Math.min(5.0, round2(avg))));
                }
                productRepository.save(product);
                evictCaches(List.of(product.getId()));
            }
        }
    }

    private Map<Long, List<OptionGroup>> loadGroupsForProducts(List<Long> productIds) {
        if (productIds.isEmpty()) return Map.of();
        List<ProductOptionGroup> allLinks = pogRepository.findByProductIdInOrderBySortOrderAsc(productIds);
        if (allLinks == null || allLinks.isEmpty()) return Map.of();
        Set<Long> groupIds = allLinks.stream().map(ProductOptionGroup::getGroupId).collect(Collectors.toSet());
        Map<Long, OptionGroup> groupMap = optionGroupRepository.findAllById(groupIds).stream()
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

    private void evictCaches(Collection<Long> productIds) {
        if (cacheManager == null) return;
        try {
            Cache menuCache = cacheManager.getCache(CacheConfig.MENU_CACHE);
            if (menuCache != null) {
                menuCache.clear();
            }
            Cache productCache = cacheManager.getCache(CacheConfig.PRODUCT_CACHE);
            if (productCache != null) {
                for (Long pid : productIds) {
                    if (pid != null) {
                        productCache.evict(pid);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Cache eviction failed (fail-open): {}", e.getMessage());
        }
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
