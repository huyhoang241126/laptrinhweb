package com.example.cafe.payment.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.payment.client.OrderClient;
import com.example.cafe.payment.client.UserClient;
import com.example.cafe.payment.dto.PaymentDtos.*;
import com.example.cafe.payment.entity.PaymentEntity;
import com.example.cafe.payment.entity.RefundEntity;
import com.example.cafe.payment.repository.PaymentRepository;
import com.example.cafe.payment.repository.RefundRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class RefundService {
    private static final Logger log = LoggerFactory.getLogger(RefundService.class);
    private static final Duration CUSTOMER_REFUND_WINDOW = Duration.ofDays(7);

    private final RefundRepository refundRepo;
    private final PaymentRepository paymentRepo;
    private final CashShiftService cashShiftService;
    private final OrderClient orderClient;
    private final UserClient userClient;
    private final OutboxRelay outboxRelay;
    private final Clock clock;
    private final int appTier;

    public RefundService(RefundRepository refundRepo,
                         PaymentRepository paymentRepo,
                         CashShiftService cashShiftService,
                         OrderClient orderClient,
                         UserClient userClient,
                         OutboxRelay outboxRelay,
                         Clock clock,
                         @Value("${app.tier:1}") int appTier) {
        this.refundRepo = refundRepo;
        this.paymentRepo = paymentRepo;
        this.cashShiftService = cashShiftService;
        this.orderClient = orderClient;
        this.userClient = userClient;
        this.outboxRelay = outboxRelay;
        this.clock = clock;
        this.appTier = appTier;
    }

    @Transactional
    public RefundDto requestRefund(AuthContext user, RefundCustomerRequest req) {
        requireTier2();
        user.requireAnyRole("CUSTOMER");
        if (req.amount() == null || req.amount() <= 0) {
            throw ApiException.validation("Số tiền hoàn phải lớn hơn 0");
        }
        if (req.reason() == null || req.reason().isBlank()) {
            throw ApiException.validation("Bắt buộc nhập lý do hoàn tiền");
        }

        OrderClient.OrderInfo order = orderClient.getOrder(req.orderId());
        if (order.customerId() == null || !order.customerId().equals(user.userId())) {
            throw ApiException.notFound("Không tìm thấy đơn hàng");
        }
        requireOrderPaid(order);

        Instant now = clock.instant();
        Instant paidAt = resolvePaidAt(order);
        if (paidAt != null && paidAt.plus(CUSTOMER_REFUND_WINDOW).isBefore(now)) {
            throw ApiException.validation("Chỉ được yêu cầu hoàn tiền trong vòng 7 ngày kể từ khi thanh toán");
        }

        long refundedTotal = currentRefundedTotal(order);
        if (req.amount() > order.total() - refundedTotal) {
            throw new ApiException(ErrorCode.REFUND_EXCEEDS_PAID, "Số tiền hoàn vượt quá số tiền đã thanh toán còn lại");
        }

        PaymentMethod method = resolvePaymentMethod(order);
        String requesterName = order.customerName() != null && !order.customerName().isBlank()
                ? order.customerName()
                : resolveUserName(user.userId());

        RefundEntity refund = new RefundEntity();
        refund.setOrderId(order.id());
        refund.setOrderCode(order.code());
        refund.setAmount(req.amount());
        refund.setReason(req.reason().trim());
        refund.setStatus(RefundStatus.REQUESTED);
        refund.setMethod(method);
        refund.setRequestedById(user.userId());
        refund.setRequestedByName(requesterName);
        refund.setCreatedAt(now);
        refund = refundRepo.save(refund);

        EventPayloads.RefundEventPayload event = new EventPayloads.RefundEventPayload(
                refund.getId(),
                order.id(),
                order.code(),
                refund.getAmount(),
                refund.getMethod().name(),
                RefundStatus.REQUESTED.name(),
                false,
                order.customerId(),
                TimeUtil.toVn(now)
        );
        outboxRelay.enqueue(Topics.PAYMENT_EVENTS, String.valueOf(order.id()), EventPayloads.REFUND_REQUESTED, event);

        return toDto(refund);
    }

    public List<RefundDto> listMyRefunds(AuthContext user) {
        requireTier2();
        user.requireAnyRole("CUSTOMER");
        return refundRepo.findByRequestedByIdOrderByCreatedAtDesc(user.userId()).stream()
                .map(this::toDto)
                .toList();
    }

    public PageResponse<RefundDto> listRefunds(AuthContext user, RefundStatus status, int page, int size) {
        requireTier2();
        user.requirePerm("REFUND_EXECUTE");
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Page<RefundEntity> result = status != null
                ? refundRepo.findByStatusOrderByCreatedAtDesc(status, PageRequest.of(safePage, safeSize))
                : refundRepo.findAllByOrderByCreatedAtDesc(PageRequest.of(safePage, safeSize));
        List<RefundDto> content = result.getContent().stream().map(this::toDto).toList();
        return PageResponse.of(content, safePage, safeSize, result.getTotalElements());
    }

    @Transactional
    public RefundDto executeDirectRefund(AuthContext user, RefundDirectRequest req) {
        requireTier2();
        user.requirePerm("PAYMENT_TAKE");
        if (req.amount() == null || req.amount() <= 0) {
            throw ApiException.validation("Số tiền hoàn phải lớn hơn 0");
        }
        if (req.reason() == null || req.reason().isBlank()) {
            throw ApiException.validation("Bắt buộc nhập lý do hoàn tiền");
        }

        if (!user.hasPerm("REFUND_EXECUTE")) {
            if (req.approvalCode() == null || req.approvalCode().isBlank()) {
                throw new ApiException(ErrorCode.APPROVAL_REQUIRED, "Thiếu quyền hoàn tiền, cần mã phê duyệt từ quản lý");
            }
            try {
                userClient.consumeApproval(new UserClient.ApprovalVerifyRequest(
                        req.approvalCode().trim(), "REFUND", req.orderId()
                ));
            } catch (ApiException e) {
                throw new ApiException(ErrorCode.APPROVAL_INVALID, "Mã phê duyệt không hợp lệ hoặc đã hết hạn");
            } catch (Exception e) {
                throw new ApiException(ErrorCode.APPROVAL_INVALID, "Mã phê duyệt không hợp lệ hoặc đã hết hạn");
            }
        }

        OrderClient.OrderInfo order = orderClient.getOrder(req.orderId());
        requireOrderPaid(order);

        long refundedBefore = currentRefundedTotal(order);
        if (req.amount() > order.total() - refundedBefore) {
            throw new ApiException(ErrorCode.REFUND_EXCEEDS_PAID, "Số tiền hoàn vượt quá số tiền đã thanh toán còn lại");
        }

        Instant now = clock.instant();
        PaymentMethod method = resolvePaymentMethod(order);
        String actorName = resolveUserName(user.userId());

        RefundEntity refund = new RefundEntity();
        refund.setOrderId(order.id());
        refund.setOrderCode(order.code());
        refund.setAmount(req.amount());
        refund.setReason(req.reason().trim());
        refund.setStatus(RefundStatus.PROCESSED);
        refund.setMethod(method);
        refund.setRequestedById(user.userId());
        refund.setRequestedByName(actorName);
        refund.setDecidedById(user.userId());
        refund.setDecidedByName(actorName);
        refund.setDecisionNote(req.reason().trim());
        refund.setCreatedAt(now);
        refund.setDecidedAt(now);
        refund = refundRepo.save(refund);

        long newRefundedTotal = refundedBefore + req.amount();
        completeRefundProcessing(refund, order, user.userId(), actorName, user.role(), newRefundedTotal, now);

        return toDto(refund);
    }

    @Transactional
    public RefundDto approveRefund(AuthContext user, Long refundId, RefundDecisionRequest req) {
        requireTier2();
        user.requirePerm("REFUND_EXECUTE");

        RefundEntity refund = refundRepo.findById(refundId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy yêu cầu hoàn tiền"));
        if (refund.getStatus() != RefundStatus.REQUESTED) {
            throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION, "Yêu cầu hoàn tiền không ở trạng thái chờ duyệt");
        }

        OrderClient.OrderInfo order = orderClient.getOrder(refund.getOrderId());
        requireOrderPaid(order);

        long refundedBefore = currentRefundedTotal(order);
        if (refund.getAmount() > order.total() - refundedBefore) {
            throw new ApiException(ErrorCode.REFUND_EXCEEDS_PAID, "Số tiền hoàn vượt quá số tiền đã thanh toán còn lại");
        }

        Instant now = clock.instant();
        String actorName = resolveUserName(user.userId());
        String note = req != null && req.note() != null && !req.note().isBlank() ? req.note().trim() : null;

        refund.setStatus(RefundStatus.PROCESSED);
        refund.setDecidedById(user.userId());
        refund.setDecidedByName(actorName);
        refund.setDecisionNote(note);
        refund.setDecidedAt(now);
        refund = refundRepo.save(refund);

        long newRefundedTotal = refundedBefore + refund.getAmount();
        completeRefundProcessing(refund, order, user.userId(), actorName, user.role(), newRefundedTotal, now);

        return toDto(refund);
    }

    @Transactional
    public RefundDto rejectRefund(AuthContext user, Long refundId, RefundDecisionRequest req) {
        requireTier2();
        user.requirePerm("REFUND_EXECUTE");

        RefundEntity refund = refundRepo.findById(refundId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy yêu cầu hoàn tiền"));
        if (refund.getStatus() != RefundStatus.REQUESTED) {
            throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION, "Yêu cầu hoàn tiền không ở trạng thái chờ duyệt");
        }

        Instant now = clock.instant();
        String actorName = resolveUserName(user.userId());
        String note = req != null && req.note() != null && !req.note().isBlank() ? req.note().trim() : null;

        refund.setStatus(RefundStatus.REJECTED);
        refund.setDecidedById(user.userId());
        refund.setDecidedByName(actorName);
        refund.setDecisionNote(note);
        refund.setDecidedAt(now);
        refund = refundRepo.save(refund);

        Long customerId = null;
        try {
            OrderClient.OrderInfo order = orderClient.getOrder(refund.getOrderId());
            if (order != null) customerId = order.customerId();
        } catch (Exception ignored) {
        }

        EventPayloads.RefundEventPayload event = new EventPayloads.RefundEventPayload(
                refund.getId(),
                refund.getOrderId(),
                refund.getOrderCode(),
                refund.getAmount(),
                refund.getMethod().name(),
                RefundStatus.REJECTED.name(),
                false,
                customerId,
                TimeUtil.toVn(now)
        );
        outboxRelay.enqueue(Topics.PAYMENT_EVENTS, String.valueOf(refund.getOrderId()), EventPayloads.REFUND_REJECTED, event);

        return toDto(refund);
    }

    @Transactional
    public void autoRefundCancelledOrder(long orderId, String reason) {
        if (appTier < 2) {
            return;
        }
        OrderClient.OrderInfo order = orderClient.getOrder(orderId);
        if (order == null) {
            log.warn("Cannot auto-refund unknown orderId={}", orderId);
            return;
        }
        if (!"PAID".equals(order.paymentStatus()) && !"PARTIALLY_REFUNDED".equals(order.paymentStatus())) {
            return;
        }

        long refundedBefore = currentRefundedTotal(order);
        long remaining = order.total() - refundedBefore;
        if (remaining <= 0) {
            log.debug("Order {} already fully refunded, skipping auto-refund", orderId);
            return;
        }

        Instant now = clock.instant();
        PaymentMethod method = resolvePaymentMethod(order);
        String effectiveReason = (reason != null && !reason.isBlank())
                ? reason.trim()
                : "Tự động hoàn tiền do hủy đơn đã thanh toán";

        RefundEntity refund = new RefundEntity();
        refund.setOrderId(order.id());
        refund.setOrderCode(order.code());
        refund.setAmount(remaining);
        refund.setReason(effectiveReason);
        refund.setStatus(RefundStatus.PROCESSED);
        refund.setMethod(method);
        refund.setRequestedById(0L);
        refund.setRequestedByName("SYSTEM");
        refund.setDecidedById(0L);
        refund.setDecidedByName("SYSTEM");
        refund.setDecisionNote("AUTO_REFUND_ON_CANCEL");
        refund.setCreatedAt(now);
        refund.setDecidedAt(now);
        refund = refundRepo.save(refund);

        long newRefundedTotal = refundedBefore + remaining;
        completeRefundProcessing(refund, order, 0L, "SYSTEM", "SYSTEM", newRefundedTotal, now);
    }

    private void completeRefundProcessing(RefundEntity refund, OrderClient.OrderInfo order,
                                          Long actorId, String actorName, String actorRole,
                                          long newRefundedTotal, Instant now) {
        if (refund.getMethod() == PaymentMethod.CASH && actorId != null && actorId > 0) {
            cashShiftService.recordCashRefundIfShiftOpen(actorId, refund.getAmount());
        }

        boolean full = newRefundedTotal >= order.total();
        String newPaymentStatus = full ? "REFUNDED" : "PARTIALLY_REFUNDED";

        long nextVersion = nextPaymentVersion(order.id());
        scheduleOrderPaymentStatusSync(order.id(), newPaymentStatus, order.total(), newRefundedTotal,
                refund.getMethod().name(), nextVersion);

        String key = String.valueOf(order.id());
        EventPayloads.RefundEventPayload refundEvent = new EventPayloads.RefundEventPayload(
                refund.getId(),
                order.id(),
                order.code(),
                refund.getAmount(),
                refund.getMethod().name(),
                RefundStatus.PROCESSED.name(),
                full,
                order.customerId(),
                TimeUtil.toVn(now)
        );
        outboxRelay.enqueue(Topics.PAYMENT_EVENTS, key, EventPayloads.REFUND_PROCESSED, refundEvent);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("refundId", refund.getId());
        after.put("orderId", order.id());
        after.put("orderCode", order.code());
        after.put("amount", refund.getAmount());
        after.put("method", refund.getMethod().name());
        after.put("refundedTotal", newRefundedTotal);
        after.put("full", full);

        String traceId = MDC.get("traceId");
        EventPayloads.AuditEventPayload audit = new EventPayloads.AuditEventPayload(
                actorId != null ? actorId : 0L,
                actorName != null ? actorName : "SYSTEM",
                actorRole != null ? actorRole : "SYSTEM",
                "REFUND",
                "REFUND",
                String.valueOf(refund.getId()),
                null,
                after,
                refund.getReason(),
                traceId == null ? "" : traceId,
                TimeUtil.toVn(now)
        );
        outboxRelay.enqueue(Topics.AUDIT_EVENTS, key, EventPayloads.AUDIT_RECORDED, audit);
    }

    private long nextPaymentVersion(Long orderId) {
        long currentMax = paymentRepo.findMaxPaymentVersionByOrderId(orderId);
        long processedCount = refundRepo.countProcessedByOrderId(orderId);
        long nextVersion = Math.max(currentMax, processedCount) + 1;
        Optional<PaymentEntity> succeeded = paymentRepo.findFirstByOrderIdAndStatusOrderByPaidAtDesc(orderId, PaymentState.SUCCEEDED);
        if (succeeded.isPresent()) {
            PaymentEntity p = succeeded.get();
            p.setPaymentVersion(nextVersion);
            paymentRepo.save(p);
        }
        return nextVersion;
    }

    private void scheduleOrderPaymentStatusSync(Long orderId, String paymentStatus, long paidTotal,
                                                long refundedTotal, String paymentMethod, long version) {
        OrderClient.UpdatePaymentStatusRequest req = new OrderClient.UpdatePaymentStatusRequest(
                paymentStatus, paidTotal, refundedTotal, paymentMethod, version
        );
        Runnable syncTask = () -> {
            try {
                orderClient.updatePaymentStatus(orderId, req);
            } catch (Exception e) {
                log.warn("Failed to sync refund payment-status to order-service for order {} (version={}): {}",
                        orderId, version, e.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    syncTask.run();
                }
            });
        } else {
            syncTask.run();
        }
    }

    private void requireTier2() {
        if (appTier < 2) {
            throw ApiException.featureUnavailable("Tính năng hoàn tiền chỉ khả dụng từ Tầng 2");
        }
    }

    private void requireOrderPaid(OrderClient.OrderInfo order) {
        if ("REFUNDED".equals(order.paymentStatus())) {
            throw new ApiException(ErrorCode.REFUND_EXCEEDS_PAID, "Đơn hàng đã được hoàn tiền toàn phần");
        }
        if (!"PAID".equals(order.paymentStatus()) && !"PARTIALLY_REFUNDED".equals(order.paymentStatus())) {
            throw new ApiException(ErrorCode.ORDER_NOT_PAID, "Đơn hàng chưa được thanh toán");
        }
    }

    private long currentRefundedTotal(OrderClient.OrderInfo order) {
        long dbSum = refundRepo.sumProcessedAmountByOrderId(order.id());
        return Math.max(order.refundedTotal(), dbSum);
    }

    private Instant resolvePaidAt(OrderClient.OrderInfo order) {
        Optional<PaymentEntity> payment = paymentRepo.findFirstByOrderIdAndStatusOrderByPaidAtDesc(
                order.id(), PaymentState.SUCCEEDED
        );
        if (payment.isPresent() && payment.get().getPaidAt() != null) {
            return payment.get().getPaidAt();
        }
        if (order.createdAt() != null) {
            return order.createdAt().toInstant();
        }
        return null;
    }

    private PaymentMethod resolvePaymentMethod(OrderClient.OrderInfo order) {
        Optional<PaymentEntity> payment = paymentRepo.findFirstByOrderIdAndStatusOrderByPaidAtDesc(
                order.id(), PaymentState.SUCCEEDED
        );
        if (payment.isPresent() && payment.get().getMethod() != null) {
            return payment.get().getMethod();
        }
        if (order.paymentMethod() != null) {
            try {
                return PaymentMethod.valueOf(order.paymentMethod());
            } catch (IllegalArgumentException ignored) {
            }
        }
        return PaymentMethod.CASH;
    }

    private String resolveUserName(Long userId) {
        if (userId == null) return "SYSTEM";
        try {
            UserClient.UserInfo u = userClient.getUser(userId);
            if (u != null && u.fullName() != null) {
                return u.fullName();
            }
        } catch (Exception ignored) {
        }
        return "User #" + userId;
    }

    private RefundDto toDto(RefundEntity r) {
        ActorRef requestedBy = new ActorRef(r.getRequestedById(), r.getRequestedByName());
        ActorRef decidedBy = r.getDecidedById() != null ? new ActorRef(r.getDecidedById(), r.getDecidedByName()) : null;
        return new RefundDto(
                r.getId(),
                r.getOrderId(),
                r.getOrderCode(),
                r.getAmount(),
                r.getReason(),
                r.getStatus(),
                r.getMethod(),
                requestedBy,
                decidedBy,
                r.getDecisionNote(),
                TimeUtil.toVn(r.getCreatedAt()),
                TimeUtil.toVn(r.getDecidedAt())
        );
    }
}
