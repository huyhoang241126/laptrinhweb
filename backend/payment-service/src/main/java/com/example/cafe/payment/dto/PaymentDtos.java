package com.example.cafe.payment.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;
import java.util.List;

public final class PaymentDtos {
    private PaymentDtos() {}

    public enum PaymentMethod { CASH, VIETQR, E_WALLET }
    public enum PaymentState { PENDING, SUCCEEDED, FAILED, CANCELLED }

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
}
