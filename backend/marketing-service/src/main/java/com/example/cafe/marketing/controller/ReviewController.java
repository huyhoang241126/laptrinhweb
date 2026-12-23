package com.example.cafe.marketing.controller;

import com.cafe.common.security.RequireRole;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.example.cafe.marketing.dto.MarketingDtos.ReviewDto;
import com.example.cafe.marketing.service.ReviewService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/reviews")
public class ReviewController {
    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @RequireRole("CUSTOMER")
    public ReviewDto create(AuthContext ctx,
                            @RequestParam("orderId") Long orderId,
                            @RequestParam(value = "productId", required = false) Long productId,
                            @RequestParam("rating") int rating,
                            @RequestParam(value = "comment", defaultValue = "") String comment,
                            @RequestPart(value = "photos", required = false) List<MultipartFile> photos) {
        return reviewService.createReview(ctx.userId(), orderId, productId, rating, comment, photos);
    }

    @GetMapping
    public PageResponse<ReviewDto> list(@RequestParam(required = false) Long productId,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return reviewService.listPublic(productId, page, size);
    }

    @GetMapping("/mine")
    @RequireRole("CUSTOMER")
    public PageResponse<ReviewDto> mine(AuthContext ctx,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return reviewService.listMine(ctx.userId(), page, size);
    }

    @GetMapping("/photos/{filename}")
    public ResponseEntity<byte[]> getPhoto(@PathVariable String filename) {
        ReviewService.LoadedPhoto photo = reviewService.loadPhoto(filename);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(31536000, TimeUnit.SECONDS).cachePublic())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_TYPE, photo.contentType())
                .body(photo.bytes());
    }
}
