package com.example.cafe.order.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.order.client.MarketingClient;
import com.example.cafe.order.client.ProductClient;
import com.example.cafe.order.client.StoreClient;
import com.example.cafe.order.client.UserClient;
import com.example.cafe.order.dto.CartDtos;
import com.example.cafe.order.dto.OrderDtos.*;
import com.example.cafe.order.entity.OrderEntity;
import com.example.cafe.order.entity.OrderItemEntity;
import com.example.cafe.order.entity.OrderStatusHistoryEntity;
import com.example.cafe.order.repository.OrderRepository;
import com.example.cafe.order.repository.OrderStatusHistoryRepository;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final Set<OrderStatus> TERMINAL_STATUSES = Set.of(
            OrderStatus.COMPLETED, OrderStatus.CANCELLED, OrderStatus.REJECTED
    );
    private static final Set<OrderStatus> CANCELLED_OR_REJECTED = Set.of(
            OrderStatus.CANCELLED, OrderStatus.REJECTED
    );

    private final OrderRepository orderRepo;
    private final OrderStatusHistoryRepository historyRepo;
    private final OrderCodeGenerator codeGenerator;
    private final CartService cartService;
    private final PickupSlotService pickupSlotService;
    private final ProductClient productClient;
    private final StoreClient storeClient;
    private final UserClient userClient;
    private final MarketingClient marketingClient;
    private final OrderMapper mapper;
    private final OrderEventPublisher eventPublisher;
    private final Clock clock;
    private final int appTier;

    public OrderService(OrderRepository orderRepo,
                        OrderStatusHistoryRepository historyRepo,
                        OrderCodeGenerator codeGenerator,
                        CartService cartService,
                        PickupSlotService pickupSlotService,
                        ProductClient productClient,
                        StoreClient storeClient,
                        UserClient userClient,
                        OrderMapper mapper,
                        OrderEventPublisher eventPublisher,
                        Clock clock) {
        this(orderRepo, historyRepo, codeGenerator, cartService, pickupSlotService,
                productClient, storeClient, userClient, null, mapper, eventPublisher, clock, 1);
    }

    @Autowired
    public OrderService(OrderRepository orderRepo,
                        OrderStatusHistoryRepository historyRepo,
                        OrderCodeGenerator codeGenerator,
                        CartService cartService,
                        PickupSlotService pickupSlotService,
                        ProductClient productClient,
                        StoreClient storeClient,
                        UserClient userClient,
                        MarketingClient marketingClient,
                        OrderMapper mapper,
                        OrderEventPublisher eventPublisher,
                        Clock clock,
                        @Value("${app.tier:1}") int appTier) {
        this.orderRepo = orderRepo;
        this.historyRepo = historyRepo;
        this.codeGenerator = codeGenerator;
        this.cartService = cartService;
        this.pickupSlotService = pickupSlotService;
        this.productClient = productClient;
        this.storeClient = storeClient;
        this.userClient = userClient;
        this.marketingClient = marketingClient;
        this.mapper = mapper;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.appTier = appTier;
    }

    // ==================== QUOTE ====================

    public PriceQuote quote(AuthContext user, CreateOrderRequest req) {
        user.requireAuthenticated();
        if (req.channel() == OrderChannel.POS && !user.hasPerm("ORDER_POS_CREATE")) {
            throw ApiException.forbidden("Thiếu quyền ORDER_POS_CREATE");
        }
        List<QuoteProblem> problems = new ArrayList<>();

        List<CartDtos.CartLineInput> inputs;
        if (req.items() != null && !req.items().isEmpty()) {
            inputs = req.items();
        } else if (user.isCustomer() || user.isGuest()) {
            inputs = cartService.loadStored(user).stream()
                    .map(s -> new CartDtos.CartLineInput(s.productId(), s.quantity(), s.selections(), s.note()))
                    .toList();
        } else {
            inputs = List.of();
        }

        long subtotal = 0L;
        if (inputs.isEmpty()) {
            problems.add(new QuoteProblem(ErrorCode.CART_EMPTY.name(), "Giỏ hàng trống"));
        } else {
            try {
                ProductClient.ResolveResponse resolved = resolveLines(inputs);
                Map<Integer, ProductClient.ResolvedLine> lineByRef = indexLines(resolved);
                for (int i = 0; i < inputs.size(); i++) {
                    ProductClient.ResolvedLine rl = lineByRef.get(i);
                    if (rl != null) {
                        subtotal += rl.unitPrice() * inputs.get(i).quantity();
                    }
                }
                if (resolved != null && resolved.problems() != null) {
                    for (ProductClient.ResolveProblem p : resolved.problems()) {
                        ProductClient.ResolvedLine rl = lineByRef.get(p.ref());
                        String name = rl != null ? rl.productName() : ("#" + p.productId());
                        String code = p.code() != null ? p.code() : ErrorCode.PRODUCT_UNAVAILABLE.name();
                        problems.add(new QuoteProblem(code, "Món \"" + name + "\" hiện không khả dụng"));
                    }
                }
            } catch (ApiException e) {
                problems.add(new QuoteProblem(e.getCode().name(), e.getMessage()));
            } catch (Exception e) {
                problems.add(new QuoteProblem(ErrorCode.SERVICE_UNAVAILABLE.name(), "Không thể kiểm tra giá sản phẩm"));
            }
        }

        long deliveryFee = 0L;
        long voucherDiscount = 0L;
        long pointsDiscount = 0L;
        Object voucherObj = null;
        Long previewPointsToEarn = null;

        boolean hasVoucher = req.voucherCode() != null && !req.voucherCode().isBlank();
        boolean hasPoints = req.usePoints() > 0;

        if (req.channel() == OrderChannel.DELIVERY && appTier < 2) {
            problems.add(new QuoteProblem(ErrorCode.FEATURE_UNAVAILABLE.name(), "Tính năng giao hàng chưa khả dụng"));
        }
        if (appTier < 2) {
            if (hasVoucher) {
                problems.add(new QuoteProblem(ErrorCode.SERVICE_UNAVAILABLE.name(), "Dịch vụ voucher chưa khả dụng"));
            }
            if (hasPoints) {
                problems.add(new QuoteProblem(ErrorCode.SERVICE_UNAVAILABLE.name(), "Dịch vụ điểm thưởng chưa khả dụng"));
            }
        }
        if (user.isGuest() && req.channel() != OrderChannel.QR_TABLE) {
            problems.add(new QuoteProblem(ErrorCode.PERMISSION_DENIED.name(), "Khách tại bàn chỉ được đặt kênh QR_TABLE"));
        }

        if (req.channel() == OrderChannel.QR_TABLE || req.channel() == OrderChannel.PICKUP
                || (req.channel() == OrderChannel.DELIVERY && appTier >= 2)) {
            try {
                StoreClient.BranchOrderContext branch = storeClient.getBranchOrderContext(user.branchId());
                if (req.channel() == OrderChannel.QR_TABLE) {
                    if (!branch.isOpenNow()) {
                        problems.add(new QuoteProblem(ErrorCode.STORE_CLOSED.name(), "Quán hiện đang đóng cửa"));
                    }
                    if (req.tableToken() == null || req.tableToken().isBlank()) {
                        problems.add(new QuoteProblem(ErrorCode.TABLE_TOKEN_INVALID.name(), "Thiếu mã bàn QR"));
                    } else {
                        try {
                            StoreClient.TableTokenInfo t = storeClient.byToken(req.tableToken());
                            if (user.isGuest() && user.tableId() != null && !user.tableId().equals(t.tableId())) {
                                problems.add(new QuoteProblem(ErrorCode.PERMISSION_DENIED.name(), "Bạn chỉ có thể đặt cho bàn của mình"));
                            }
                        } catch (ApiException e) {
                            problems.add(new QuoteProblem(e.getCode().name(), e.getMessage()));
                        }
                    }
                } else if (req.channel() == OrderChannel.PICKUP) {
                    String slotErr = validatePickupSlot(branch, req.pickupSlotStart());
                    if (slotErr != null) {
                        problems.add(new QuoteProblem(slotErr, ErrorCode.SLOT_FULL.name().equals(slotErr)
                                ? "Khung giờ nhận đã đầy" : "Khung giờ nhận không hợp lệ"));
                    }
                } else if (req.channel() == OrderChannel.DELIVERY) {
                    if (branch.shipping() == null || !branch.shipping().enabled()) {
                        problems.add(new QuoteProblem(ErrorCode.DELIVERY_DISABLED.name(), "Cửa hàng tạm tắt giao hàng"));
                    } else if (req.delivery() == null || req.delivery().lat() == null || req.delivery().lng() == null) {
                        problems.add(new QuoteProblem(ErrorCode.VALIDATION_FAILED.name(), "Thiếu thông tin toạ độ giao hàng"));
                    } else {
                        StoreClient.DeliveryQuote dq = storeClient.getDeliveryQuote(
                                user.branchId(), req.delivery().lat(), req.delivery().lng(), subtotal);
                        if (dq == null) {
                            problems.add(new QuoteProblem(ErrorCode.SERVICE_UNAVAILABLE.name(), "Không thể tính phí giao hàng"));
                        } else if (!dq.deliverable()) {
                            ErrorCode code = mapDeliveryQuoteError(dq);
                            problems.add(new QuoteProblem(code.name(), deliveryErrorMessage(code)));
                        } else {
                            deliveryFee = dq.fee();
                        }
                    }
                }
            } catch (Exception e) {
                problems.add(new QuoteProblem(ErrorCode.SERVICE_UNAVAILABLE.name(), "Không thể kiểm tra thông tin cửa hàng"));
            }
        }

        if (appTier >= 2 && (hasVoucher || hasPoints)) {
            if (marketingClient == null) {
                problems.add(new QuoteProblem(ErrorCode.SERVICE_UNAVAILABLE.name(), "Dịch vụ khuyến mãi tạm không khả dụng"));
            } else {
                try {
                    MarketingClient.PromotionPreviewResponse preview = marketingClient.preview(
                            new MarketingClient.PromotionPreviewRequest(
                                    user.userId(), subtotal, req.channel().name(), req.voucherCode(), req.usePoints()
                            )
                    );
                    if (preview != null) {
                        voucherDiscount = preview.voucherDiscount();
                        pointsDiscount = preview.pointsDiscount();
                        previewPointsToEarn = preview.pointsToEarn();
                        voucherObj = preview.voucherValidation();
                        if (preview.problems() != null) {
                            for (MarketingClient.PromotionProblem p : preview.problems()) {
                                problems.add(new QuoteProblem(p.code(), p.message()));
                            }
                        }
                    }
                } catch (ApiException e) {
                    problems.add(new QuoteProblem(e.getCode().name(), e.getMessage()));
                } catch (Exception e) {
                    problems.add(new QuoteProblem(ErrorCode.SERVICE_UNAVAILABLE.name(), "Dịch vụ khuyến mãi tạm không khả dụng"));
                }
            }
        }

        long total = Math.max(0L, subtotal - voucherDiscount - pointsDiscount + deliveryFee);
        long pointsToEarn = previewPointsToEarn != null
                ? previewPointsToEarn
                : (user.isCustomer()
                ? PricingCalculator.pointsToEarn(subtotal, voucherDiscount, pointsDiscount, PricingCalculator.DEFAULT_POINTS_PER_AMOUNT, 1.0)
                : 0L);

        return new PriceQuote(subtotal, voucherDiscount, pointsDiscount, deliveryFee, total, pointsToEarn, voucherObj, problems);
    }

    // ==================== CREATE CUSTOMER ORDER ====================

    @Transactional
    public OrderDto createCustomerOrder(AuthContext user, CreateOrderRequest req) {
        return createCustomerOrderInternal(user, req, null, true);
    }

    @Transactional
    public OrderDto createCustomerOrderFromItems(AuthContext user,
                                                 CreateOrderRequest req,
                                                 List<CartDtos.CartLineInput> explicitItems) {
        return createCustomerOrderInternal(user, req, explicitItems, false);
    }

    private OrderDto createCustomerOrderInternal(AuthContext user,
                                                 CreateOrderRequest req,
                                                 List<CartDtos.CartLineInput> explicitItems,
                                                 boolean clearCart) {
        user.requireAnyRole("CUSTOMER", "GUEST");

        if (req.channel() == OrderChannel.DELIVERY && appTier < 2) {
            throw new ApiException(ErrorCode.FEATURE_UNAVAILABLE, "Tính năng giao hàng chưa khả dụng");
        }
        if (req.channel() == OrderChannel.POS) {
            throw ApiException.forbidden("Không được phép đặt kênh POS");
        }
        if (user.isGuest() && req.channel() != OrderChannel.QR_TABLE) {
            throw ApiException.forbidden("Khách tại bàn chỉ được đặt kênh QR_TABLE");
        }
        boolean hasPromo = (req.voucherCode() != null && !req.voucherCode().isBlank()) || req.usePoints() > 0;
        if (hasPromo && appTier < 2) {
            throw ApiException.serviceUnavailable("Dịch vụ voucher/điểm thưởng chưa khả dụng");
        }

        List<CartDtos.CartLineInput> inputs;
        if (explicitItems != null) {
            if (explicitItems.isEmpty()) {
                throw new ApiException(ErrorCode.CART_EMPTY, "Giỏ hàng trống");
            }
            inputs = explicitItems;
        } else {
            List<CartDtos.StoredCartItem> stored = cartService.loadStored(user);
            if (stored.isEmpty()) {
                throw new ApiException(ErrorCode.CART_EMPTY, "Giỏ hàng trống");
            }
            inputs = stored.stream()
                    .map(s -> new CartDtos.CartLineInput(s.productId(), s.quantity(), s.selections(), s.note()))
                    .toList();
        }

        List<ProductClient.ResolvedLine> resolvedLines = resolveLinesStrict(inputs);
        long previewSubtotal = 0L;
        for (int i = 0; i < inputs.size(); i++) {
            previewSubtotal += resolvedLines.get(i).unitPrice() * inputs.get(i).quantity();
        }

        Long branchId = user.branchId();
        StoreClient.BranchOrderContext branch = storeClient.getBranchOrderContext(branchId);

        ServiceType serviceType;
        Long tableId = null;
        String tableName = null;
        String sessionId = null;
        Instant pickupAt = null;
        String reservedSlotKey = null;
        long deliveryFee = 0L;
        Double deliveryDistanceKm = null;
        Integer deliveryEtaMinutes = null;

        if (req.channel() == OrderChannel.QR_TABLE) {
            if (!branch.isOpenNow()) {
                throw new ApiException(ErrorCode.STORE_CLOSED, "Quán hiện đang đóng cửa");
            }
            if (req.tableToken() == null || req.tableToken().isBlank()) {
                throw new ApiException(ErrorCode.TABLE_TOKEN_INVALID, "Mã bàn QR không hợp lệ");
            }
            StoreClient.TableTokenInfo tableInfo = storeClient.byToken(req.tableToken());
            if (user.isGuest() && (user.tableId() == null || !user.tableId().equals(tableInfo.tableId()))) {
                throw ApiException.forbidden("Bạn chỉ có thể đặt cho bàn của mình");
            }
            serviceType = ServiceType.DINE_IN;
            tableId = tableInfo.tableId();
            tableName = tableInfo.tableName();
            sessionId = user.isGuest() && user.sessionId() != null ? user.sessionId() : tableInfo.sessionId();
            if (tableInfo.branchId() != null) {
                branchId = tableInfo.branchId();
            }
        } else if (req.channel() == OrderChannel.DELIVERY) {
            serviceType = ServiceType.DELIVERY;
            if (branch.shipping() == null || !branch.shipping().enabled()) {
                throw new ApiException(ErrorCode.DELIVERY_DISABLED, "Cửa hàng tạm tắt giao hàng");
            }
            if (req.delivery() == null || req.delivery().lat() == null || req.delivery().lng() == null) {
                throw ApiException.validation("Thiếu thông tin giao hàng");
            }
            StoreClient.DeliveryQuote dq = storeClient.getDeliveryQuote(
                    branchId, req.delivery().lat(), req.delivery().lng(), previewSubtotal);
            if (dq == null) {
                throw ApiException.serviceUnavailable("Không thể tính phí giao hàng");
            }
            if (!dq.deliverable()) {
                ErrorCode errCode = mapDeliveryQuoteError(dq);
                throw new ApiException(errCode, deliveryErrorMessage(errCode));
            }
            deliveryFee = dq.fee();
            deliveryDistanceKm = dq.distanceKm();
            if (dq.etaMinutes() > 0) {
                deliveryEtaMinutes = dq.etaMinutes();
            }
        } else {
            serviceType = ServiceType.TAKE_AWAY;
            String err = validatePickupSlot(branch, req.pickupSlotStart());
            if (ErrorCode.SLOT_INVALID.name().equals(err)) {
                throw new ApiException(ErrorCode.SLOT_INVALID, "Khung giờ nhận không hợp lệ");
            }
            if (ErrorCode.STORE_CLOSED.name().equals(err)) {
                throw new ApiException(ErrorCode.STORE_CLOSED, "Quán không mở cửa hôm nay");
            }
            reservedSlotKey = pickupSlotService.reserve(
                    branchId,
                    req.pickupSlotStart(),
                    branch.pickup().slotMinutes(),
                    branch.pickup().maxOrdersPerSlot()
            );
            pickupAt = req.pickupSlotStart().toInstant();
        }

        String reservedPromoId = null;
        try {
            Long customerId = user.isCustomer() ? user.userId() : null;
            String customerName = req.customerName();
            String customerPhone = req.customerPhone();
            if (user.isCustomer()) {
                if (customerName == null || customerName.isBlank() || customerPhone == null || customerPhone.isBlank()) {
                    try {
                        UserClient.UserInfo u = userClient.getUser(user.userId());
                        if (customerName == null || customerName.isBlank()) customerName = u.fullName();
                        if (customerPhone == null || customerPhone.isBlank()) customerPhone = u.phone();
                    } catch (Exception ignored) {
                    }
                }
                if (customerName == null || customerName.isBlank()) customerName = "Khách #" + user.userId();
            } else {
                if (customerName == null || customerName.isBlank()) {
                    customerName = "Khách " + (tableName != null ? tableName : "tại bàn");
                }
            }

            String appliedVoucherCode = null;
            long voucherDiscount = 0L;
            int pointsUsed = 0;
            long pointsDiscount = 0L;
            if (appTier >= 2 && hasPromo) {
                if (marketingClient == null) {
                    throw ApiException.serviceUnavailable("Dịch vụ khuyến mãi tạm không khả dụng");
                }
                MarketingClient.PromotionReserveResponse reserved;
                try {
                    reserved = marketingClient.reserve(new MarketingClient.PromotionReserveRequest(
                            customerId, previewSubtotal, req.channel().name(), req.voucherCode(), req.usePoints()
                    ));
                } catch (ApiException e) {
                    throw e;
                } catch (Exception e) {
                    throw ApiException.serviceUnavailable("Dịch vụ khuyến mãi tạm không khả dụng");
                }
                if (reserved == null || reserved.reservationId() == null || reserved.reservationId().isBlank()) {
                    throw ApiException.serviceUnavailable("Dịch vụ khuyến mãi tạm không khả dụng");
                }
                reservedPromoId = reserved.reservationId();
                appliedVoucherCode = reserved.voucherCode();
                voucherDiscount = reserved.voucherDiscount();
                pointsUsed = reserved.pointsUsed();
                pointsDiscount = reserved.pointsDiscount();
            }

            Instant now = clock.instant();
            OrderEntity order = new OrderEntity();
            order.setCode(codeGenerator.nextCode());
            order.setBranchId(branchId);
            order.setChannel(req.channel());
            order.setServiceType(serviceType);
            order.setStatus(OrderStatus.PENDING);
            order.setPaymentStatus(PaymentStatus.UNPAID);
            order.setPaymentMethod(req.paymentMethod());
            order.setCustomerId(customerId);
            order.setCustomerName(customerName);
            order.setCustomerPhone(customerPhone);
            order.setTableId(tableId);
            order.setTableName(tableName);
            order.setSessionId(sessionId);
            order.setPickupAt(pickupAt);
            order.setNote(req.note());
            order.setCreatedAt(now);
            order.setUpdatedAt(now);

            if (req.channel() == OrderChannel.DELIVERY && req.delivery() != null) {
                String recipient = (req.delivery().recipient() != null && !req.delivery().recipient().isBlank())
                        ? req.delivery().recipient().trim() : customerName;
                String phone = (req.delivery().phone() != null && !req.delivery().phone().isBlank())
                        ? req.delivery().phone().trim() : customerPhone;
                String address = req.delivery().address() != null ? req.delivery().address().trim() : "";
                double lat = req.delivery().lat();
                double lng = req.delivery().lng();
                double dist = deliveryDistanceKm != null ? deliveryDistanceKm : 0.0;
                DeliveryInfo info = new DeliveryInfo(recipient, phone, address, lat, lng, dist, deliveryFee);
                order.setDeliveryJson(mapper.writeJson(info));
                order.setDeliveryRecipient(recipient);
                order.setDeliveryPhone(phone);
                order.setDeliveryAddress(address);
                order.setDeliveryLat(lat);
                order.setDeliveryLng(lng);
                order.setDeliveryDistanceKm(dist);
                order.setDeliveryFee(deliveryFee);
                if (deliveryEtaMinutes != null) {
                    order.setEtaMinutes(deliveryEtaMinutes);
                }
            }

            if (reservedPromoId != null) {
                order.setPromoReservationId(reservedPromoId);
                order.setVoucherCode(appliedVoucherCode);
                order.setVoucherDiscount(voucherDiscount);
                order.setPointsUsed(pointsUsed);
                order.setPointsDiscount(pointsDiscount);
            }

            long subtotal = appendResolvedItems(order, inputs, resolvedLines);
            order.setSubtotal(subtotal);
            order.setTotal(Math.max(0L, subtotal - voucherDiscount - pointsDiscount + deliveryFee));

            order = orderRepo.save(order);
            recordHistory(order.getId(), null, OrderStatus.PENDING, null, user.userId(), now);

            final String slotToReleaseOnRollback = reservedSlotKey;
            final String promoReservation = reservedPromoId;
            final Long savedOrderId = order.getId();
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                if (clearCart) {
                                    cartService.clear(user);
                                }
                                if (promoReservation != null && marketingClient != null) {
                                    try {
                                        marketingClient.commit(promoReservation,
                                                new MarketingClient.PromotionCommitRequest(savedOrderId));
                                    } catch (Exception e) {
                                        log.error("Failed to commit promo reservation {} for order {}: {}",
                                                promoReservation, savedOrderId, e.getMessage());
                                    }
                                }
                            }

                            @Override
                            public void afterCompletion(int status) {
                                if (status != STATUS_COMMITTED) {
                                    if (slotToReleaseOnRollback != null) {
                                        pickupSlotService.release(slotToReleaseOnRollback);
                                    }
                                    if (promoReservation != null && marketingClient != null) {
                                        try {
                                            marketingClient.release(promoReservation);
                                        } catch (Exception e) {
                                            log.warn("Failed to release promo reservation {}: {}",
                                                    promoReservation, e.getMessage());
                                        }
                                    }
                                }
                            }
                        }
                );
                // Ownership transferred to TransactionSynchronization
                reservedSlotKey = null;
                reservedPromoId = null;
            } else {
                if (clearCart) {
                    cartService.clear(user);
                }
                if (promoReservation != null && marketingClient != null) {
                    marketingClient.commit(promoReservation,
                            new MarketingClient.PromotionCommitRequest(savedOrderId));
                    reservedPromoId = null;
                }
            }

            if (req.channel() == OrderChannel.QR_TABLE && tableId != null) {
                try {
                    StoreClient.OrderAttachedResponse attached = storeClient.orderAttached(
                            tableId, new StoreClient.OrderAttachedRequest(order.getId(), sessionId, order.getTotal()));
                    if (attached != null && attached.sessionId() != null) {
                        order.setSessionId(attached.sessionId());
                        order = orderRepo.save(order);
                    }
                } catch (Exception e) {
                    log.warn("Failed to notify store-service order-attached for order {}: {}", order.getId(), e.getMessage());
                }
            }

            OrderDto dto = mapper.toDto(order);
            enqueueOrderCreated(order, dto);
            enqueueOrderStatusChanged(order, null);
            return dto;
        } catch (RuntimeException ex) {
            if (reservedSlotKey != null) {
                pickupSlotService.release(reservedSlotKey);
            }
            if (reservedPromoId != null && marketingClient != null) {
                try {
                    marketingClient.release(reservedPromoId);
                } catch (Exception e) {
                    log.warn("Failed to release promo reservation {} after error: {}", reservedPromoId, e.getMessage());
                }
            }
            throw ex;
        }
    }

    // ==================== CUSTOMER VIEW / CANCEL / REORDER ====================

    public PageResponse<OrderSummaryDto> myOrders(AuthContext user, OrderStatus status, int page, int size) {
        user.requireAnyRole("CUSTOMER", "GUEST");
        int safeSize = Math.min(Math.max(size, 1), 100);
        PageRequest pr = PageRequest.of(Math.max(page, 0), safeSize);
        Page<OrderEntity> result;
        if (user.isGuest()) {
            if (user.sessionId() == null || user.sessionId().isBlank()) {
                return new PageResponse<>(List.of(), page, safeSize, 0, 0);
            }
            result = status == null
                    ? orderRepo.findBySessionIdOrderByCreatedAtDesc(user.sessionId(), pr)
                    : orderRepo.findBySessionIdAndStatusOrderByCreatedAtDesc(user.sessionId(), status, pr);
        } else {
            result = status == null
                    ? orderRepo.findByCustomerIdOrderByCreatedAtDesc(user.userId(), pr)
                    : orderRepo.findByCustomerIdAndStatusOrderByCreatedAtDesc(user.userId(), status, pr);
        }
        return new PageResponse<>(
                result.getContent().stream().map(mapper::toSummary).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    public OrderDto getOrder(AuthContext user, Long id) {
        user.requireAuthenticated();
        OrderEntity order = orderRepo.findById(id).orElseThrow(ApiException::notFound);
        if (!canViewOrder(user, order)) {
            throw ApiException.notFound();
        }
        return mapper.toDto(order);
    }

    @Transactional
    public OrderDto customerCancel(AuthContext user, Long id, String reason) {
        user.requireAnyRole("CUSTOMER", "GUEST");
        OrderEntity order = orderRepo.findById(id).orElseThrow(ApiException::notFound);
        if (!isOwner(user, order)) {
            throw ApiException.notFound();
        }
        OrderStatus prevStatus = order.getStatus();
        OrderStatusMachine.validateCustomerCancel(prevStatus);

        Instant now = clock.instant();
        String finalReason = reason != null && !reason.isBlank() ? reason.trim() : "Khách tự huỷ";
        order.setStatus(OrderStatus.CANCELLED);
        order.setReason(finalReason);
        order.setUpdatedAt(now);
        order = orderRepo.save(order);

        recordHistory(order.getId(), prevStatus, OrderStatus.CANCELLED, finalReason, user.userId(), now);
        releasePickupSlotIfApplicable(order);
        notifyTableUpdated(order, -order.getTotal(), true);
        enqueueOrderStatusChanged(order, prevStatus);
        return mapper.toDto(order);
    }

    @Transactional
    public void customerCancelRequest(AuthContext user, Long id, String reason) {
        user.requireAnyRole("CUSTOMER", "GUEST");
        OrderEntity order = orderRepo.findById(id).orElseThrow(ApiException::notFound);
        if (!isOwner(user, order)) {
            throw ApiException.notFound();
        }
        OrderStatusMachine.requireNotClosed(order.getStatus());

        EventPayloads.OrderCancelRequestedPayload payload = new EventPayloads.OrderCancelRequestedPayload(
                order.getId(),
                order.getCode(),
                order.getCustomerId(),
                order.getSessionId(),
                reason != null ? reason.trim() : "",
                TimeUtil.nowVn(clock)
        );
        eventPublisher.enqueueOrderEvent(String.valueOf(order.getId()), EventPayloads.ORDER_CANCEL_REQUESTED, payload);
    }

    public ReorderResult reorder(AuthContext user, Long id) {
        user.requireAnyRole("CUSTOMER");
        OrderEntity order = orderRepo.findById(id).orElseThrow(ApiException::notFound);
        if (!isOwner(user, order)) {
            throw ApiException.notFound();
        }
        List<SkippedReorderItem> skipped = new ArrayList<>();
        for (OrderItemEntity item : order.getItems()) {
            List<CartDtos.ChosenOption> chosen = mapper.parseChosen(item.getChosenJson());
            Map<Long, List<Long>> grouped = new LinkedHashMap<>();
            for (CartDtos.ChosenOption co : chosen) {
                grouped.computeIfAbsent(co.groupId(), k -> new ArrayList<>()).add(co.optionId());
            }
            List<CartDtos.OptionSelection> selections = grouped.entrySet().stream()
                    .map(e -> new CartDtos.OptionSelection(e.getKey(), e.getValue()))
                    .toList();
            CartDtos.CartLineInput input = new CartDtos.CartLineInput(
                    item.getProductId(), item.getQuantity(), selections, item.getNote());
            try {
                ProductClient.ResolveResponse res = productClient.resolve(
                        new ProductClient.ResolveRequest(List.of(new ProductClient.ResolveItem(0, input.productId(), selections)))
                );
                if (res == null || (res.problems() != null && !res.problems().isEmpty())) {
                    String code = (res != null && res.problems() != null && !res.problems().isEmpty())
                            ? res.problems().get(0).code() : "PRODUCT_UNAVAILABLE";
                    String reason = mapReorderSkipReason(code);
                    skipped.add(new SkippedReorderItem(item.getProductId(), item.getProductName(), reason));
                } else if (res.lines() == null || res.lines().isEmpty()) {
                    skipped.add(new SkippedReorderItem(item.getProductId(), item.getProductName(), "PRODUCT_REMOVED"));
                } else {
                    cartService.addRawValidated(user, input);
                }
            } catch (ApiException e) {
                skipped.add(new SkippedReorderItem(item.getProductId(), item.getProductName(),
                        mapReorderSkipReason(e.getCode().name())));
            }
        }
        CartDtos.Cart cart = cartService.getCart(user);
        return new ReorderResult(cart, skipped);
    }

    private String mapReorderSkipReason(String code) {
        if (code == null) return "PRODUCT_UNAVAILABLE";
        return switch (code) {
            case "NOT_FOUND" -> "PRODUCT_REMOVED";
            case "OPTION_UNAVAILABLE", "OPTION_INVALID" -> "OPTION_UNAVAILABLE";
            default -> "PRODUCT_UNAVAILABLE";
        };
    }

    // ==================== STAFF / POS ====================

    public PageResponse<OrderSummaryDto> searchStaffOrders(
            AuthContext user,
            OrderStatus status,
            OrderChannel channel,
            PaymentStatus paymentStatus,
            Long tableId,
            OffsetDateTime from,
            OffsetDateTime to,
            String q,
            int page,
            int size
    ) {
        user.requirePerm("ORDER_VIEW_ALL");
        int safeSize = Math.min(Math.max(size, 1), 100);
        PageRequest pr = PageRequest.of(Math.max(page, 0), safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        Specification<OrderEntity> spec = (root, query, cb) -> {
            List<Predicate> preds = new ArrayList<>();
            if (status != null) preds.add(cb.equal(root.get("status"), status));
            if (channel != null) preds.add(cb.equal(root.get("channel"), channel));
            if (paymentStatus != null) preds.add(cb.equal(root.get("paymentStatus"), paymentStatus));
            if (tableId != null) preds.add(cb.equal(root.get("tableId"), tableId));
            if (from != null) preds.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from.toInstant()));
            if (to != null) preds.add(cb.lessThanOrEqualTo(root.get("createdAt"), to.toInstant()));
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase() + "%";
                preds.add(cb.or(
                        cb.like(cb.lower(root.get("code")), pattern),
                        cb.like(cb.lower(root.get("customerName")), pattern),
                        cb.like(cb.lower(root.get("customerPhone")), pattern),
                        cb.like(cb.lower(root.get("tableName")), pattern)
                ));
            }
            return cb.and(preds.toArray(new Predicate[0]));
        };

        Page<OrderEntity> res = orderRepo.findAll(spec, pr);
        return new PageResponse<>(
                res.getContent().stream().map(mapper::toSummary).toList(),
                res.getNumber(),
                res.getSize(),
                res.getTotalElements(),
                res.getTotalPages()
        );
    }

    public List<OrderDto> getInbox(AuthContext user) {
        user.requirePerm("ORDER_CONFIRM");
        return orderRepo.findByStatusOrderByCreatedAtAsc(OrderStatus.PENDING)
                .stream().map(mapper::toDto).toList();
    }

    @Transactional
    public OrderDto createPosOrder(AuthContext user, CreateOrderRequest req) {
        user.requirePerm("ORDER_POS_CREATE");
        if (req.items() == null || req.items().isEmpty()) {
            throw new ApiException(ErrorCode.CART_EMPTY, "Danh sách món không được trống");
        }
        ServiceType serviceType = req.serviceType() != null ? req.serviceType() : ServiceType.TAKE_AWAY;
        List<ProductClient.ResolvedLine> resolvedLines = resolveLinesStrict(req.items());

        Long tableId = null;
        String tableName = null;
        String sessionId = null;
        if (serviceType == ServiceType.DINE_IN && req.tableId() != null) {
            StoreClient.TableInfo t = storeClient.getTable(req.tableId());
            tableId = t.tableId();
            tableName = t.tableName();
            sessionId = t.sessionId();
        }

        Long customerId = null;
        String customerName = req.customerName();
        String customerPhone = req.customerPhone();
        if (customerPhone != null && !customerPhone.isBlank()) {
            try {
                UserClient.UserPhoneInfo found = userClient.byPhone(customerPhone.trim());
                if (found != null) {
                    customerId = found.id();
                    if (customerName == null || customerName.isBlank()) customerName = found.fullName();
                }
            } catch (Exception ignored) {
            }
        }
        if (customerName == null || customerName.isBlank()) {
            customerName = tableName != null ? "Khách " + tableName : "Khách lẻ";
        }

        String staffName = "Nhân viên #" + user.userId();
        try {
            UserClient.UserInfo staff = userClient.getUser(user.userId());
            if (staff != null && staff.fullName() != null) staffName = staff.fullName();
        } catch (Exception ignored) {
        }

        Instant now = clock.instant();
        OrderEntity order = new OrderEntity();
        order.setCode(codeGenerator.nextCode());
        order.setBranchId(user.branchId());
        order.setChannel(OrderChannel.POS);
        order.setServiceType(serviceType);
        order.setStatus(OrderStatus.CONFIRMED);
        order.setPaymentStatus(PaymentStatus.UNPAID);
        order.setPaymentMethod(req.paymentMethod());
        order.setCustomerId(customerId);
        order.setCustomerName(customerName);
        order.setCustomerPhone(customerPhone);
        order.setTableId(tableId);
        order.setTableName(tableName);
        order.setSessionId(sessionId);
        order.setNote(req.note());
        order.setCreatedById(user.userId());
        order.setCreatedByName(staffName);
        order.setCreatedAt(now);
        order.setConfirmedAt(now);
        order.setUpdatedAt(now);

        long subtotal = appendResolvedItems(order, req.items(), resolvedLines);
        order.setSubtotal(subtotal);
        order.setTotal(subtotal);

        order = orderRepo.save(order);
        recordHistory(order.getId(), null, OrderStatus.CONFIRMED, null, user.userId(), now);

        if (tableId != null) {
            try {
                StoreClient.OrderAttachedResponse attached = storeClient.orderAttached(
                        tableId, new StoreClient.OrderAttachedRequest(order.getId(), sessionId, order.getTotal()));
                if (attached != null && attached.sessionId() != null) {
                    order.setSessionId(attached.sessionId());
                    order = orderRepo.save(order);
                }
            } catch (Exception e) {
                log.warn("Failed to attach POS order {} to table {}: {}", order.getId(), tableId, e.getMessage());
            }
        }

        OrderDto dto = mapper.toDto(order);
        enqueueOrderCreated(order, dto);
        enqueueOrderStatusChanged(order, null);
        return dto;
    }

    @Transactional
    public OrderDto addItems(AuthContext user, Long id, AddOrderItemsRequest req) {
        user.requirePerm("ORDER_POS_CREATE");
        OrderEntity order = orderRepo.findById(id).orElseThrow(ApiException::notFound);
        if (order.getPaymentStatus() == PaymentStatus.PAID) {
            throw new ApiException(ErrorCode.ORDER_ALREADY_PAID, "Đơn đã thanh toán, không thể thêm món");
        }
        OrderStatusMachine.requireNotClosed(order.getStatus());

        List<ProductClient.ResolvedLine> resolvedLines = resolveLinesStrict(req.items());
        long addedTotal = appendResolvedItems(order, req.items(), resolvedLines);
        recalcTotals(order);
        order.setUpdatedAt(clock.instant());
        order = orderRepo.save(order);

        notifyTableUpdated(order, addedTotal, false);
        OrderDto dto = mapper.toDto(order);
        eventPublisher.enqueueOrderEvent(String.valueOf(order.getId()), EventPayloads.ORDER_ITEMS_ADDED, dto);
        return dto;
    }

    @Transactional
    public OrderDto voidItem(AuthContext user, Long orderId, Long orderItemId, String reason) {
        user.requirePerm("ORDER_POS_CREATE");
        OrderEntity order = orderRepo.findById(orderId).orElseThrow(ApiException::notFound);
        if (order.getPaymentStatus() == PaymentStatus.PAID) {
            throw new ApiException(ErrorCode.ORDER_ALREADY_PAID, "Đơn đã thanh toán, không thể huỷ món");
        }
        OrderStatusMachine.requireNotClosed(order.getStatus());
        OrderItemEntity target = order.getItems().stream()
                .filter(it -> it.getId().equals(orderItemId))
                .findFirst()
                .orElseThrow(ApiException::notFound);
        if (target.getPrepStatus() != PrepStatus.QUEUED) {
            throw new ApiException(ErrorCode.ITEM_NOT_VOIDABLE, "Chỉ có thể huỷ món đang ở trạng thái QUEUED");
        }
        long removedTotal = target.getLineTotal();
        order.removeItem(target);
        recalcTotals(order);
        order.setUpdatedAt(clock.instant());
        order = orderRepo.save(order);

        notifyTableUpdated(order, -removedTotal, false);
        OrderDto dto = mapper.toDto(order);
        eventPublisher.enqueueOrderEvent(String.valueOf(order.getId()), EventPayloads.ORDER_ITEMS_ADDED, dto);
        return dto;
    }

    @Transactional
    public OrderDto confirmOrder(AuthContext user, Long id, StaffConfirmRequest req) {
        user.requirePerm("ORDER_CONFIRM");
        OrderEntity order = orderRepo.findById(id).orElseThrow(ApiException::notFound);
        OrderStatus prevStatus = order.getStatus();
        OrderStatusMachine.validateTransition(prevStatus, OrderStatus.CONFIRMED, order.getServiceType(), order.getPaymentStatus());

        Instant now = clock.instant();
        order.setStatus(OrderStatus.CONFIRMED);
        order.setConfirmedAt(now);
        if (req != null && req.etaMinutes() != null) {
            order.setEtaMinutes(req.etaMinutes());
        }
        order.setUpdatedAt(now);
        order = orderRepo.save(order);

        recordHistory(order.getId(), prevStatus, OrderStatus.CONFIRMED, null, user.userId(), now);
        enqueueOrderStatusChanged(order, prevStatus);
        return mapper.toDto(order);
    }

    @Transactional
    public OrderDto rejectOrder(AuthContext user, Long id, StaffRejectRequest req) {
        user.requirePerm("ORDER_CONFIRM");
        OrderEntity order = orderRepo.findById(id).orElseThrow(ApiException::notFound);
        OrderStatus prevStatus = order.getStatus();
        OrderStatusMachine.validateTransition(prevStatus, OrderStatus.REJECTED, order.getServiceType(), order.getPaymentStatus());

        Instant now = clock.instant();
        order.setStatus(OrderStatus.REJECTED);
        order.setReason(req.reason().trim());
        order.setUpdatedAt(now);
        order = orderRepo.save(order);

        recordHistory(order.getId(), prevStatus, OrderStatus.REJECTED, order.getReason(), user.userId(), now);
        releasePickupSlotIfApplicable(order);
        notifyTableUpdated(order, -order.getTotal(), true);
        enqueueOrderStatusChanged(order, prevStatus);
        return mapper.toDto(order);
    }

    @Transactional
    public OrderDto staffCancelOrder(AuthContext user, Long id, StaffCancelRequest req) {
        user.requirePerm("ORDER_CONFIRM");
        OrderEntity order = orderRepo.findById(id).orElseThrow(ApiException::notFound);
        OrderStatus prevStatus = order.getStatus();
        OrderStatusMachine.validateTransition(prevStatus, OrderStatus.CANCELLED, order.getServiceType(), order.getPaymentStatus());

        PaymentStatus prevPayment = order.getPaymentStatus();
        if (prevPayment == PaymentStatus.PAID) {
            if (!user.hasPerm("REFUND_EXECUTE")) {
                if (req.approvalCode() == null || req.approvalCode().isBlank()) {
                    throw new ApiException(ErrorCode.APPROVAL_REQUIRED, "Cần mã xác nhận quản lý để huỷ đơn đã thanh toán");
                }
                userClient.consumeApproval(new UserClient.ConsumeApprovalRequest(
                        req.approvalCode().trim(), "CANCEL_PAID_ORDER", order.getId()));
            }
            if (appTier < 2) {
                order.setPaymentStatus(PaymentStatus.REFUNDED);
                order.setRefundedTotal(order.getTotal());
            }
        }

        Instant now = clock.instant();
        order.setStatus(OrderStatus.CANCELLED);
        order.setReason(req.reason().trim());
        order.setUpdatedAt(now);
        order = orderRepo.save(order);

        recordHistory(order.getId(), prevStatus, OrderStatus.CANCELLED, order.getReason(), user.userId(), now);
        releasePickupSlotIfApplicable(order);
        long delta = prevPayment == PaymentStatus.UNPAID ? -order.getTotal() : 0L;
        notifyTableUpdated(order, delta, true);
        enqueueOrderStatusChanged(order, prevStatus);
        if (prevPayment == PaymentStatus.PAID && appTier >= 2) {
            enqueueOrderCancelPaidAudit(user, order, prevStatus, prevPayment, order.getReason());
        }
        return mapper.toDto(order);
    }

    @Transactional
    public OrderDto updateHandoverStatus(AuthContext user, Long id, StaffStatusRequest req) {
        user.requirePerm("ORDER_HANDOVER");
        if (req.to() != OrderStatus.DELIVERING && req.to() != OrderStatus.COMPLETED) {
            throw OrderStatusMachine.invalidTransition(null, req.to());
        }
        OrderEntity order = orderRepo.findById(id).orElseThrow(ApiException::notFound);
        OrderStatus prevStatus = order.getStatus();
        OrderStatusMachine.validateTransition(prevStatus, req.to(), order.getServiceType(), order.getPaymentStatus());

        Instant now = clock.instant();
        order.setStatus(req.to());
        if (req.to() == OrderStatus.COMPLETED) {
            order.setCompletedAt(now);
        }
        order.setUpdatedAt(now);
        order = orderRepo.save(order);

        recordHistory(order.getId(), prevStatus, req.to(), null, user.userId(), now);
        if (req.to() == OrderStatus.COMPLETED) {
            notifyTableUpdated(order, 0L, true);
        }
        enqueueOrderStatusChanged(order, prevStatus);
        return mapper.toDto(order);
    }

    public List<CupLabelDto> getCupLabels(AuthContext user, Long id) {
        user.requireAuthenticated();
        if (!user.hasPerm("ORDER_POS_CREATE") && !user.hasPerm("ORDER_KDS")) {
            throw ApiException.forbidden("Thiếu quyền in tem ly");
        }
        OrderEntity order = orderRepo.findById(id).orElseThrow(ApiException::notFound);
        return mapper.toCupLabels(order);
    }

    // ==================== INTERNAL (B5.11) ====================

    public OrderDto getInternalOrder(Long id) {
        OrderEntity order = orderRepo.findById(id).orElseThrow(ApiException::notFound);
        return mapper.toDto(order);
    }

    public KdsTicketDto getInternalKdsTicket(Long id) {
        OrderEntity order = orderRepo.findById(id).orElseThrow(ApiException::notFound);
        return mapper.toKdsTicket(order);
    }

    public List<SessionOrderSummary> getOrdersBySession(String sessionId) {
        return orderRepo.findBySessionId(sessionId).stream()
                .map(o -> new SessionOrderSummary(o.getId(), o.getStatus(), o.getPaymentStatus(), o.getTotal()))
                .toList();
    }

    @Transactional
    public void moveSession(MoveSessionRequest req) {
        List<OrderEntity> orders = orderRepo.findBySessionId(req.sessionId());
        Instant now = clock.instant();
        for (OrderEntity o : orders) {
            o.setTableId(req.toTableId());
            o.setTableName(req.toTableName());
            o.setUpdatedAt(now);
        }
        orderRepo.saveAll(orders);
    }

    @Transactional
    public void reassignTable(ReassignTableRequest req) {
        List<OrderEntity> openOrders = orderRepo.findByTableIdAndStatusNotIn(req.fromTableId(), TERMINAL_STATUSES);
        Instant now = clock.instant();
        for (OrderEntity o : openOrders) {
            o.setTableId(req.toTableId());
            o.setTableName(req.toTableName());
            o.setUpdatedAt(now);
        }
        orderRepo.saveAll(openOrders);
    }

    public List<TableOrderSummary> getTableSummaries(List<Long> tableIds) {
        if (tableIds == null || tableIds.isEmpty()) {
            return List.of();
        }
        List<OrderEntity> openOrders = orderRepo.findByTableIdInAndStatusNotIn(tableIds, TERMINAL_STATUSES);
        Map<Long, List<OrderEntity>> byTable = new HashMap<>();
        for (OrderEntity o : openOrders) {
            if (o.getTableId() != null) {
                byTable.computeIfAbsent(o.getTableId(), k -> new ArrayList<>()).add(o);
            }
        }
        List<TableOrderSummary> result = new ArrayList<>(tableIds.size());
        for (Long tableId : tableIds) {
            List<OrderEntity> list = byTable.getOrDefault(tableId, List.of());
            List<Long> openIds = list.stream().map(OrderEntity::getId).toList();
            int unpaidCount = 0;
            long amountDue = 0L;
            for (OrderEntity o : list) {
                if (o.getPaymentStatus() == PaymentStatus.UNPAID) {
                    unpaidCount++;
                    amountDue += o.getTotal();
                }
            }
            result.add(new TableOrderSummary(tableId, openIds, list.size(), unpaidCount, amountDue));
        }
        return result;
    }

    public List<PickupSlotLoad> getPickupLoad(long branchId, LocalDate date) {
        ZonedDateTime dayStart = date.atStartOfDay(TimeUtil.VN_ZONE);
        ZonedDateTime dayEnd = dayStart.plusDays(1);
        List<OrderEntity> orders = orderRepo.findByBranchIdAndChannelAndPickupAtGreaterThanEqualAndPickupAtLessThanAndStatusNotIn(
                branchId,
                OrderChannel.PICKUP,
                dayStart.toInstant(),
                dayEnd.toInstant(),
                CANCELLED_OR_REJECTED
        );
        Map<Instant, Integer> counts = new TreeMap<>();
        for (OrderEntity o : orders) {
            if (o.getPickupAt() != null) {
                counts.merge(o.getPickupAt(), 1, Integer::sum);
            }
        }
        return counts.entrySet().stream()
                .map(e -> new PickupSlotLoad(TimeUtil.toVn(e.getKey()), e.getValue(), e.getValue()))
                .toList();
    }

    @Transactional
    public void updatePaymentStatus(Long id, UpdatePaymentStatusRequest req) {
        OrderEntity order = orderRepo.findById(id).orElseThrow(ApiException::notFound);
        if (req.version() != null && req.version() <= order.getPaymentVersion()) {
            log.debug("Ignoring stale payment-status update for order {}: version={} <= current={}",
                    id, req.version(), order.getPaymentVersion());
            return;
        }
        PaymentStatus prev = order.getPaymentStatus();
        order.setPaymentStatus(req.paymentStatus());
        if (req.paymentMethod() != null) {
            order.setPaymentMethod(req.paymentMethod());
        }
        if (req.refundedTotal() != null) {
            order.setRefundedTotal(req.refundedTotal());
        }
        if (req.version() != null) {
            order.setPaymentVersion(req.version());
        }
        order.setUpdatedAt(clock.instant());
        order = orderRepo.save(order);

        if (prev == PaymentStatus.UNPAID && req.paymentStatus() == PaymentStatus.PAID) {
            notifyTableUpdated(order, -order.getTotal(), OrderStatusMachine.isTerminal(order.getStatus()));
        }
        enqueueOrderStatusChanged(order, order.getStatus());
    }

    @Transactional
    public void applyPaymentCompleted(EventPayloads.PaymentCompletedPayload payload) {
        OrderEntity order = orderRepo.findById(payload.orderId()).orElse(null);
        if (order == null) {
            log.warn("Received PAYMENT_COMPLETED for unknown orderId={}", payload.orderId());
            return;
        }
        if (payload.version() <= order.getPaymentVersion()) {
            log.debug("Ignoring stale PAYMENT_COMPLETED for order {}: version={} <= current={}",
                    order.getId(), payload.version(), order.getPaymentVersion());
            return;
        }
        PaymentStatus prev = order.getPaymentStatus();
        order.setPaymentStatus(PaymentStatus.PAID);
        if (payload.method() != null && !payload.method().isBlank()) {
            try {
                order.setPaymentMethod(PaymentMethod.valueOf(payload.method()));
            } catch (IllegalArgumentException ignored) {
            }
        }
        order.setPaymentVersion(payload.version());
        order.setUpdatedAt(clock.instant());
        order = orderRepo.save(order);

        if (prev == PaymentStatus.UNPAID) {
            notifyTableUpdated(order, -order.getTotal(), OrderStatusMachine.isTerminal(order.getStatus()));
        }
        enqueueOrderStatusChanged(order, order.getStatus());
    }

    @Transactional
    public void applyRefundProcessed(EventPayloads.RefundEventPayload payload) {
        OrderEntity order = orderRepo.findById(payload.orderId()).orElse(null);
        if (order == null) {
            log.warn("Received REFUND_PROCESSED for unknown orderId={}", payload.orderId());
            return;
        }
        OrderStatus prevStatus = order.getStatus();
        long added = Math.max(0L, payload.amount());
        long newRefundedTotal = order.getTotal() > 0
                ? Math.min(order.getTotal(), order.getRefundedTotal() + added)
                : order.getRefundedTotal() + added;
        order.setRefundedTotal(newRefundedTotal);

        boolean isFull = payload.full() || (order.getTotal() > 0 && newRefundedTotal >= order.getTotal());
        if (isFull) {
            order.setPaymentStatus(PaymentStatus.REFUNDED);
        } else if (newRefundedTotal > 0) {
            order.setPaymentStatus(PaymentStatus.PARTIALLY_REFUNDED);
        }

        Instant now = clock.instant();
        boolean transitionedToCancelled = false;
        if (payload.full() && order.getStatus() != OrderStatus.COMPLETED && order.getStatus() != OrderStatus.CANCELLED) {
            order.setStatus(OrderStatus.CANCELLED);
            if (order.getReason() == null || order.getReason().isBlank()) {
                order.setReason("Hoàn tiền toàn phần");
            }
            transitionedToCancelled = true;
        }
        order.setUpdatedAt(now);
        order = orderRepo.save(order);

        if (transitionedToCancelled) {
            recordHistory(order.getId(), prevStatus, OrderStatus.CANCELLED, order.getReason(), null, now);
            releasePickupSlotIfApplicable(order);
            notifyTableUpdated(order, 0L, true);
        }
        enqueueOrderStatusChanged(order, prevStatus);
    }

    // ==================== TIMEOUT SCHEDULER SUPPORT ====================

    @Transactional
    public int cancelTimedOutOrders(int acceptTimeoutMinutes) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(Duration.ofMinutes(acceptTimeoutMinutes));
        List<OrderEntity> expired = orderRepo.findByStatusAndCreatedAtBefore(OrderStatus.PENDING, cutoff);
        int count = 0;
        for (OrderEntity order : expired) {
            OrderStatus prevStatus = order.getStatus();
            order.setStatus(OrderStatus.CANCELLED);
            order.setReason("TIMEOUT");
            order.setUpdatedAt(now);
            orderRepo.save(order);

            recordHistory(order.getId(), prevStatus, OrderStatus.CANCELLED, "TIMEOUT", null, now);
            releasePickupSlotIfApplicable(order);
            notifyTableUpdated(order, -order.getTotal(), true);
            enqueueOrderStatusChanged(order, prevStatus);
            count++;
        }
        return count;
    }

    // ==================== HISTORY & OUTBOX HELPERS ====================

    public void recordHistory(Long orderId, OrderStatus from, OrderStatus to,
                              String reason, Long actorId, Instant at) {
        historyRepo.save(new OrderStatusHistoryEntity(
                orderId,
                from != null ? from.name() : null,
                to.name(),
                reason,
                actorId,
                at
        ));
    }

    public void enqueueOrderCreated(OrderEntity order, OrderDto dto) {
        eventPublisher.enqueueOrderEvent(String.valueOf(order.getId()), EventPayloads.ORDER_CREATED, dto);
    }

    public void enqueueOrderStatusChanged(OrderEntity order, OrderStatus fromStatus) {
        EventPayloads.OrderStatusChangedPayload payload = new EventPayloads.OrderStatusChangedPayload(
                order.getId(),
                order.getCode(),
                fromStatus != null ? fromStatus.name() : null,
                order.getStatus().name(),
                order.getPaymentStatus().name(),
                order.getCustomerId(),
                order.getSessionId(),
                order.getTableId(),
                order.getEtaMinutes(),
                order.getReason(),
                TimeUtil.toVn(order.getUpdatedAt())
        );
        eventPublisher.enqueueOrderEvent(String.valueOf(order.getId()), EventPayloads.ORDER_STATUS_CHANGED, payload);
    }

    public void enqueueOrderItemStatusChanged(OrderEntity order, OrderItemEntity item) {
        EventPayloads.OrderItemStatusChangedPayload payload = new EventPayloads.OrderItemStatusChangedPayload(
                order.getId(),
                item.getId(),
                item.getPrepStatus().name(),
                TimeUtil.nowVn(clock)
        );
        eventPublisher.enqueueOrderEvent(String.valueOf(order.getId()), EventPayloads.ORDER_ITEM_STATUS_CHANGED, payload);
    }

    // ==================== INTERNAL HELPERS ====================

    private ProductClient.ResolveResponse resolveLines(List<CartDtos.CartLineInput> inputs) {
        List<ProductClient.ResolveItem> reqItems = new ArrayList<>(inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            CartDtos.CartLineInput in = inputs.get(i);
            reqItems.add(new ProductClient.ResolveItem(i, in.productId(), in.selections()));
        }
        return productClient.resolve(new ProductClient.ResolveRequest(reqItems));
    }

    private List<ProductClient.ResolvedLine> resolveLinesStrict(List<CartDtos.CartLineInput> inputs) {
        ProductClient.ResolveResponse res = resolveLines(inputs);
        if (res != null && res.problems() != null && !res.problems().isEmpty()) {
            throw CartService.mapResolveProblem(res.problems().get(0));
        }
        Map<Integer, ProductClient.ResolvedLine> byRef = indexLines(res);
        List<ProductClient.ResolvedLine> ordered = new ArrayList<>(inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            ProductClient.ResolvedLine rl = byRef.get(i);
            if (rl == null) {
                throw new ApiException(ErrorCode.PRODUCT_UNAVAILABLE, "Sản phẩm không khả dụng");
            }
            ordered.add(rl);
        }
        return ordered;
    }

    private Map<Integer, ProductClient.ResolvedLine> indexLines(ProductClient.ResolveResponse res) {
        Map<Integer, ProductClient.ResolvedLine> map = new HashMap<>();
        if (res != null && res.lines() != null) {
            for (ProductClient.ResolvedLine l : res.lines()) {
                map.put(l.ref(), l);
            }
        }
        return map;
    }

    private long appendResolvedItems(OrderEntity order,
                                     List<CartDtos.CartLineInput> inputs,
                                     List<ProductClient.ResolvedLine> resolvedLines) {
        long subtotal = 0L;
        for (int i = 0; i < inputs.size(); i++) {
            CartDtos.CartLineInput in = inputs.get(i);
            ProductClient.ResolvedLine rl = resolvedLines.get(i);
            long lineTotal = rl.unitPrice() * in.quantity();

            OrderItemEntity item = new OrderItemEntity();
            item.setProductId(rl.productId());
            item.setProductName(rl.productName());
            item.setQuantity(in.quantity());
            item.setUnitPrice(rl.unitPrice());
            item.setLineTotal(lineTotal);
            item.setChosenJson(mapper.writeJson(rl.chosen() != null ? rl.chosen() : List.of()));
            item.setNote(in.note());
            item.setPrepStatus(PrepStatus.QUEUED);
            order.addItem(item);
            subtotal += lineTotal;
        }
        return subtotal;
    }

    private void releasePickupSlotIfApplicable(OrderEntity order) {
        if (order.getChannel() == OrderChannel.PICKUP && order.getPickupAt() != null) {
            pickupSlotService.release(order.getBranchId(), order.getPickupAt());
        }
    }

    private boolean isOwner(AuthContext user, OrderEntity order) {
        if (user.isGuest()) {
            return user.sessionId() != null && user.sessionId().equals(order.getSessionId());
        }
        return user.userId() != null && user.userId().equals(order.getCustomerId());
    }

    private boolean canViewOrder(AuthContext user, OrderEntity order) {
        return user.hasPerm("ORDER_VIEW_ALL") || isOwner(user, order);
    }

    private void recalcTotals(OrderEntity order) {
        long subtotal = order.getItems().stream().mapToLong(OrderItemEntity::getLineTotal).sum();
        order.setSubtotal(subtotal);
        long total = Math.max(0L, subtotal - order.getVoucherDiscount() - order.getPointsDiscount() + order.getDeliveryFee());
        order.setTotal(total);
    }

    private String validatePickupSlot(StoreClient.BranchOrderContext branch, OffsetDateTime slotStart) {
        if (slotStart == null || branch.pickup() == null) return ErrorCode.SLOT_INVALID.name();
        ZonedDateTime nowVn = clock.instant().atZone(TimeUtil.VN_ZONE);
        ZonedDateTime slotVn = slotStart.atZoneSameInstant(TimeUtil.VN_ZONE);
        if (!slotVn.toLocalDate().equals(nowVn.toLocalDate())) {
            return ErrorCode.SLOT_INVALID.name();
        }
        int weekday = nowVn.getDayOfWeek().getValue();
        StoreClient.OpeningHours todayHours = branch.openingHours() == null ? null :
                branch.openingHours().stream().filter(h -> h.weekday() == weekday).findFirst().orElse(null);
        if (todayHours == null || todayHours.closed()) {
            return ErrorCode.STORE_CLOSED.name();
        }
        LocalTime openTime = LocalTime.parse(todayHours.open(), DateTimeFormatter.ofPattern("HH:mm"));
        LocalTime closeTime = LocalTime.parse(todayHours.close(), DateTimeFormatter.ofPattern("HH:mm"));
        ZonedDateTime openDt = ZonedDateTime.of(nowVn.toLocalDate(), openTime, TimeUtil.VN_ZONE);
        ZonedDateTime closeDt = ZonedDateTime.of(nowVn.toLocalDate(), closeTime, TimeUtil.VN_ZONE);

        int slotMinutes = branch.pickup().slotMinutes();
        int leadMinutes = branch.pickup().leadMinutes();

        if (slotVn.isBefore(nowVn.plusMinutes(leadMinutes))) return ErrorCode.SLOT_INVALID.name();
        if (slotVn.isBefore(openDt)) return ErrorCode.SLOT_INVALID.name();
        if (slotVn.plusMinutes(slotMinutes).isAfter(closeDt)) return ErrorCode.SLOT_INVALID.name();

        long diffMinutes = Duration.between(openDt, slotVn).toMinutes();
        if (diffMinutes % slotMinutes != 0 || slotVn.getSecond() != 0) return ErrorCode.SLOT_INVALID.name();

        int current = pickupSlotService.getCurrentCount(branch.branchId(), slotStart);
        if (current >= branch.pickup().maxOrdersPerSlot()) {
            return ErrorCode.SLOT_FULL.name();
        }
        return null;
    }

    private void notifyTableUpdated(OrderEntity order, long amountDueDelta, boolean closed) {
        if (order.getTableId() == null) return;
        try {
            storeClient.orderUpdated(order.getTableId(),
                    new StoreClient.OrderUpdatedRequest(order.getId(), amountDueDelta, closed));
        } catch (Exception e) {
            log.warn("Failed to notify store-service order-updated for order {}: {}", order.getId(), e.getMessage());
        }
    }

    private void enqueueOrderCancelPaidAudit(AuthContext user,
                                             OrderEntity order,
                                             OrderStatus prevStatus,
                                             PaymentStatus prevPayment,
                                             String reason) {
        String actorName = "Nhân viên #" + (user.userId() != null ? user.userId() : 0L);
        if (user.userId() != null) {
            try {
                UserClient.UserInfo staff = userClient.getUser(user.userId());
                if (staff != null && staff.fullName() != null && !staff.fullName().isBlank()) {
                    actorName = staff.fullName();
                }
            } catch (Exception ignored) {
            }
        }
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("status", prevStatus != null ? prevStatus.name() : null);
        before.put("paymentStatus", prevPayment != null ? prevPayment.name() : null);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", order.getStatus().name());
        after.put("paymentStatus", order.getPaymentStatus().name());
        String traceId = MDC.get("traceId");
        EventPayloads.AuditEventPayload audit = new EventPayloads.AuditEventPayload(
                user.userId() != null ? user.userId() : 0L,
                actorName,
                user.role() != null ? user.role() : "STAFF",
                "ORDER_CANCEL_PAID",
                "ORDER",
                String.valueOf(order.getId()),
                before,
                after,
                reason,
                traceId == null ? "" : traceId,
                TimeUtil.nowVn(clock)
        );
        eventPublisher.enqueue(Topics.AUDIT_EVENTS, String.valueOf(order.getId()), EventPayloads.AUDIT_RECORDED, audit);
    }

    private ErrorCode mapDeliveryQuoteError(StoreClient.DeliveryQuote dq) {
        String reason = dq.reason();
        if ("OUT_OF_RANGE".equals(reason) || "OUT_OF_DELIVERY_RANGE".equals(reason)) {
            return ErrorCode.OUT_OF_DELIVERY_RANGE;
        }
        if ("CLOSED".equals(reason)) {
            return ErrorCode.STORE_CLOSED;
        }
        if ("DELIVERY_DISABLED".equals(reason)) {
            return ErrorCode.DELIVERY_DISABLED;
        }
        return dq.inRange() ? ErrorCode.DELIVERY_DISABLED : ErrorCode.OUT_OF_DELIVERY_RANGE;
    }

    private String deliveryErrorMessage(ErrorCode code) {
        return switch (code) {
            case OUT_OF_DELIVERY_RANGE -> "Địa chỉ nằm ngoài phạm vi giao hàng";
            case STORE_CLOSED -> "Quán hiện đang đóng cửa";
            default -> "Cửa hàng tạm tắt giao hàng";
        };
    }
}
