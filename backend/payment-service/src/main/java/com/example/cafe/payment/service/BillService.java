package com.example.cafe.payment.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.web.AuthContext;
import com.example.cafe.payment.client.OrderClient;
import com.example.cafe.payment.dto.PaymentDtos.BillDto;
import com.example.cafe.payment.dto.PaymentDtos.SplitBillGroupInput;
import com.example.cafe.payment.dto.PaymentDtos.SplitBillRequest;
import com.example.cafe.payment.entity.BillEntity;
import com.example.cafe.payment.entity.BillItemEntity;
import com.example.cafe.payment.repository.BillItemRepository;
import com.example.cafe.payment.repository.BillRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.*;

/**
 * Dịch vụ tách bill Tầng 3 (H6.7, B6.5).
 */
@Service
public class BillService {
    private final BillRepository billRepo;
    private final BillItemRepository billItemRepo;
    private final OrderClient orderClient;
    private final Clock clock;
    private final int appTier;

    @Autowired
    public BillService(BillRepository billRepo,
                       BillItemRepository billItemRepo,
                       OrderClient orderClient,
                       Clock clock,
                       @Value("${app.tier:1}") int appTier) {
        this.billRepo = billRepo;
        this.billItemRepo = billItemRepo;
        this.orderClient = orderClient;
        this.clock = clock;
        this.appTier = appTier;
    }

    public List<BillDto> getBills(AuthContext user, Long orderId) {
        requireTier3();
        user.requirePerm("PAYMENT_TAKE");
        orderClient.getOrder(orderId);
        return toBillDtos(billRepo.findByOrderIdOrderByIdAsc(orderId));
    }

    @Transactional
    public List<BillDto> splitOrder(AuthContext user, Long orderId, SplitBillRequest req) {
        requireTier3();
        user.requirePerm("PAYMENT_TAKE");

        if (req == null || req.groups() == null || req.groups().isEmpty()) {
            throw ApiException.validation("Danh sách nhóm tách bill không được rỗng");
        }

        OrderClient.OrderInfo order = orderClient.getOrder(orderId);
        if ("PAID".equals(order.paymentStatus())) {
            throw new ApiException(ErrorCode.ORDER_ALREADY_PAID, "Đơn hàng đã được thanh toán");
        }
        if ("CANCELLED".equals(order.status()) || "REJECTED".equals(order.status())) {
            throw new ApiException(ErrorCode.ORDER_CLOSED, "Đơn hàng đã đóng");
        }

        List<BillEntity> existingBills = billRepo.findByOrderIdOrderByIdAsc(orderId);
        if (!existingBills.isEmpty()) {
            boolean anyPaid = existingBills.stream().anyMatch(BillEntity::isPaid);
            if (anyPaid) {
                throw new ApiException(ErrorCode.CONFLICT, "Không thể tách lại bill khi đã có bill được thanh toán");
            }
            List<Long> existingIds = existingBills.stream().map(BillEntity::getId).toList();
            billItemRepo.deleteByBillIdIn(existingIds);
            billRepo.deleteByOrderId(orderId);
        }

        List<OrderClient.OrderItem> orderItems = order.items() == null ? List.of() : order.items();
        if (orderItems.isEmpty()) {
            throw ApiException.validation("Đơn hàng không có món để tách bill");
        }

        Map<Long, OrderClient.OrderItem> itemById = new LinkedHashMap<>();
        for (OrderClient.OrderItem item : orderItems) {
            itemById.put(item.id(), item);
        }

        Set<Long> seenItemIds = new HashSet<>();
        List<Long> groupSubtotals = new ArrayList<>(req.groups().size());

        for (SplitBillGroupInput group : req.groups()) {
            if (group.label() == null || group.label().isBlank()) {
                throw ApiException.validation("Tên nhóm bill không được để trống");
            }
            if (group.orderItemIds() == null || group.orderItemIds().isEmpty()) {
                throw ApiException.validation("Mỗi nhóm bill phải có ít nhất một món");
            }
            long groupSubtotal = 0L;
            for (Long itemId : group.orderItemIds()) {
                if (itemId == null || !itemById.containsKey(itemId)) {
                    throw ApiException.validation("Món #" + itemId + " không thuộc đơn hàng");
                }
                if (!seenItemIds.add(itemId)) {
                    throw ApiException.validation("Mỗi món chỉ được thuộc đúng một nhóm bill (trùng món #" + itemId + ")");
                }
                groupSubtotal += itemById.get(itemId).lineTotal();
            }
            groupSubtotals.add(groupSubtotal);
        }

        if (seenItemIds.size() != itemById.size()) {
            throw ApiException.validation("Tất cả các món trong đơn phải được phân vào đúng một nhóm bill");
        }

        List<Long> amounts = BillSplitter.split(
                groupSubtotals,
                order.voucherDiscount(),
                order.pointsDiscount(),
                order.deliveryFee(),
                order.total()
        );

        Instant now = clock.instant();
        List<BillDto> result = new ArrayList<>(req.groups().size());

        for (int i = 0; i < req.groups().size(); i++) {
            SplitBillGroupInput group = req.groups().get(i);
            BillEntity bill = new BillEntity();
            bill.setOrderId(orderId);
            bill.setLabel(group.label().trim());
            bill.setAmount(amounts.get(i));
            bill.setPaid(false);
            bill.setCreatedAt(now);
            bill = billRepo.save(bill);

            List<Long> savedItemIds = new ArrayList<>(group.orderItemIds().size());
            for (Long orderItemId : group.orderItemIds()) {
                BillItemEntity bi = new BillItemEntity();
                bi.setBillId(bill.getId());
                bi.setOrderItemId(orderItemId);
                billItemRepo.save(bi);
                savedItemIds.add(orderItemId);
            }

            result.add(new BillDto(
                    bill.getId(),
                    bill.getOrderId(),
                    bill.getLabel(),
                    savedItemIds,
                    bill.getAmount(),
                    bill.isPaid()
            ));
        }

        return result;
    }

    private List<BillDto> toBillDtos(List<BillEntity> bills) {
        if (bills.isEmpty()) {
            return List.of();
        }
        List<Long> billIds = bills.stream().map(BillEntity::getId).toList();
        List<BillItemEntity> items = billItemRepo.findByBillIdInOrderByIdAsc(billIds);
        Map<Long, List<Long>> itemIdsByBill = new HashMap<>();
        for (BillItemEntity item : items) {
            itemIdsByBill.computeIfAbsent(item.getBillId(), k -> new ArrayList<>()).add(item.getOrderItemId());
        }
        return bills.stream()
                .map(b -> new BillDto(
                        b.getId(),
                        b.getOrderId(),
                        b.getLabel(),
                        itemIdsByBill.getOrDefault(b.getId(), List.of()),
                        b.getAmount(),
                        b.isPaid()
                ))
                .toList();
    }

    private void requireTier3() {
        if (appTier < 3) {
            throw ApiException.featureUnavailable("Tính năng tách bill chỉ khả dụng từ Tầng 3 (APP_TIER >= 3)");
        }
    }
}
