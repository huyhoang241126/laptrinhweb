package com.cafe.common;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.error.ErrorResponse;
import com.cafe.common.error.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Kiểm thử GlobalExceptionHandler ánh xạ đúng HTTP status và ErrorCode theo H4 / B11.2.
 */
class GlobalExceptionHandlerTest {

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-21T03:00:00Z"), ZoneOffset.UTC);
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler(fixedClock);

    private MockHttpServletRequest req(String uri) {
        MockHttpServletRequest r = new MockHttpServletRequest("POST", uri);
        r.addHeader("X-Correlation-Id", "trace-test-01");
        return r;
    }

    @Test
    void mapsFrameworkExceptionsToExactH4Codes() {
        ResponseEntity<ErrorResponse> optimistic = handler.handleOptimistic(
                new OptimisticLockingFailureException("stale"), req("/api/orders/1"));
        assertThat(optimistic.getStatusCode().value()).isEqualTo(409);
        assertThat(optimistic.getBody().code()).isEqualTo(ErrorCode.CONFLICT.name());

        ResponseEntity<ErrorResponse> integrity = handler.handleIntegrity(
                new DataIntegrityViolationException("dup"), req("/api/products"));
        assertThat(integrity.getStatusCode().value()).isEqualTo(409);
        assertThat(integrity.getBody().code()).isEqualTo(ErrorCode.CONFLICT.name());

        ResponseEntity<ErrorResponse> maxUpload = handler.handleMaxUpload(
                new MaxUploadSizeExceededException(2_097_152L), req("/api/products/1/image"));
        assertThat(maxUpload.getStatusCode().value()).isEqualTo(413);
        assertThat(maxUpload.getBody().code()).isEqualTo(ErrorCode.FILE_TOO_LARGE.name());

        ResponseEntity<ErrorResponse> mediaType = handler.handleMediaType(
                new HttpMediaTypeNotSupportedException(MediaType.TEXT_PLAIN, List.of(MediaType.APPLICATION_JSON)),
                req("/api/orders"));
        assertThat(mediaType.getStatusCode().value()).isEqualTo(415);
        assertThat(mediaType.getBody().code()).isEqualTo(ErrorCode.UNSUPPORTED_MEDIA_TYPE.name());

        ResponseEntity<ErrorResponse> badParam = handler.handleBadRequest(
                new MissingServletRequestParameterException("phone", "String"), req("/api/staff/customers/lookup"));
        assertThat(badParam.getStatusCode().value()).isEqualTo(400);
        assertThat(badParam.getBody().code()).isEqualTo(ErrorCode.VALIDATION_FAILED.name());

        ResponseEntity<ErrorResponse> unknown = handler.handleUnknown(
                new RuntimeException("boom"), req("/api/orders"));
        assertThat(unknown.getStatusCode().value()).isEqualTo(500);
        assertThat(unknown.getBody().code()).isEqualTo(ErrorCode.INTERNAL_ERROR.name());
        assertThat(unknown.getBody().traceId()).isEqualTo("trace-test-01");
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class, names = {
            "ACCOUNT_DISABLED",
            "APPROVAL_REQUIRED",
            "EMAIL_TAKEN",
            "PHONE_TAKEN",
            "IDEMPOTENCY_KEY_REUSED",
            "CART_EMPTY",
            "STORE_CLOSED",
            "SLOT_INVALID",
            "SLOT_FULL",
            "DELIVERY_DISABLED",
            "ITEM_NOT_VOIDABLE",
            "PAYMENT_AMOUNT_MISMATCH"
    })
    void mapsTier1DomainApiExceptionsWithDefaultStatus(ErrorCode code) {
        ApiException ex = new ApiException(code, "Test error for " + code.name());
        ResponseEntity<ErrorResponse> res = handler.handleApi(ex, req("/api/test/" + code.name()));

        assertThat(res.getStatusCode().value()).isEqualTo(code.defaultStatus());
        assertThat(res.getBody()).isNotNull();
        assertThat(res.getBody().code()).isEqualTo(code.name());
        assertThat(res.getBody().status()).isEqualTo(code.defaultStatus());
        assertThat(res.getBody().fieldErrors()).isEmpty();
    }
}

