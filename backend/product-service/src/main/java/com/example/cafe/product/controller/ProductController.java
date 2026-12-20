package com.example.cafe.product.controller;

import com.cafe.common.security.RequirePerm;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.example.cafe.product.dto.ProductDtos.*;
import com.example.cafe.product.service.ImageStorageService;
import com.example.cafe.product.service.ProductService;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;

@RestController
@RequestMapping("/api/products")
public class ProductController {
    private final ProductService productService;
    private final ImageStorageService imageStorageService;

    public ProductController(ProductService productService, ImageStorageService imageStorageService) {
        this.productService = productService;
        this.imageStorageService = imageStorageService;
    }

    @GetMapping
    public PageResponse<ProductSummaryDto> search(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long minPrice,
            @RequestParam(required = false) Long maxPrice,
            @RequestParam(required = false) String tags,
            @RequestParam(required = false) String flavors,
            @RequestParam(required = false) Boolean availableOnly,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return productService.search(categoryId, q, minPrice, maxPrice, tags, flavors, availableOnly, sort, page, size);
    }

    @GetMapping("/{id}")
    public ProductDto getById(@PathVariable Long id, AuthContext auth) {
        boolean canSeeInactive = auth != null && auth.isAuthenticated() && auth.hasPerm("MENU_MANAGE");
        return canSeeInactive ? productService.getByIdForAdmin(id) : productService.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePerm("MENU_MANAGE")
    public ProductDto create(@Valid @RequestBody ProductInput input) {
        return productService.create(input);
    }

    @PutMapping("/{id}")
    @RequirePerm("MENU_MANAGE")
    public ProductDto update(@PathVariable Long id, @Valid @RequestBody ProductInput input, AuthContext auth) {
        return productService.update(id, input, auth);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePerm("MENU_MANAGE")
    public void delete(@PathVariable Long id, AuthContext auth) {
        productService.softDelete(id, auth);
    }

    @PostMapping("/{id}/image")
    @RequirePerm("MENU_MANAGE")
    public ImageUploadResponse uploadImage(@PathVariable Long id, @RequestParam("file") MultipartFile file) {
        return productService.uploadImage(id, file);
    }

    @GetMapping("/images/{filename:.+}")
    public ResponseEntity<Resource> serveImage(@PathVariable String filename) {
        ImageStorageService.StoredImage img = imageStorageService.loadImage(filename);
        return ResponseEntity.ok()
                .contentType(img.mediaType())
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePublic())
                .body(img.resource());
    }

    @PatchMapping("/{id}/availability")
    @RequirePerm("MENU_TOGGLE")
    public ProductSummaryDto toggleAvailability(@PathVariable Long id,
                                                @Valid @RequestBody AvailabilityRequest body) {
        return productService.toggleAvailability(id, body.available());
    }
}
