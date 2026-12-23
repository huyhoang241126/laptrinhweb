package com.example.cafe.product;

import com.cafe.common.web.PageResponse;
import com.example.cafe.product.config.CacheConfig;
import com.example.cafe.product.dto.ProductDtos.*;
import com.example.cafe.product.entity.Product;
import com.example.cafe.product.repository.CategoryRepository;
import com.example.cafe.product.repository.OptionGroupRepository;
import com.example.cafe.product.repository.ProductOptionGroupRepository;
import com.example.cafe.product.repository.ProductRepository;
import com.example.cafe.product.service.ImageStorageService;
import com.example.cafe.product.service.MenuEventPublisher;
import com.example.cafe.product.service.PriceCheckService;
import com.example.cafe.product.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Lab 8: Chứng minh PriceCheckService.resolve() KHÔNG bao giờ đọc giá cũ từ Spring Cache
 * (kể cả khi cache "product" và "menu" đang chứa giá A cũ) mà luôn truy vấn trực tiếp DB (giá B).
 */
class PriceCheckNoCacheTest {

    private static final long PRODUCT_ID = 10L;
    private static final long STALE_CACHED_PRICE = 29_000L;
    private static final long FRESH_DB_PRICE = 45_000L;

    @Configuration
    @EnableCaching
    static class TestCacheConfig {
        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager(CacheConfig.PRODUCT_CACHE, CacheConfig.MENU_CACHE);
        }

        @Bean
        ProductRepository productRepository() {
            return mock(ProductRepository.class);
        }

        @Bean
        CategoryRepository categoryRepository() {
            return mock(CategoryRepository.class);
        }

        @Bean
        OptionGroupRepository optionGroupRepository() {
            return mock(OptionGroupRepository.class);
        }

        @Bean
        ProductOptionGroupRepository pogRepository() {
            return mock(ProductOptionGroupRepository.class);
        }

        @Bean
        MenuEventPublisher menuEventPublisher() {
            return mock(MenuEventPublisher.class);
        }

        @Bean
        ImageStorageService imageStorageService() {
            return mock(ImageStorageService.class);
        }

        @Bean
        ProductService productService(ProductRepository productRepository,
                                      CategoryRepository categoryRepository,
                                      OptionGroupRepository optionGroupRepository,
                                      ProductOptionGroupRepository pogRepository,
                                      MenuEventPublisher eventPublisher,
                                      ImageStorageService imageStorageService) {
            return new ProductService(
                    productRepository, categoryRepository, optionGroupRepository,
                    pogRepository, eventPublisher, imageStorageService);
        }

        @Bean
        PriceCheckService priceCheckService(ProductRepository productRepository, ProductService productService) {
            return new PriceCheckService(productRepository, productService);
        }
    }

    @Test
    void resolveAlwaysReadsFreshPriceFromDbIgnoringStaleCache() {
        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext(TestCacheConfig.class)) {
            CacheManager cacheManager = ctx.getBean(CacheManager.class);
            ProductRepository productRepo = ctx.getBean(ProductRepository.class);
            ProductOptionGroupRepository pogRepo = ctx.getBean(ProductOptionGroupRepository.class);
            ProductService productService = ctx.getBean(ProductService.class);
            PriceCheckService priceCheckService = ctx.getBean(PriceCheckService.class);

            // 1. Nạp giá cũ A (29.000) vào cả cache "product" và "menu"
            ProductDto staleProductDto = new ProductDto(
                    PRODUCT_ID, "Cà phê sữa đá", "ca-phe-sua-da", "Đậm đà", null,
                    1L, STALE_CACHED_PRICE, List.of(), List.of(), 80,
                    true, null, 4.8, 12, "Mô tả", 120, List.of(), true
            );
            ProductSummaryDto staleSummary = new ProductSummaryDto(
                    PRODUCT_ID, "Cà phê sữa đá", "ca-phe-sua-da", "Đậm đà", null,
                    1L, STALE_CACHED_PRICE, List.of(), List.of(), 80,
                    true, null, 4.8, 12
            );
            Cache productCache = cacheManager.getCache(CacheConfig.PRODUCT_CACHE);
            Cache menuCache = cacheManager.getCache(CacheConfig.MENU_CACHE);
            assertThat(productCache).isNotNull();
            assertThat(menuCache).isNotNull();
            productCache.put(PRODUCT_ID, staleProductDto);
            menuCache.put("search:null:null:null:null:null:null:null:null:0:20",
                    PageResponse.of(List.of(staleSummary), 0, 20, 1));

            // Xác nhận cache thực sự đang trả giá cũ A cho luồng đọc menu thông thường
            assertThat(productService.getById(PRODUCT_ID).basePrice()).isEqualTo(STALE_CACHED_PRICE);

            // 2. DB đã cập nhật giá mới B (45.000)
            Product freshDbProduct = new Product();
            freshDbProduct.setId(PRODUCT_ID);
            freshDbProduct.setName("Cà phê sữa đá");
            freshDbProduct.setBasePrice(FRESH_DB_PRICE);
            freshDbProduct.setPrepSeconds(120);
            freshDbProduct.setActive(true);
            freshDbProduct.setManualAvailable(true);
            freshDbProduct.setOutOfStock(false);

            when(productRepo.findAllById(Set.of(PRODUCT_ID))).thenReturn(List.of(freshDbProduct));
            when(pogRepo.findByProductIdInOrderBySortOrderAsc(any())).thenReturn(List.of());

            // 3. Gọi PriceCheckService.resolve() -> PHẢI trả giá mới B từ DB, KHÔNG phải giá A từ cache
            ResolveResponse response = priceCheckService.resolve(
                    new ResolveRequest(List.of(new ResolveItem(0, PRODUCT_ID, List.of())))
            );

            assertThat(response.problems()).isEmpty();
            assertThat(response.lines()).hasSize(1);
            assertThat(response.lines().get(0).unitPrice())
                    .isEqualTo(FRESH_DB_PRICE)
                    .isNotEqualTo(STALE_CACHED_PRICE);
            assertThat(response.lines().get(0).basePrice()).isEqualTo(FRESH_DB_PRICE);
            verify(productRepo, times(1)).findAllById(Set.of(PRODUCT_ID));
        }
    }
}

