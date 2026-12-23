package com.example.cafe.product;

import com.cafe.common.util.TimeUtil;
import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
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
import com.example.cafe.product.service.InventoryAndReviewConsumer;
import com.example.cafe.product.service.MenuEventPublisher;
import com.example.cafe.product.service.ProductService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InventoryAvailabilityConsumerTest {

    private ObjectMapper objectMapper;
    private ProductRepository productRepository;
    private OptionItemRepository optionItemRepository;
    private OptionGroupRepository optionGroupRepository;
    private ProductOptionGroupRepository pogRepository;
    private ProcessedEventRepository processedEventRepo;
    private MenuEventPublisher eventPublisher;
    private CacheManager cacheManager;
    private Cache menuCache;
    private Cache productCache;
    private Clock clock;
    private InventoryAndReviewConsumer consumer;
    private Set<ProcessedEventId> processedStore;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        productRepository = mock(ProductRepository.class);
        optionItemRepository = mock(OptionItemRepository.class);
        optionGroupRepository = mock(OptionGroupRepository.class);
        pogRepository = mock(ProductOptionGroupRepository.class);
        processedEventRepo = mock(ProcessedEventRepository.class);
        eventPublisher = mock(MenuEventPublisher.class);
        cacheManager = mock(CacheManager.class);
        menuCache = mock(Cache.class);
        productCache = mock(Cache.class);
        clock = Clock.fixed(Instant.parse("2026-12-21T07:00:00Z"), TimeUtil.VN_ZONE);

        when(cacheManager.getCache(CacheConfig.MENU_CACHE)).thenReturn(menuCache);
        when(cacheManager.getCache(CacheConfig.PRODUCT_CACHE)).thenReturn(productCache);

        processedStore = new HashSet<>();
        when(processedEventRepo.existsById(any(ProcessedEventId.class)))
                .thenAnswer(inv -> processedStore.contains(inv.getArgument(0)));
        when(processedEventRepo.save(any(ProcessedEventEntity.class)))
                .thenAnswer(inv -> {
                    ProcessedEventEntity e = inv.getArgument(0);
                    processedStore.add(new ProcessedEventId(e.getEventId(), e.getConsumer()));
                    return e;
                });
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));
        when(optionItemRepository.save(any(OptionItem.class))).thenAnswer(inv -> inv.getArgument(0));

        consumer = new InventoryAndReviewConsumer(
                objectMapper,
                productRepository,
                optionItemRepository,
                optionGroupRepository,
                pogRepository,
                processedEventRepo,
                eventPublisher,
                cacheManager,
                clock
        );
    }

    private Product activeProduct(long id, String name) {
        Product p = new Product();
        p.setId(id);
        p.setName(name);
        p.setActive(true);
        p.setManualAvailable(true);
        p.setOutOfStock(false);
        return p;
    }

    @Test
    void outOfStockMarksProductAndOptionUnavailableAndRestockReopens() throws Exception {
        Product p1 = activeProduct(1L, "Cà phê sữa");
        Product p2 = activeProduct(2L, "Latte sữa yến mạch");

        OptionGroup milkGroup = new OptionGroup();
        milkGroup.setId(10L);
        milkGroup.setRequired(true);

        OptionItem oatMilk = new OptionItem();
        oatMilk.setId(100L);
        oatMilk.setName("Sữa yến mạch");
        oatMilk.setGroup(milkGroup);
        oatMilk.setManualAvailable(true);
        oatMilk.setStockUnavailable(false);
        milkGroup.setOptions(List.of(oatMilk));

        when(productRepository.findAllById(List.of(1L))).thenReturn(List.of(p1));
        when(productRepository.findAllById(List.of(2L))).thenReturn(List.of(p2));
        when(optionItemRepository.findAllById(List.of(100L))).thenReturn(List.of(oatMilk));
        when(pogRepository.findByGroupId(10L)).thenReturn(List.of(new ProductOptionGroup(2L, 10L, 1)));
        when(pogRepository.findByProductIdInOrderBySortOrderAsc(List.of(1L, 2L)))
                .thenReturn(List.of(new ProductOptionGroup(2L, 10L, 1)));
        when(optionGroupRepository.findAllById(Set.of(10L))).thenReturn(List.of(milkGroup));

        // 1. Nguyên liệu hết (available = false)
        EventPayloads.AvailabilityChangePayload outPayload =
                new EventPayloads.AvailabilityChangePayload(List.of(1L), List.of(100L), false);
        EventEnvelope<EventPayloads.AvailabilityChangePayload> outEnv =
                EventEnvelope.of(EventPayloads.AVAILABILITY_CHANGE, "inventory-service", "trace-out", outPayload, clock);

        consumer.onInventoryEvent(objectMapper.writeValueAsString(outEnv));

        assertTrue(p1.isOutOfStock());
        assertTrue(oatMilk.isStockUnavailable());
        assertFalse(oatMilk.isAvailable());
        assertFalse(ProductService.computeAvailability(p1, List.of()).available());
        assertEquals("OUT_OF_STOCK", ProductService.computeAvailability(p1, List.of()).unavailableReason());
        // p2 có nhóm required milkGroup mà option duy nhất đã hết -> OUT_OF_STOCK
        assertFalse(ProductService.computeAvailability(p2, List.of(milkGroup)).available());
        assertEquals("OUT_OF_STOCK", ProductService.computeAvailability(p2, List.of(milkGroup)).unavailableReason());

        verify(menuCache, times(1)).clear();
        verify(productCache, times(1)).evict(1L);
        verify(productCache, times(1)).evict(2L);
        verify(eventPublisher).publishAvailability(1L, false, "OUT_OF_STOCK");
        verify(eventPublisher).publishAvailability(2L, false, "OUT_OF_STOCK");

        // 2. Nguyên liệu có lại (available = true) -> mở lại món & option
        EventPayloads.AvailabilityChangePayload backPayload =
                new EventPayloads.AvailabilityChangePayload(List.of(1L), List.of(100L), true);
        EventEnvelope<EventPayloads.AvailabilityChangePayload> backEnv =
                EventEnvelope.of(EventPayloads.AVAILABILITY_CHANGE, "inventory-service", "trace-back", backPayload, clock);

        consumer.onInventoryEvent(objectMapper.writeValueAsString(backEnv));

        assertFalse(p1.isOutOfStock());
        assertFalse(oatMilk.isStockUnavailable());
        assertTrue(oatMilk.isAvailable());
        assertTrue(ProductService.computeAvailability(p1, List.of()).available());
        assertTrue(ProductService.computeAvailability(p2, List.of(milkGroup)).available());

        verify(eventPublisher).publishAvailability(1L, true, null);
        verify(eventPublisher).publishAvailability(2L, true, null);
    }

    @Test
    void duplicateEventIdIsProcessedOnlyOnce() throws Exception {
        Product p1 = activeProduct(1L, "Cà phê đen");
        when(productRepository.findAllById(List.of(1L))).thenReturn(List.of(p1));
        when(pogRepository.findByProductIdInOrderBySortOrderAsc(List.of(1L))).thenReturn(List.of());

        EventPayloads.AvailabilityChangePayload payload =
                new EventPayloads.AvailabilityChangePayload(List.of(1L), List.of(), false);
        EventEnvelope<EventPayloads.AvailabilityChangePayload> env = new EventEnvelope<>(
                "evt-inv-dup-1", EventPayloads.AVAILABILITY_CHANGE, 1,
                OffsetDateTime.now(clock), "trace-dup", "inventory-service", payload
        );
        String json = objectMapper.writeValueAsString(env);

        consumer.onInventoryEvent(json);
        consumer.onInventoryEvent(json); // duplicate

        verify(productRepository, times(1)).save(p1);
        verify(eventPublisher, times(1)).publishAvailability(1L, false, "OUT_OF_STOCK");
        verify(processedEventRepo, times(1)).save(any(ProcessedEventEntity.class));
    }

    @Test
    void reviewCreatedUpdatesProductRatingAndEvictsCache() throws Exception {
        Product p = activeProduct(5L, "Trà đào");
        p.setRatingAvg(4.0);
        p.setRatingCount(2);
        when(productRepository.findById(5L)).thenReturn(Optional.of(p));

        EventPayloads.ReviewEventPayload payload = new EventPayloads.ReviewEventPayload(
                10L, 100L, 5L, 5, false, "An", "MC-261221-0001", "Rất ngon"
        );
        EventEnvelope<EventPayloads.ReviewEventPayload> env =
                EventEnvelope.of(EventPayloads.REVIEW_CREATED, "marketing-service", "trace-rev", payload, clock);

        consumer.onReviewEvent(objectMapper.writeValueAsString(env));

        assertEquals(3, p.getRatingCount());
        assertEquals(4.33, p.getRatingAvg(), 0.001);
        verify(productRepository).save(p);
        verify(menuCache).clear();
        verify(productCache).evict(5L);
    }
}
