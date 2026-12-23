package com.example.cafe.payment.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public final class PaymentDtos {
    private PaymentDtos() {}

    public enum PaymentMethod { CASH, VIETQR, E_WALLET }
    public enum PaymentState { PENDING, SUCCEEDED, FAILED, CANCELLED }
    public enum ShiftStatus { OPEN, CLOSED }
    public enum RefundStatus { REQUESTED, APPROVED, REJECTED, PROCESSED }

    public record PayRequest(
            @NotNull PaymentMethod method,
            Long billId,
            Long tendered,
            String reference
    ) {}

    public record VietQrConfirmRequest(String reference) {}

    public record EwalletInitRequest(@NotBlank String provider) {}

    public record EwalletSessionDto(
            Long paymentId,
            String provider,
            String checkoutPath,
            OffsetDateTime expiresAt
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EwalletCallbackPayload(
            Long paymentId,
            String result,
            String reference
    ) {}

    public record EwalletMockCompleteRequest(String result) {}

    public record PaymentDto(
            Long id,
            Long orderId,
            Long billId,
            PaymentMethod method,
            long amount,
            Long tendered,
            Long change,
            PaymentState status,
            String reference,
            OffsetDateTime paidAt,
            Long cashierId,
            Long shiftId,
            String invoiceNumber
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record VietQrInfo(
            String bankBin,
            String bankName,
            String accountNo,
            String accountName
    ) {}

    public record VietQrPayload(
            Long orderId,
            long amount,
            String transferContent,
            VietQrInfo bank,
            String qrString
    ) {}

    public record InvoiceLine(
            String name,
            List<String> options,
            int quantity,
            long unitPrice,
            long lineTotal
    ) {}

    public record InvoiceDto(
            String number,
            Long orderId,
            String orderCode,
            OffsetDateTime issuedAt,
            String cashierName,
            String branchName,
            String branchAddress,
            String branchPhone,
            List<InvoiceLine> lines,
            long subtotal,
            long voucherDiscount,
            long pointsDiscount,
            long deliveryFee,
            long total,
            PaymentMethod paymentMethod,
            Long tendered,
            Long change,
            String footer
    ) {}

    public record OpenShiftRequest(@NotNull @Min(0) Long openingFloat) {}

    public record CloseShiftRequest(@NotNull @Min(0) Long countedCash, String note) {}

    public record DrawerOpenRequest(@NotBlank String reason) {}

    public record CashShiftDto(
            Long id,
            Long cashierId,
            String cashierName,
            ShiftStatus status,
            OffsetDateTime openedAt,
            OffsetDateTime closedAt,
            long openingFloat,
            long cashIn,
            long cashRefunded,
            long expectedCash,
            Long countedCash,
            Long variance,
            Map<PaymentMethod, Long> totalsByMethod,
            int orderCount,
            String note
    ) {}

    public record ActorRef(Long id, String name) {}

    public record RefundDto(
            Long id,
            Long orderId,
            String orderCode,
            long amount,
            String reason,
            RefundStatus status,
            PaymentMethod method,
            ActorRef requestedBy,
            ActorRef decidedBy,
            String decisionNote,
            OffsetDateTime createdAt,
            OffsetDateTime decidedAt
    ) {}

    public record RefundCustomerRequest(
            @NotNull Long orderId,
            @NotBlank String reason,
            @NotNull @Positive Long amount
    ) {}

    public record RefundDirectRequest(
            @NotNull Long orderId,
            @NotNull @Positive Long amount,
            @NotBlank String reason,
            String approvalCode
    ) {}

    public record RefundDecisionRequest(String note) {}

    public record BillDto(
            Long id,
            Long orderId,
            String label,
            List<Long> orderItemIds,
            long amount,
            boolean paid
    ) {}

    public record SplitBillGroupInput(
            @NotBlank String label,
            @NotEmpty List<Long> orderItemIds
    ) {}

    public record SplitBillRequest(
            @NotEmpty List<@Valid SplitBillGroupInput> groups
    ) {}
}
