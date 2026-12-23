package com.example.cafe.order.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.example.cafe.order.dto.OrderDtos.OrderChannel;
import com.example.cafe.order.dto.OrderDtos.OrderStatus;
import com.example.cafe.order.dto.OrderDtos.PaymentStatus;
import com.example.cafe.order.dto.OrderDtos.PrepStatus;
import com.example.cafe.order.dto.OrderDtos.ServiceType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * U3: Kiểm thử máy trạng thái đơn hàng theo đủ loại dịch vụ (DINE_IN, TAKE_AWAY, DELIVERY),
 * INVALID_STATUS_TRANSITION, ORDER_NOT_PAID, ORDER_CLOSED.
 */
class OrderStatusMachineTest {

    @Test
    void validOrderTransitionsByServiceType() {
        // DINE_IN
        assertDoesNotThrow(() -> OrderStatusMachine.validateTransition(
                OrderStatus.PENDING, OrderStatus.CONFIRMED, ServiceType.DINE_IN, PaymentStatus.UNPAID));
        assertDoesNotThrow(() -> OrderStatusMachine.validateTransition(
                OrderStatus.PENDING, OrderStatus.REJECTED, ServiceType.DINE_IN, PaymentStatus.UNPAID));
        assertDoesNotThrow(() -> OrderStatusMachine.validateTransition(
                OrderStatus.CONFIRMED, OrderStatus.PREPARING, ServiceType.DINE_IN, PaymentStatus.UNPAID));
        assertDoesNotThrow(() -> OrderStatusMachine.validateTransition(
                OrderStatus.PREPARING, OrderStatus.READY, ServiceType.DINE_IN, PaymentStatus.UNPAID));
        assertDoesNotThrow(() -> OrderStatusMachine.validateTransition(
                OrderStatus.READY, OrderStatus.COMPLETED, ServiceType.DINE_IN, PaymentStatus.PAID));

        // TAKE_AWAY
        assertDoesNotThrow(() -> OrderStatusMachine.validateTransition(
                OrderStatus.PENDING, OrderStatus.CANCELLED, ServiceType.TAKE_AWAY, PaymentStatus.UNPAID));
        assertDoesNotThrow(() -> OrderStatusMachine.validateTransition(
                OrderStatus.READY, OrderStatus.COMPLETED, ServiceType.TAKE_AWAY, PaymentStatus.PAID));
        assertDoesNotThrow(() -> OrderStatusMachine.validateTransition(
                OrderStatus.READY, OrderStatus.CANCELLED, ServiceType.TAKE_AWAY, PaymentStatus.PAID));

        // DELIVERY
        assertDoesNotThrow(() -> OrderStatusMachine.validateTransition(
                OrderStatus.READY, OrderStatus.DELIVERING, ServiceType.DELIVERY, PaymentStatus.PAID));
        assertDoesNotThrow(() -> OrderStatusMachine.validateTransition(
                OrderStatus.DELIVERING, OrderStatus.COMPLETED, ServiceType.DELIVERY, PaymentStatus.PAID));
        assertDoesNotThrow(() -> OrderStatusMachine.validateTransition(
                OrderStatus.DELIVERING, OrderStatus.CANCELLED, ServiceType.DELIVERY, PaymentStatus.PAID));
    }

    @Test
    void completedRequiresPaidOrder() {
        ApiException ex = assertThrows(ApiException.class, () -> OrderStatusMachine.validateTransition(
                OrderStatus.READY, OrderStatus.COMPLETED, ServiceType.DINE_IN, PaymentStatus.UNPAID));
        assertEquals(ErrorCode.ORDER_NOT_PAID, ex.getCode());
        assertEquals(409, ex.getStatus());
    }

    @Test
    void deliveringOnlyAllowedForDeliveryServiceType() {
        for (ServiceType nonDelivery : new ServiceType[]{ServiceType.DINE_IN, ServiceType.TAKE_AWAY}) {
            ApiException ex = assertThrows(ApiException.class, () -> OrderStatusMachine.validateTransition(
                    OrderStatus.READY, OrderStatus.DELIVERING, nonDelivery, PaymentStatus.PAID));
            assertEquals(ErrorCode.INVALID_STATUS_TRANSITION, ex.getCode());
            assertEquals(409, ex.getStatus());
            assertEquals("READY", ex.getDetails().get("from"));
            assertEquals("DELIVERING", ex.getDetails().get("to"));
        }
    }

    @Test
    void skippingStepsThrowsInvalidStatusTransition() {
        ApiException ex1 = assertThrows(ApiException.class, () -> OrderStatusMachine.validateTransition(
                OrderStatus.PENDING, OrderStatus.READY, ServiceType.TAKE_AWAY, PaymentStatus.UNPAID));
        assertEquals(ErrorCode.INVALID_STATUS_TRANSITION, ex1.getCode());

        ApiException ex2 = assertThrows(ApiException.class, () -> OrderStatusMachine.validateTransition(
                OrderStatus.CONFIRMED, OrderStatus.COMPLETED, ServiceType.DINE_IN, PaymentStatus.PAID));
        assertEquals(ErrorCode.INVALID_STATUS_TRANSITION, ex2.getCode());
    }

