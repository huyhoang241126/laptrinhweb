package com.example.cafe.marketing.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.PageResponse;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.marketing.client.OrderClient;
import com.example.cafe.marketing.dto.MarketingDtos.*;
import com.example.cafe.marketing.entity.ReviewCaseEntity;
import com.example.cafe.marketing.entity.ReviewEntity;
import com.example.cafe.marketing.entity.ReviewPhotoEntity;
import com.example.cafe.marketing.repository.ReviewCaseRepository;
import com.example.cafe.marketing.repository.ReviewPhotoRepository;
import com.example.cafe.marketing.repository.ReviewRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class ReviewService {
    private static final int REVIEW_WINDOW_DAYS = 14;

    private final ReviewRepository reviewRepo;
    private final ReviewPhotoRepository photoRepo;
    private final ReviewCaseRepository caseRepo;
    private final OrderClient orderClient;
    private final ReviewPhotoValidator photoValidator;
    private final OutboxPublisher outboxPublisher;
    private final Clock clock;
    private final Path photoDir;

    public ReviewService(ReviewRepository reviewRepo,
                         ReviewPhotoRepository photoRepo,
                         ReviewCaseRepository caseRepo,
                         OrderClient orderClient,
                         ReviewPhotoValidator photoValidator,
                         OutboxPublisher outboxPublisher,
                         Clock clock,
                         @Value("${app.review-photo-dir:/data/review-photos}") String photoDir) {
        this.reviewRepo = reviewRepo;
        this.photoRepo = photoRepo;
        this.caseRepo = caseRepo;
        this.orderClient = orderClient;
        this.photoValidator = photoValidator;
        this.outboxPublisher = outboxPublisher;
        this.clock = clock;
        this.photoDir = Path.of(photoDir);
    }

    public record LoadedPhoto(byte[] bytes, String contentType) {}

    @Transactional
    public ReviewDto createReview(Long userId,
                                  Long orderId,
                                  Long productId,
                                  int rating,
                                  String comment,
                                  List<MultipartFile> photos) {
        if (orderId == null) {
            throw ApiException.validation("Thiếu mã đơn hàng");
        }
        if (rating < 1 || rating > 5) {
            throw ApiException.validation("Đánh giá phải từ 1 đến 5 sao");
        }
        String safeComment = comment == null ? "" : comment.trim();
        if (safeComment.length() > 500) {
            throw ApiException.validation("Nội dung đánh giá tối đa 500 ký tự");
        }
        if (reviewRepo.existsByOrderId(orderId)) {
            throw new ApiException(ErrorCode.REVIEW_ALREADY_EXISTS, "Đơn hàng này đã được đánh giá");
        }

        OrderClient.OrderInfo order;
        try {
            order = orderClient.getOrder(orderId);
        } catch (ApiException e) {
            if (e.getCode() == ErrorCode.NOT_FOUND) {
                throw new ApiException(ErrorCode.REVIEW_NOT_ALLOWED, "Không tìm thấy đơn hàng để đánh giá");
            }
            throw e;
        } catch (Exception e) {
            throw ApiException.serviceUnavailable("Không thể kiểm tra đơn hàng lúc này");
        }

        Instant now = clock.instant();
        if (order == null
                || order.customerId() == null
                || !order.customerId().equals(userId)
                || !"COMPLETED".equals(order.status())) {
            throw new ApiException(ErrorCode.REVIEW_NOT_ALLOWED,
                    "Chỉ có thể đánh giá đơn hàng đã hoàn tất của chính bạn");
        }
        Instant completedAt = order.completedAt() != null ? order.completedAt().toInstant() : null;
        if (completedAt == null || completedAt.isBefore(now.minus(REVIEW_WINDOW_DAYS, ChronoUnit.DAYS))) {
            throw new ApiException(ErrorCode.REVIEW_NOT_ALLOWED,
                    "Chỉ có thể đánh giá trong vòng 14 ngày kể từ khi đơn hoàn tất");
        }

        List<MultipartFile> nonEmptyPhotos = photos == null ? List.of() : photos.stream()
                .filter(f -> f != null && !f.isEmpty())
                .toList();
        photoValidator.validateCount(nonEmptyPhotos.size());

        List<PreparedPhoto> preparedPhotos = new ArrayList<>();
        for (MultipartFile file : nonEmptyPhotos) {
            if (file.getSize() > ReviewPhotoValidator.MAX_FILE_SIZE_BYTES) {
                throw new ApiException(ErrorCode.FILE_TOO_LARGE, "Kích thước ảnh vượt quá 2 MB");
            }
            byte[] bytes;
            try {
                bytes = file.getBytes();
            } catch (IOException e) {
                throw ApiException.validation("Không thể đọc tệp ảnh tải lên");
            }
            ReviewPhotoValidator.ValidatedImage validated = photoValidator.validateBytes(bytes);
            String filename = UUID.randomUUID() + "." + validated.extension();
            preparedPhotos.add(new PreparedPhoto(filename, bytes));
        }

        // Write validated photo files to disk
        List<Path> writtenFiles = new ArrayList<>();
        try {
            if (!preparedPhotos.isEmpty()) {
                Files.createDirectories(photoDir);
            }
            for (PreparedPhoto p : preparedPhotos) {
                Path target = photoValidator.resolveSafePath(photoDir, p.filename());
                Files.write(target, p.bytes());
                writtenFiles.add(target);
            }
        } catch (IOException e) {
            for (Path p : writtenFiles) {
                try { Files.deleteIfExists(p); } catch (IOException ignored) {}
            }
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "Không thể lưu ảnh đánh giá");
        }

        Long resolvedProductId = productId;
        if (resolvedProductId == null && order.items() != null && !order.items().isEmpty()) {
            resolvedProductId = order.items().get(0).productId();
        }
        String userName = (order.customerName() != null && !order.customerName().isBlank())
                ? order.customerName()
                : ("Khách #" + userId);
        String orderCode = order.code() != null ? order.code() : ("ORD-" + orderId);

        ReviewEntity review = new ReviewEntity();
        review.setOrderId(orderId);
        review.setOrderCode(orderCode);
        review.setProductId(resolvedProductId);
        review.setUserId(userId);
        review.setUserName(userName);
        review.setRating(rating);
        review.setComment(safeComment);
        review.setHidden(false);
        review.setCreatedAt(now);
        review.setUpdatedAt(now);
        ReviewEntity saved = reviewRepo.save(review);

        List<String> photoUrls = new ArrayList<>();
        for (int i = 0; i < preparedPhotos.size(); i++) {
            PreparedPhoto p = preparedPhotos.get(i);
            ReviewPhotoEntity pe = new ReviewPhotoEntity();
            pe.setReviewId(saved.getId());
            pe.setFilename(p.filename());
            pe.setSortOrder(i);
            pe.setCreatedAt(now);
            photoRepo.save(pe);
            photoUrls.add("/api/reviews/photos/" + p.filename());
        }

        EventPayloads.ReviewEventPayload payload = new EventPayloads.ReviewEventPayload(
                saved.getId(),
                saved.getOrderId(),
                saved.getProductId(),
                saved.getRating(),
                saved.isHidden(),
                saved.getUserName(),
                saved.getOrderCode(),
                saved.getComment()
        );
        outboxPublisher.enqueue(Topics.REVIEW_EVENTS, String.valueOf(saved.getId()), EventPayloads.REVIEW_CREATED, payload);

        if (rating <= 2) {
            ReviewCaseEntity reviewCase = new ReviewCaseEntity();
            reviewCase.setReviewId(saved.getId());
            reviewCase.setOrderCode(orderCode);
            reviewCase.setCustomerName(userName);
            reviewCase.setRating(rating);
            reviewCase.setComment(safeComment);
            reviewCase.setStatus(ReviewCaseStatus.OPEN.name());
            reviewCase.setCreatedAt(now);
            reviewCase.setUpdatedAt(now);
            caseRepo.save(reviewCase);

            outboxPublisher.enqueue(Topics.REVIEW_EVENTS, String.valueOf(saved.getId()), EventPayloads.LOW_RATING, payload);
        }

        return toDto(saved, photoUrls);
    }

    @Transactional(readOnly = true)
    public PageResponse<ReviewDto> listPublic(Long productId, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        PageRequest pr = PageRequest.of(Math.max(page, 0), safeSize);
        Page<ReviewEntity> p = productId != null
                ? reviewRepo.findByProductIdAndHiddenFalseOrderByCreatedAtDesc(productId, pr)
                : reviewRepo.findByHiddenFalseOrderByCreatedAtDesc(pr);
        return toPageDto(p);
    }

    @Transactional(readOnly = true)
    public PageResponse<ReviewDto> listMine(Long userId, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        Page<ReviewEntity> p = reviewRepo.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(Math.max(page, 0), safeSize));
        return toPageDto(p);
    }

    public LoadedPhoto loadPhoto(String filename) {
        Path resolved = photoValidator.resolveSafePath(photoDir, filename);
        if (!Files.exists(resolved) || !Files.isRegularFile(resolved)) {
            throw ApiException.notFound("Không tìm thấy ảnh");
        }
        try {
            byte[] bytes = Files.readAllBytes(resolved);
            return new LoadedPhoto(bytes, photoValidator.contentTypeForFilename(filename));
        } catch (IOException e) {
            throw ApiException.notFound("Không thể đọc ảnh");
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<ReviewDto> listAdmin(Integer rating, Boolean hidden, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        Page<ReviewEntity> p = reviewRepo.searchAdmin(rating, hidden, PageRequest.of(Math.max(page, 0), safeSize));
        return toPageDto(p);
    }

    @Transactional
    public ReviewDto reply(Long reviewId, String reply) {
        ReviewEntity review = reviewRepo.findById(reviewId).orElseThrow(ApiException::notFound);
        Instant now = clock.instant();
        review.setOwnerReply(reply.trim());
        review.setRepliedAt(now);
        review.setUpdatedAt(now);
        ReviewEntity saved = reviewRepo.save(review);

        emitReviewUpdated(saved);
        return toDto(saved, loadPhotoUrls(saved.getId()));
    }

    @Transactional
    public ReviewDto setHidden(Long reviewId, boolean hidden) {
        ReviewEntity review = reviewRepo.findById(reviewId).orElseThrow(ApiException::notFound);
        review.setHidden(hidden);
        review.setUpdatedAt(clock.instant());
        ReviewEntity saved = reviewRepo.save(review);

        emitReviewUpdated(saved);
        return toDto(saved, loadPhotoUrls(saved.getId()));
    }

    @Transactional(readOnly = true)
    public PageResponse<ReviewCaseDto> listCases(String status, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        PageRequest pr = PageRequest.of(Math.max(page, 0), safeSize);
        Page<ReviewCaseEntity> p = (status != null && !status.isBlank())
                ? caseRepo.findByStatusOrderByCreatedAtDesc(status.trim().toUpperCase(Locale.ROOT), pr)
                : caseRepo.findAllByOrderByCreatedAtDesc(pr);
        List<ReviewCaseDto> items = p.getContent().stream().map(this::toCaseDto).toList();
        return PageResponse.of(items, p.getNumber(), p.getSize(), p.getTotalElements());
    }

    @Transactional
    public ReviewCaseDto updateCase(Long caseId, ReviewCaseUpdateRequest req) {
        ReviewCaseEntity c = caseRepo.findById(caseId).orElseThrow(ApiException::notFound);
        if (req.status() != null && !req.status().isBlank()) {
            String normalized = req.status().trim().toUpperCase(Locale.ROOT);
            try {
                ReviewCaseStatus.valueOf(normalized);
            } catch (IllegalArgumentException e) {
                throw ApiException.validation("Trạng thái xử lý không hợp lệ: " + req.status());
            }
            c.setStatus(normalized);
        }
        if (req.assigneeName() != null) {
            c.setAssigneeName(req.assigneeName().isBlank() ? null : req.assigneeName().trim());
        }
        if (req.resolutionNote() != null) {
            c.setResolutionNote(req.resolutionNote().isBlank() ? null : req.resolutionNote().trim());
        }
        c.setUpdatedAt(clock.instant());
        return toCaseDto(caseRepo.save(c));
    }

    private void emitReviewUpdated(ReviewEntity saved) {
        EventPayloads.ReviewEventPayload payload = new EventPayloads.ReviewEventPayload(
                saved.getId(),
                saved.getOrderId(),
                saved.getProductId(),
                saved.getRating(),
                saved.isHidden(),
                saved.getUserName(),
                saved.getOrderCode(),
                saved.getComment()
        );
        outboxPublisher.enqueue(Topics.REVIEW_EVENTS, String.valueOf(saved.getId()), EventPayloads.REVIEW_UPDATED, payload);
    }

    private PageResponse<ReviewDto> toPageDto(Page<ReviewEntity> p) {
        List<ReviewEntity> content = p.getContent();
        if (content.isEmpty()) {
            return PageResponse.of(List.of(), p.getNumber(), p.getSize(), p.getTotalElements());
        }
        List<Long> ids = content.stream().map(ReviewEntity::getId).toList();
        Map<Long, List<String>> photosByReview = new HashMap<>();
        for (ReviewPhotoEntity pe : photoRepo.findByReviewIdInOrderByReviewIdAscSortOrderAscIdAsc(ids)) {
            photosByReview.computeIfAbsent(pe.getReviewId(), k -> new ArrayList<>())
                    .add("/api/reviews/photos/" + pe.getFilename());
        }
        List<ReviewDto> dtos = content.stream()
                .map(r -> toDto(r, photosByReview.getOrDefault(r.getId(), List.of())))
                .toList();
        return PageResponse.of(dtos, p.getNumber(), p.getSize(), p.getTotalElements());
    }

    private List<String> loadPhotoUrls(Long reviewId) {
        return photoRepo.findByReviewIdOrderBySortOrderAscIdAsc(reviewId).stream()
                .map(pe -> "/api/reviews/photos/" + pe.getFilename())
                .toList();
    }

    private ReviewDto toDto(ReviewEntity r, List<String> photoUrls) {
        return new ReviewDto(
                r.getId(),
                r.getOrderId(),
                r.getProductId(),
                r.getUserName(),
                r.getRating(),
                r.getComment(),
                photoUrls,
                r.getOwnerReply(),
                TimeUtil.toVn(r.getRepliedAt()),
                r.isHidden(),
                TimeUtil.toVn(r.getCreatedAt())
        );
    }

    private ReviewCaseDto toCaseDto(ReviewCaseEntity c) {
        return new ReviewCaseDto(
                c.getId(),
                c.getReviewId(),
                c.getOrderCode(),
                c.getCustomerName(),
                c.getRating(),
                c.getComment(),
                c.getStatus(),
                c.getAssigneeName(),
                c.getResolutionNote(),
                TimeUtil.toVn(c.getCreatedAt())
        );
    }

    private record PreparedPhoto(String filename, byte[] bytes) {}
}
