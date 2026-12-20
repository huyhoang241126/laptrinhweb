package com.example.cafe.product.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.example.cafe.product.config.CacheConfig;
import com.example.cafe.product.dto.ProductDtos.CategoryDto;
import com.example.cafe.product.dto.ProductDtos.CategoryInput;
import com.example.cafe.product.entity.Category;
import com.example.cafe.product.repository.CategoryRepository;
import com.example.cafe.product.repository.ProductRepository;
import com.example.cafe.product.util.TextNormalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class CategoryService {
    private static final Logger log = LoggerFactory.getLogger(CategoryService.class);

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;

    public CategoryService(CategoryRepository categoryRepository, ProductRepository productRepository) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.MENU_CACHE, key = "'categories:' + #includeInactive", sync = true)
    public List<CategoryDto> list(boolean includeInactive) {
        log.debug("Cache miss: loading categories from DB (includeInactive={})", includeInactive);
        List<Category> list = includeInactive
                ? categoryRepository.findAllByOrderBySortOrderAscIdAsc()
                : categoryRepository.findByActiveTrueOrderBySortOrderAscIdAsc();
        return list.stream().map(this::toDto).toList();
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.MENU_CACHE, allEntries = true)
    public CategoryDto create(CategoryInput input) {
        String name = input.name().trim();
        String slug = (input.slug() == null || input.slug().isBlank())
                ? TextNormalizer.slugify(name)
                : TextNormalizer.slugify(input.slug());
        if (categoryRepository.existsByNameIgnoreCase(name)) {
            throw new ApiException(ErrorCode.CONFLICT, "Tên danh mục đã tồn tại");
        }
        if (categoryRepository.existsBySlugIgnoreCase(slug)) {
            throw new ApiException(ErrorCode.CONFLICT, "Slug danh mục đã tồn tại");
        }
        Category c = new Category();
        c.setName(name);
        c.setSlug(slug);
        c.setSortOrder(input.sortOrder() == null ? 0 : input.sortOrder());
        c.setActive(input.active() == null || input.active());
        return toDto(categoryRepository.save(c));
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.MENU_CACHE, allEntries = true)
    public CategoryDto update(Long id, CategoryInput input) {
        Category c = categoryRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy danh mục"));
        String name = input.name().trim();
        String slug = (input.slug() == null || input.slug().isBlank())
                ? TextNormalizer.slugify(name)
                : TextNormalizer.slugify(input.slug());
        if (categoryRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new ApiException(ErrorCode.CONFLICT, "Tên danh mục đã tồn tại");
        }
        if (categoryRepository.existsBySlugIgnoreCaseAndIdNot(slug, id)) {
            throw new ApiException(ErrorCode.CONFLICT, "Slug danh mục đã tồn tại");
        }
        c.setName(name);
        c.setSlug(slug);
        if (input.sortOrder() != null) c.setSortOrder(input.sortOrder());
        if (input.active() != null) c.setActive(input.active());
        return toDto(categoryRepository.save(c));
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.MENU_CACHE, allEntries = true)
    public void delete(Long id) {
        Category c = categoryRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy danh mục"));
        if (productRepository.existsByCategoryId(id)) {
            throw new ApiException(ErrorCode.CONFLICT, "Không thể xoá danh mục đang còn món");
        }
        categoryRepository.delete(c);
    }

    public CategoryDto toDto(Category c) {
        return new CategoryDto(c.getId(), c.getName(), c.getSlug(), c.getSortOrder(), c.isActive());
    }
}