    @Test
    void terminalStatesCannotTransitionAndRequireNotClosedThrowsOrderClosed() {
        for (OrderStatus terminal : new OrderStatus[]{OrderStatus.COMPLETED, OrderStatus.CANCELLED, OrderStatus.REJECTED}) {
            assertTrue(OrderStatusMachine.isTerminal(terminal));

            ApiException transEx = assertThrows(ApiException.class, () -> OrderStatusMachine.validateTransition(
                    terminal, OrderStatus.CANCELLED, ServiceType.TAKE_AWAY, PaymentStatus.PAID));
            assertEquals(ErrorCode.INVALID_STATUS_TRANSITION, transEx.getCode());
            assertEquals(409, transEx.getStatus());

            ApiException closedEx = assertThrows(ApiException.class, () -> OrderStatusMachine.requireNotClosed(terminal));
            assertEquals(ErrorCode.ORDER_CLOSED, closedEx.getCode());
            assertEquals(409, closedEx.getStatus());
        }

        assertDoesNotThrow(() -> OrderStatusMachine.requireNotClosed(OrderStatus.PENDING));
        assertDoesNotThrow(() -> OrderStatusMachine.requireNotClosed(OrderStatus.PREPARING));
    }

    @Test
    void customerCancelOnlyAllowedFromPending() {
        assertDoesNotThrow(() -> OrderStatusMachine.validateCustomerCancel(OrderStatus.PENDING));
        ApiException ex = assertThrows(ApiException.class,
                () -> OrderStatusMachine.validateCustomerCancel(OrderStatus.CONFIRMED));
        assertEquals(ErrorCode.INVALID_STATUS_TRANSITION, ex.getCode());
        assertEquals(409, ex.getStatus());
    }

    @Test
    void kdsPrepTransitionsAllowForwardAndSingleStepBack() {
        assertDoesNotThrow(() -> OrderStatusMachine.validatePrepTransition(
                OrderStatus.CONFIRMED, PrepStatus.QUEUED, PrepStatus.MAKING));
        assertDoesNotThrow(() -> OrderStatusMachine.validatePrepTransition(
                OrderStatus.PREPARING, PrepStatus.MAKING, PrepStatus.DONE));
        assertDoesNotThrow(() -> OrderStatusMachine.validatePrepTransition(
                OrderStatus.PREPARING, PrepStatus.DONE, PrepStatus.MAKING));
        assertDoesNotThrow(() -> OrderStatusMachine.validatePrepTransition(
                OrderStatus.PREPARING, PrepStatus.MAKING, PrepStatus.QUEUED));

        // Cannot skip QUEUED -> DONE
        ApiException skip = assertThrows(ApiException.class, () -> OrderStatusMachine.validatePrepTransition(
                OrderStatus.CONFIRMED, PrepStatus.QUEUED, PrepStatus.DONE));
        assertEquals(ErrorCode.INVALID_STATUS_TRANSITION, skip.getCode());

        // Cannot modify prep status once READY
        ApiException ready = assertThrows(ApiException.class, () -> OrderStatusMachine.validatePrepTransition(
                OrderStatus.READY, PrepStatus.DONE, PrepStatus.MAKING));
        assertEquals(ErrorCode.INVALID_STATUS_TRANSITION, ready.getCode());

        // Closed order throws ORDER_CLOSED
        ApiException closed = assertThrows(ApiException.class, () -> OrderStatusMachine.validatePrepTransition(
                OrderStatus.COMPLETED, PrepStatus.DONE, PrepStatus.MAKING));
        assertEquals(ErrorCode.ORDER_CLOSED, closed.getCode());

        // Null or same prep status rejected
        assertEquals(ErrorCode.INVALID_STATUS_TRANSITION,
                assertThrows(ApiException.class, () -> OrderStatusMachine.validatePrepTransition(
                        OrderStatus.CONFIRMED, PrepStatus.QUEUED, PrepStatus.QUEUED)).getCode());
        assertEquals(ErrorCode.INVALID_STATUS_TRANSITION,
                assertThrows(ApiException.class, () -> OrderStatusMachine.validatePrepTransition(
                        OrderStatus.CONFIRMED, null, PrepStatus.MAKING)).getCode());
    }

    @Test
    void validateTransitionByChannelAndNullGuard() {
        assertDoesNotThrow(() -> OrderStatusMachine.validateTransition(
                OrderStatus.READY, OrderStatus.DELIVERING, OrderChannel.DELIVERY, PaymentStatus.PAID));
        assertDoesNotThrow(() -> OrderStatusMachine.validateTransition(
                OrderStatus.READY, OrderStatus.COMPLETED, OrderChannel.QR_TABLE, PaymentStatus.PAID));
        assertDoesNotThrow(() -> OrderStatusMachine.validateTransition(
                OrderStatus.READY, OrderStatus.COMPLETED, OrderChannel.PICKUP, PaymentStatus.PAID));
        assertEquals(ErrorCode.INVALID_STATUS_TRANSITION,
                assertThrows(ApiException.class, () -> OrderStatusMachine.validateTransition(
                        null, OrderStatus.CONFIRMED, ServiceType.DINE_IN, PaymentStatus.UNPAID)).getCode());
    }
}
