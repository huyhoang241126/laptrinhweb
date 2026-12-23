package com.example.cafe.payment.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.SecretValidator;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.payment.client.OrderClient;
import com.example.cafe.payment.client.StoreClient.BranchPaymentConfig;
import com.example.cafe.payment.client.UserClient;
import com.example.cafe.payment.dto.PaymentDtos.*;
import com.example.cafe.payment.entity.BillEntity;
import com.example.cafe.payment.entity.CashShiftEntity;
import com.example.cafe.payment.entity.EwalletSessionEntity;
import com.example.cafe.payment.entity.PaymentEntity;
import com.example.cafe.payment.repository.BillRepository;
import com.example.cafe.payment.repository.EwalletSessionRepository;
import com.example.cafe.payment.repository.PaymentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class PaymentService {
    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final Set<String> ALLOWED_EWALLET_PROVIDERS = Set.of("MOMO_MOCK", "ZALOPAY_MOCK");
    private static final Duration EWALLET_SESSION_TTL = Duration.ofMinutes(15);

    private final PaymentRepository paymentRepo;
    private final EwalletSessionRepository ewalletSessionRepo;
    private final BillRepository billRepo;
    private final InvoiceNumberGenerator invoiceGen;
    private final OutboxRelay outboxRelay;
    private final BranchPaymentConfigCache branchConfigCache;
    private final OrderClient orderClient;
    private final UserClient userClient;
    private final CashShiftService cashShiftService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final String mockSecret;
    private final int appTier;

    public PaymentService(PaymentRepository paymentRepo,
                          EwalletSessionRepository ewalletSessionRepo,
                          InvoiceNumberGenerator invoiceGen,
                          OutboxRelay outboxRelay,
                          BranchPaymentConfigCache branchConfigCache,
                          OrderClient orderClient,
                          UserClient userClient,
                          ObjectMapper objectMapper,
                          Clock clock,
                          String mockSecret) {
        this(paymentRepo, ewalletSessionRepo, null, invoiceGen, outboxRelay, branchConfigCache,
                orderClient, userClient, null, objectMapper, clock, mockSecret, 1);
    }

    public PaymentService(PaymentRepository paymentRepo,
                          EwalletSessionRepository ewalletSessionRepo,
                          InvoiceNumberGenerator invoiceGen,
                          OutboxRelay outboxRelay,
                          BranchPaymentConfigCache branchConfigCache,
                          OrderClient orderClient,
                          UserClient userClient,
                          CashShiftService cashShiftService,
                          ObjectMapper objectMapper,
                          Clock clock,
                          String mockSecret,
                          int appTier) {
        this(paymentRepo, ewalletSessionRepo, null, invoiceGen, outboxRelay, branchConfigCache,
                orderClient, userClient, cashShiftService, objectMapper, clock, mockSecret, appTier);
    }

    @Autowired
    public PaymentService(PaymentRepository paymentRepo,
                          EwalletSessionRepository ewalletSessionRepo,
                          BillRepository billRepo,
                          InvoiceNumberGenerator invoiceGen,
                          OutboxRelay outboxRelay,
                          BranchPaymentConfigCache branchConfigCache,
                          OrderClient orderClient,
                          UserClient userClient,
                          CashShiftService cashShiftService,
                          ObjectMapper objectMapper,
                          Clock clock,
                          @Value("${payment.mock.secret:}") String mockSecret,
                          @Value("${app.tier:1}") int appTier) {
        this.paymentRepo = paymentRepo;
        this.ewalletSessionRepo = ewalletSessionRepo;
        this.billRepo = billRepo;
        this.invoiceGen = invoiceGen;
        this.outboxRelay = outboxRelay;
        this.branchConfigCache = branchConfigCache;
        this.orderClient = orderClient;
        this.userClient = userClient;
        this.cashShiftService = cashShiftService;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.mockSecret = SecretValidator.requireStrongSecret("PAYMENT_MOCK_SECRET", mockSecret);
        this.appTier = appTier;
    }

    @Transactional
    public PaymentDto pay(AuthContext user, Long orderId, PayRequest req) {
        user.requirePerm("PAYMENT_TAKE");
        if (req.method() == PaymentMethod.E_WALLET) {
            throw ApiException.validation("Ví điện tử sử dụng luồng POST /api/payments/orders/{orderId}/ewallet");
        }

        OrderClient.OrderInfo order = orderClient.getOrder(orderId);
        validateOrderPayable(order);

        long amount = order.total();
        BillEntity targetBill = null;
        boolean markOrderPaid = true;

        if (req.billId() != null) {
            if (appTier < 3) {
                throw ApiException.featureUnavailable("Tính năng tách bill chỉ khả dụng từ Tầng 3 (APP_TIER >= 3)");
            }
            if (billRepo == null) {
                throw ApiException.serviceUnavailable("Dịch vụ tách bill chưa sẵn sàng");
            }
            targetBill = billRepo.findByIdAndOrderId(req.billId(), orderId)
                    .orElseThrow(() -> ApiException.notFound("Không tìm thấy bill #" + req.billId()));
            if (targetBill.isPaid()) {
                throw new ApiException(ErrorCode.ORDER_ALREADY_PAID, "Bill này đã được thanh toán");
            }
            amount = targetBill.getAmount();
        } else if (appTier >= 3 && billRepo != null) {
            List<BillEntity> existingBills = billRepo.findByOrderIdOrderByIdAsc(orderId);
            if (existingBills.stream().anyMatch(BillEntity::isPaid)) {
                throw ApiException.validation("Đơn hàng đã tách bill và có bill đã thanh toán, vui lòng thu theo từng billId");
            }
        }

        Long tendered = null;
        Long change = null;
        CashShiftEntity cashShift = null;
        Long shiftId = null;
        if (req.method() == PaymentMethod.CASH) {
            if (appTier >= 2 && cashShiftService != null) {
                cashShift = cashShiftService.requireOpenShift(user.userId());
                shiftId = cashShift.getId();
            }
            if (req.tendered() == null || req.tendered() < amount) {
                throw new ApiException(ErrorCode.TENDERED_TOO_LOW, "Tiền khách đưa nhỏ hơn số tiền cần thanh toán");
            }
            tendered = req.tendered();
            change = tendered - amount;
        } else if (appTier >= 2 && cashShiftService != null) {
            shiftId = cashShiftService.recordNonCashOrderIfShiftOpen(user.userId());
        }

        if (targetBill != null) {
            targetBill.setPaid(true);
            billRepo.save(targetBill);
            List<BillEntity> allBills = billRepo.findByOrderIdOrderByIdAsc(orderId);
            markOrderPaid = !allBills.isEmpty() && allBills.stream().allMatch(BillEntity::isPaid);
        }

        PaymentDto dto = recordSucceededPayment(order, req.method(), req.billId(), amount, tendered, change,
                req.reference(), user.userId(), user.role(), shiftId, markOrderPaid);
        if (cashShift != null) {
            cashShiftService.recordCashIn(cashShift, amount);
        }
        return dto;
    }

    public List<PaymentDto> getOrderPayments(AuthContext user, Long orderId) {
        user.requireAuthenticated();
        OrderClient.OrderInfo order = orderClient.getOrder(orderId);
        if (!user.hasPerm("ORDER_VIEW_ALL") && !isOrderOwner(user, order)) {
            throw ApiException.notFound("Không tìm thấy đơn hàng");
        }
        return paymentRepo.findByOrderIdOrderByCreatedAtAsc(orderId).stream()
                .map(this::toDto)
                .toList();
    }

    public VietQrPayload getVietQr(AuthContext user, Long orderId) {
        user.requireAuthenticated();
        OrderClient.OrderInfo order = orderClient.getOrder(orderId);
        if (!user.hasPerm("PAYMENT_TAKE") && !isOrderOwner(user, order)) {
            throw ApiException.notFound("Không tìm thấy đơn hàng");
        }
        Long branchId = order.branchId() != null ? order.branchId() : 1L;
        BranchPaymentConfig config = branchConfigCache.getRequired(branchId);
        if (config.vietQr() == null) {
            throw ApiException.serviceUnavailable("Chi nhánh chưa cấu hình VietQR");
        }
        VietQrInfo bank = config.vietQr();
        String qrString = VietQrGenerator.generate(bank.bankBin(), bank.accountNo(), order.total(), order.code());
        return new VietQrPayload(order.id(), order.total(), order.code(), bank, qrString);
    }

    @Transactional
    public PaymentDto confirmVietQr(AuthContext user, Long orderId, String reference) {
        user.requirePerm("PAYMENT_TAKE");
        OrderClient.OrderInfo order = orderClient.getOrder(orderId);
        validateOrderPayable(order);
        Long shiftId = (appTier >= 2 && cashShiftService != null)
                ? cashShiftService.recordNonCashOrderIfShiftOpen(user.userId())
                : null;
        return recordSucceededPayment(order, PaymentMethod.VIETQR, null, order.total(), null, null,
                reference, user.userId(), user.role(), shiftId);
    }

    @Transactional
    public PaymentDto simulateVietQr(Long orderId) {
        OrderClient.OrderInfo order = orderClient.getOrder(orderId);
        validateOrderPayable(order);
        return recordSucceededPayment(order, PaymentMethod.VIETQR, null, order.total(), null, null,
                "MOCK-VIETQR-" + order.code(), null, "SYSTEM", null);
    }

    @Transactional
    public EwalletSessionDto initEwallet(AuthContext user, Long orderId, EwalletInitRequest req) {
        user.requireAuthenticated();
        String provider = req.provider() == null ? "" : req.provider().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_EWALLET_PROVIDERS.contains(provider)) {
            throw ApiException.validation("Nhà cung cấp ví điện tử không hợp lệ (chỉ hỗ trợ MOMO_MOCK hoặc ZALOPAY_MOCK)");
        }

        OrderClient.OrderInfo order = orderClient.getOrder(orderId);
        if (!isOrderOwner(user, order)) {
            throw ApiException.notFound("Không tìm thấy đơn hàng");
        }
        validateOrderPayable(order);

        Instant now = clock.instant();
        long version = paymentRepo.findMaxPaymentVersionByOrderId(order.id()) + 1;

        PaymentEntity payment = new PaymentEntity();
        payment.setOrderId(order.id());
        payment.setMethod(PaymentMethod.E_WALLET);
        payment.setAmount(order.total());
        payment.setStatus(PaymentState.PENDING);
        payment.setReference(provider);
        payment.setPaymentVersion(version);
        payment.setCreatedAt(now);
        payment = paymentRepo.save(payment);

        EwalletSessionEntity session = new EwalletSessionEntity();
        session.setPaymentId(payment.getId());
        session.setOrderId(order.id());
        session.setProvider(provider);
        session.setCheckoutPath("/pay/mock/" + payment.getId());
        session.setStatus("PENDING");
        session.setExpiresAt(now.plus(EWALLET_SESSION_TTL));
        session.setCreatedAt(now);
        session = ewalletSessionRepo.save(session);

        return new EwalletSessionDto(
                payment.getId(),
                session.getProvider(),
                session.getCheckoutPath(),
                TimeUtil.toVn(session.getExpiresAt())
        );
    }

    @Transactional
    public void handleEwalletCallback(String rawBody, String signature) {
        if (!EwalletSignatureUtil.verify(rawBody, signature, mockSecret)) {
            throw ApiException.unauthorized("Chữ ký webhook ví điện tử không hợp lệ");
        }

        EwalletCallbackPayload payload;
        try {
            payload = objectMapper.readValue(rawBody, EwalletCallbackPayload.class);
        } catch (Exception e) {
            throw ApiException.validation("Nội dung callback ví điện tử không hợp lệ");
        }
        if (payload == null || payload.paymentId() == null) {
            throw ApiException.validation("Thiếu paymentId trong callback ví điện tử");
        }

        PaymentEntity payment = paymentRepo.findById(payload.paymentId())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy giao dịch thanh toán"));

        if (payment.getStatus() == PaymentState.SUCCEEDED || payment.getStatus() == PaymentState.FAILED) {
            return;
        }

        EwalletSessionEntity session = ewalletSessionRepo.findByPaymentId(payment.getId()).orElse(null);
        String normalizedResult = payload.result() == null ? "" : payload.result().trim().toUpperCase(Locale.ROOT);
        boolean succeeded = "SUCCEEDED".equals(normalizedResult) || "SUCCESS".equals(normalizedResult);

        if (!succeeded) {
            payment.setStatus(PaymentState.FAILED);
            paymentRepo.save(payment);
            if (session != null) {
                session.setStatus("FAILED");
                ewalletSessionRepo.save(session);
            }
            return;
        }

        OrderClient.OrderInfo order = orderClient.getOrder(payment.getOrderId());
        if ("PAID".equals(order.paymentStatus())) {
            payment.setStatus(PaymentState.CANCELLED);
            paymentRepo.save(payment);
            if (session != null) {
                session.setStatus("CANCELLED");
                ewalletSessionRepo.save(session);
            }
            return;
        }

        Instant now = clock.instant();
        long version = paymentRepo.findMaxPaymentVersionByOrderId(order.id()) + 1;
        String invoiceNumber = invoiceGen.nextNumber();

        payment.setStatus(PaymentState.SUCCEEDED);
        payment.setPaidAt(now);
        payment.setInvoiceNumber(invoiceNumber);
        payment.setPaymentVersion(version);
        if (payload.reference() != null && !payload.reference().isBlank()) {
            payment.setReference(payload.reference().trim());
        }
        payment = paymentRepo.save(payment);

        if (session != null) {
            session.setStatus("SUCCEEDED");
            ewalletSessionRepo.save(session);
        }

        enqueuePaymentEvents(payment, order, 0L, "EWALLET_WEBHOOK", "SYSTEM");
        scheduleOrderPaymentStatusSync(order, payment);
    }

    @Transactional
    public void simulateEwalletComplete(Long paymentId, String result) {
        String normalized = (result == null || result.isBlank()) ? "SUCCEEDED" : result.trim().toUpperCase(Locale.ROOT);
        EwalletCallbackPayload payload = new EwalletCallbackPayload(
                paymentId,
                normalized,
                "MOCK-EWALLET-" + paymentId
        );
        String rawBody;
        try {
            rawBody = objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot serialize mock ewallet callback", e);
        }
        String signature = EwalletSignatureUtil.sign(rawBody, mockSecret);
        handleEwalletCallback(rawBody, signature);
    }

    public InvoiceDto getInvoice(AuthContext user, Long orderId) {
        user.requireAuthenticated();
        OrderClient.OrderInfo order = orderClient.getOrder(orderId);
        if (!user.hasPerm("PAYMENT_TAKE") && !isOrderOwner(user, order)) {
            throw ApiException.notFound("Không tìm thấy đơn hàng");
        }
        if (!"PAID".equals(order.paymentStatus())) {
            throw new ApiException(ErrorCode.ORDER_NOT_PAID, "Đơn hàng chưa thanh toán");
        }
        PaymentEntity payment = paymentRepo.findFirstByOrderIdAndStatusOrderByPaidAtDesc(orderId, PaymentState.SUCCEEDED)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy hóa đơn"));

        Long branchId = order.branchId() != null ? order.branchId() : 1L;
        BranchPaymentConfig branch = branchConfigCache.getOptional(branchId).orElse(null);
        String branchName = branch != null && branch.branchName() != null ? branch.branchName() : "Mộc Coffee";
        String branchAddress = branch != null && branch.branchAddress() != null ? branch.branchAddress() : "";
        String branchPhone = branch != null && branch.branchPhone() != null ? branch.branchPhone() : "";

        List<InvoiceLine> lines = order.items() == null ? List.of() : order.items().stream()
                .map(it -> new InvoiceLine(
                        it.productName(),
                        it.chosen() == null ? List.of() : it.chosen().stream().map(OrderClient.ChosenOption::optionName).toList(),
                        it.quantity(),
                        it.unitPrice(),
                        it.lineTotal()
                )).toList();

        return new InvoiceDto(
                payment.getInvoiceNumber(),
                order.id(),
                order.code(),
                TimeUtil.toVn(payment.getPaidAt() != null ? payment.getPaidAt() : payment.getCreatedAt()),
                payment.getCashierName(),
                branchName,
                branchAddress,
                branchPhone,
                lines,
                order.subtotal(),
                order.voucherDiscount(),
                order.pointsDiscount(),
                order.deliveryFee(),
                order.total(),
                payment.getMethod(),
                payment.getTendered(),
                payment.getChangeAmount(),
                "Cảm ơn quý khách đã ghé Mộc Coffee!"
        );
    }

    private void validateOrderPayable(OrderClient.OrderInfo order) {
        if ("PAID".equals(order.paymentStatus())) {
            throw new ApiException(ErrorCode.ORDER_ALREADY_PAID, "Đơn hàng đã được thanh toán");
        }
        if ("CANCELLED".equals(order.status()) || "REJECTED".equals(order.status())) {
            throw new ApiException(ErrorCode.ORDER_CLOSED, "Đơn hàng đã đóng");
        }
    }

    private PaymentDto recordSucceededPayment(OrderClient.OrderInfo order, PaymentMethod method, Long billId,
                                              long amount, Long tendered, Long change, String reference,
                                              Long cashierId, String actorRole, Long shiftId) {
        return recordSucceededPayment(order, method, billId, amount, tendered, change, reference,
                cashierId, actorRole, shiftId, true);
    }

    private PaymentDto recordSucceededPayment(OrderClient.OrderInfo order, PaymentMethod method, Long billId,
                                              long amount, Long tendered, Long change, String reference,
                                              Long cashierId, String actorRole, Long shiftId,
                                              boolean markOrderPaid) {
        String cashierName = null;
        if (cashierId != null) {
            try {
                UserClient.UserInfo u = userClient.getUser(cashierId);
                if (u != null) cashierName = u.fullName();
            } catch (Exception ignored) {
            }
        }

        Instant now = clock.instant();
        String invoiceNumber = invoiceGen.nextNumber();
        long version = paymentRepo.findMaxPaymentVersionByOrderId(order.id()) + 1;

        PaymentEntity entity = new PaymentEntity();
        entity.setOrderId(order.id());
        entity.setBillId(billId);
        entity.setMethod(method);
        entity.setAmount(amount);
        entity.setTendered(tendered);
        entity.setChangeAmount(change);
        entity.setStatus(PaymentState.SUCCEEDED);
        entity.setReference(reference);
        entity.setPaidAt(now);
        entity.setCashierId(cashierId);
        entity.setCashierName(cashierName);
        entity.setShiftId(shiftId);
        entity.setInvoiceNumber(invoiceNumber);
        entity.setPaymentVersion(version);
        entity.setCreatedAt(now);
        entity = paymentRepo.save(entity);

        enqueuePaymentEvents(entity, order,
                cashierId != null ? cashierId : 0L,
                cashierName != null ? cashierName : "SYSTEM",
                actorRole != null ? actorRole : "SYSTEM",
                markOrderPaid);
        if (markOrderPaid) {
            scheduleOrderPaymentStatusSync(order, entity);
        }

        return toDto(entity);
    }

    private void enqueuePaymentEvents(PaymentEntity payment, OrderClient.OrderInfo order,
                                      long actorId, String actorName, String actorRole) {
        enqueuePaymentEvents(payment, order, actorId, actorName, actorRole, true);
    }

    private void enqueuePaymentEvents(PaymentEntity payment, OrderClient.OrderInfo order,
                                      long actorId, String actorName, String actorRole,
                                      boolean markOrderPaid) {
        String key = String.valueOf(order.id());
        if (markOrderPaid) {
            EventPayloads.PaymentCompletedPayload completed = new EventPayloads.PaymentCompletedPayload(
                    payment.getId(),
                    order.id(),
                    payment.getBillId() != null ? order.total() : payment.getAmount(),
                    payment.getMethod().name(),
                    payment.getCashierId(),
                    payment.getShiftId(),
                    payment.getPaymentVersion(),
                    TimeUtil.toVn(payment.getPaidAt())
            );
            outboxRelay.enqueue(Topics.PAYMENT_EVENTS, key, EventPayloads.PAYMENT_COMPLETED, completed);
        }

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("paymentId", payment.getId());
        after.put("orderId", order.id());
        if (payment.getBillId() != null) {
            after.put("billId", payment.getBillId());
        }
        after.put("method", payment.getMethod().name());
        after.put("amount", payment.getAmount());
        after.put("invoiceNumber", payment.getInvoiceNumber());
        after.put("version", payment.getPaymentVersion());

        String traceId = MDC.get("traceId");
        EventPayloads.AuditEventPayload audit = new EventPayloads.AuditEventPayload(
                actorId,
                actorName,
                actorRole,
                "PAYMENT_COMPLETED",
                "PAYMENT",
                String.valueOf(payment.getId()),
                null,
                after,
                payment.getReference(),
                traceId == null ? "" : traceId,
                TimeUtil.nowVn(clock)
        );
        outboxRelay.enqueue(Topics.AUDIT_EVENTS, key, EventPayloads.AUDIT_RECORDED, audit);
    }

    private void scheduleOrderPaymentStatusSync(OrderClient.OrderInfo order, PaymentEntity payment) {
        OrderClient.UpdatePaymentStatusRequest req = new OrderClient.UpdatePaymentStatusRequest(
                "PAID",
                payment.getBillId() != null ? order.total() : payment.getAmount(),
                order.refundedTotal(),
                payment.getMethod().name(),
                payment.getPaymentVersion()
        );

        Runnable syncTask = () -> {
            try {
                orderClient.updatePaymentStatus(order.id(), req);
            } catch (Exception e) {
                log.warn("Failed to sync payment-status to order-service for order {} (version={}); "
                        + "will be reconciled via Kafka PAYMENT_COMPLETED: {}",
                        order.id(), payment.getPaymentVersion(), e.getMessage());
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

    private boolean isOrderOwner(AuthContext user, OrderClient.OrderInfo order) {
        if (user.isGuest()) {
            if (user.sessionId() != null && order.sessionId() != null) {
                return user.sessionId().equals(order.sessionId());
            }
            return user.tableId() != null && user.tableId().equals(order.tableId());
        }
        return user.userId() != null && user.userId().equals(order.customerId());
    }

    private PaymentDto toDto(PaymentEntity e) {
        return new PaymentDto(
                e.getId(),
                e.getOrderId(),
                e.getBillId(),
                e.getMethod(),
                e.getAmount(),
                e.getTendered(),
                e.getChangeAmount(),
                e.getStatus(),
                e.getReference(),
                TimeUtil.toVn(e.getPaidAt()),
                e.getCashierId(),
                e.getShiftId(),
                e.getInvoiceNumber()
        );
    }
}
