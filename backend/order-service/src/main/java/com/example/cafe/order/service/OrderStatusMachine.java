package com.example.cafe.order.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.example.cafe.order.dto.OrderDtos.OrderChannel;
import com.example.cafe.order.dto.OrderDtos.OrderStatus;
import com.example.cafe.order.dto.OrderDtos.PaymentStatus;
import com.example.cafe.order.dto.OrderDtos.PrepStatus;
import com.example.cafe.order.dto.OrderDtos.ServiceType;

import java.util.Map;
import java.util.Set;

/**
 * Bảng chuyển trạng thái đơn hàng (H5.1) và trạng thái pha chế KDS (H5.4).
 */
public final class OrderStatusMachine {
    private static final Set<OrderStatus> TERMINAL = Set.of(
            OrderStatus.COMPLETED, OrderStatus.CANCELLED, OrderStatus.REJECTED
    );

    private OrderStatusMachine() {}

    public static boolean isTerminal(OrderStatus status) {
        return status != null && TERMINAL.contains(status);
    }

    public static void requireNotClosed(OrderStatus status) {
        if (isTerminal(status)) {
            throw new ApiException(
                    ErrorCode.ORDER_CLOSED,
                    "Đơn hàng đã đóng (" + status + ")",
                    Map.of("status", status.name())
            );
        }
    }

    /**
     * Kiểm tra chuyển trạng thái đơn hàng theo bảng H5.1 (theo loại dịch vụ).
     */
    public static void validateTransition(OrderStatus from, OrderStatus to, ServiceType serviceType, PaymentStatus paymentStatus) {
        if (from == null || to == null) {
            throw invalidTransition(from, to);
        }
        if (isTerminal(from)) {
            throw invalidTransition(from, to);
        }
        boolean isDelivery = serviceType == ServiceType.DELIVERY;
        boolean allowed = switch (from) {
            case PENDING -> to == OrderStatus.CONFIRMED || to == OrderStatus.REJECTED || to == OrderStatus.CANCELLED;
            case CONFIRMED -> to == OrderStatus.PREPARING || to == OrderStatus.CANCELLED;
            case PREPARING -> to == OrderStatus.READY || to == OrderStatus.CANCELLED;
            case READY -> (to == OrderStatus.DELIVERING && isDelivery)
                    || to == OrderStatus.COMPLETED
                    || to == OrderStatus.CANCELLED;
            case DELIVERING -> (isDelivery && (to == OrderStatus.COMPLETED || to == OrderStatus.CANCELLED));
            case COMPLETED, CANCELLED, REJECTED -> false;
        };
        if (!allowed) {
            throw invalidTransition(from, to);
        }
        if (to == OrderStatus.COMPLETED && paymentStatus != PaymentStatus.PAID) {
            throw new ApiException(ErrorCode.ORDER_NOT_PAID, "Đơn hàng chưa thanh toán, không thể hoàn tất");
        }
    }

    /**
     * Kiểm tra chuyển trạng thái đơn hàng theo bảng H5.1 (theo kênh đặt).
     */
    public static void validateTransition(OrderStatus from, OrderStatus to, OrderChannel channel, PaymentStatus paymentStatus) {
        ServiceType st = channel == OrderChannel.DELIVERY
                ? ServiceType.DELIVERY
                : (channel == OrderChannel.QR_TABLE ? ServiceType.DINE_IN : ServiceType.TAKE_AWAY);
        validateTransition(from, to, st, paymentStatus);
    }

    /**
     * Khách chỉ được tự huỷ khi đơn đang PENDING (H5.1 #5).
     */
    public static void validateCustomerCancel(OrderStatus from) {
        if (from != OrderStatus.PENDING) {
            throw invalidTransition(from, OrderStatus.CANCELLED);
        }
    }

    /**
     * KDS item: QUEUED <-> MAKING <-> DONE (chỉ tiến hoặc lùi 1 bước khi đơn đang CONFIRMED/PREPARING).
     */
    public static void validatePrepTransition(OrderStatus orderStatus, PrepStatus from, PrepStatus to) {
        if (isTerminal(orderStatus)) {
            throw new ApiException(ErrorCode.ORDER_CLOSED, "Đơn hàng đã đóng");
        }
        if (orderStatus != OrderStatus.CONFIRMED && orderStatus != OrderStatus.PREPARING) {
            throw invalidTransition(orderStatus, orderStatus);
        }
        if (from == null || to == null || from == to) {
            throw invalidPrepTransition(from, to);
        }
        boolean allowed = switch (from) {
            case QUEUED -> to == PrepStatus.MAKING;
            case MAKING -> to == PrepStatus.DONE || to == PrepStatus.QUEUED;
            case DONE -> to == PrepStatus.MAKING;
        };
        if (!allowed) {
            throw invalidPrepTransition(from, to);
        }
    }

    public static ApiException invalidTransition(OrderStatus from, OrderStatus to) {
        return new ApiException(
                ErrorCode.INVALID_STATUS_TRANSITION,
                "Không thể chuyển trạng thái từ " + from + " sang " + to,
                Map.of("from", from != null ? from.name() : "null", "to", to != null ? to.name() : "null")
        );
    }

    public static ApiException invalidPrepTransition(PrepStatus from, PrepStatus to) {
        return new ApiException(
                ErrorCode.INVALID_STATUS_TRANSITION,
                "Không thể chuyển trạng thái món từ " + from + " sang " + to,
                Map.of("from", from != null ? from.name() : "null", "to", to != null ? to.name() : "null")
        );
    }
}
