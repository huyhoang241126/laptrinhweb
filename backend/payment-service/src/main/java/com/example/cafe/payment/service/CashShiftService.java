package com.example.cafe.payment.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.cafe.events.EventPayloads;
import com.cafe.events.Topics;
import com.example.cafe.payment.client.UserClient;
import com.example.cafe.payment.dto.PaymentDtos.*;
import com.example.cafe.payment.entity.CashShiftEntity;
import com.example.cafe.payment.entity.PaymentEntity;
import com.example.cafe.payment.repository.CashShiftRepository;
import com.example.cafe.payment.repository.PaymentRepository;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class CashShiftService {
    private final CashShiftRepository shiftRepo;
    private final PaymentRepository paymentRepo;
    private final UserClient userClient;
    private final OutboxRelay outboxRelay;
    private final Clock clock;
    private final int appTier;

    public CashShiftService(CashShiftRepository shiftRepo,
                            PaymentRepository paymentRepo,
                            UserClient userClient,
                            OutboxRelay outboxRelay,
                            Clock clock,
                            @Value("${app.tier:1}") int appTier) {
        this.shiftRepo = shiftRepo;
        this.paymentRepo = paymentRepo;
        this.userClient = userClient;
        this.outboxRelay = outboxRelay;
        this.clock = clock;
        this.appTier = appTier;
    }

    @Transactional
    public CashShiftDto openShift(AuthContext user, OpenShiftRequest req) {
        requireTier2();
        user.requirePerm("SHIFT_OPERATE");
        if (req.openingFloat() == null || req.openingFloat() < 0) {
            throw ApiException.validation("Tiền đầu ca không hợp lệ");
        }
        if (shiftRepo.existsByCashierIdAndStatus(user.userId(), ShiftStatus.OPEN)) {
            throw new ApiException(ErrorCode.SHIFT_ALREADY_OPEN, "Thu ngân đang có ca mở");
        }

        Instant now = clock.instant();
        String cashierName = resolveUserName(user.userId());

        CashShiftEntity shift = new CashShiftEntity();
        shift.setBranchId(user.branchId());
        shift.setCashierId(user.userId());
        shift.setCashierName(cashierName);
        shift.setStatus(ShiftStatus.OPEN);
        shift.setOpenedAt(now);
        shift.setOpeningFloat(req.openingFloat());
        shift.setCashIn(0L);
        shift.setCashRefunded(0L);
        shift.setExpectedCash(req.openingFloat());
        shift.setOrderCount(0);
        shift = shiftRepo.save(shift);

        EventPayloads.ShiftEventPayload payload = new EventPayloads.ShiftEventPayload(
                shift.getId(),
                shift.getCashierId(),
                shift.getCashierName(),
                ShiftStatus.OPEN.name(),
                null,
                TimeUtil.toVn(now)
        );
        outboxRelay.enqueue(Topics.PAYMENT_EVENTS, String.valueOf(shift.getId()), EventPayloads.SHIFT_OPENED, payload);

        return toDto(shift);
    }

    public CashShiftDto getCurrentShift(AuthContext user) {
        requireTier2();
        user.requirePerm("SHIFT_OPERATE");
        CashShiftEntity shift = shiftRepo.findFirstByCashierIdAndStatusOrderByOpenedAtDesc(user.userId(), ShiftStatus.OPEN)
                .orElseThrow(() -> ApiException.notFound("Chưa có ca tiền mặt đang mở"));
        return toDto(shift);
    }

    @Transactional
    public CashShiftDto closeCurrentShift(AuthContext user, CloseShiftRequest req) {
        requireTier2();
        user.requirePerm("SHIFT_OPERATE");
        if (req.countedCash() == null || req.countedCash() < 0) {
            throw ApiException.validation("Tiền kiểm đếm không hợp lệ");
        }

        CashShiftEntity shift = shiftRepo.findFirstByCashierIdAndStatusOrderByOpenedAtDesc(user.userId(), ShiftStatus.OPEN)
                .orElseThrow(() -> ApiException.notFound("Chưa có ca tiền mặt đang mở"));
        if (shift.getStatus() == ShiftStatus.CLOSED) {
            throw new ApiException(ErrorCode.CONFLICT, "Ca tiền mặt đã đóng, không thể chỉnh sửa");
        }

        CashShiftCalculator.CloseResult calc = CashShiftCalculator.calculateClose(
                shift.getOpeningFloat(),
                shift.getCashIn(),
                shift.getCashRefunded(),
                req.countedCash(),
                req.note()
        );

        Instant now = clock.instant();
        String trimmedNote = req.note() == null || req.note().isBlank() ? null : req.note().trim();

        shift.setStatus(ShiftStatus.CLOSED);
        shift.setClosedAt(now);
        shift.setExpectedCash(calc.expectedCash());
        shift.setCountedCash(req.countedCash());
        shift.setVariance(calc.variance());
        shift.setNote(trimmedNote);
        shift = shiftRepo.save(shift);

        String key = String.valueOf(shift.getId());
        EventPayloads.ShiftEventPayload closedPayload = new EventPayloads.ShiftEventPayload(
                shift.getId(),
                shift.getCashierId(),
                shift.getCashierName(),
                ShiftStatus.CLOSED.name(),
                calc.variance(),
                TimeUtil.toVn(now)
        );
        outboxRelay.enqueue(Topics.PAYMENT_EVENTS, key, EventPayloads.SHIFT_CLOSED, closedPayload);

        if (calc.significantVariance()) {
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("shiftId", shift.getId());
            after.put("expectedCash", calc.expectedCash());
            after.put("countedCash", req.countedCash());
            after.put("variance", calc.variance());
            after.put("note", trimmedNote);

            String traceId = MDC.get("traceId");
            EventPayloads.AuditEventPayload audit = new EventPayloads.AuditEventPayload(
                    user.userId(),
                    shift.getCashierName() != null ? shift.getCashierName() : resolveUserName(user.userId()),
                    user.role() != null ? user.role() : "CASHIER",
                    "SHIFT_VARIANCE",
                    "CASH_SHIFT",
                    key,
                    null,
                    after,
                    trimmedNote,
                    traceId == null ? "" : traceId,
                    TimeUtil.toVn(now)
            );
            outboxRelay.enqueue(Topics.AUDIT_EVENTS, key, EventPayloads.AUDIT_RECORDED, audit);
        }

        return toDto(shift);
    }

    @Transactional
    public void openDrawer(AuthContext user, DrawerOpenRequest req) {
        requireTier2();
        user.requirePerm("CASH_DRAWER_OPEN");
        if (req == null || req.reason() == null || req.reason().isBlank()) {
            throw ApiException.validation("Bắt buộc nhập lý do mở két tiền");
        }

        CashShiftEntity shift = shiftRepo.findFirstByCashierIdAndStatusOrderByOpenedAtDesc(user.userId(), ShiftStatus.OPEN)
                .orElseThrow(() -> new ApiException(ErrorCode.SHIFT_NOT_OPEN, "Chưa mở ca tiền mặt"));

        String actorName = shift.getCashierName() != null ? shift.getCashierName() : resolveUserName(user.userId());
        String key = String.valueOf(shift.getId());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("shiftId", shift.getId());
        after.put("reason", req.reason().trim());

        String traceId = MDC.get("traceId");
        EventPayloads.AuditEventPayload audit = new EventPayloads.AuditEventPayload(
                user.userId(),
                actorName,
                user.role() != null ? user.role() : "CASHIER",
                "CASH_DRAWER_OPEN",
                "CASH_SHIFT",
                key,
                null,
                after,
                req.reason().trim(),
                traceId == null ? "" : traceId,
                TimeUtil.nowVn(clock)
        );
        outboxRelay.enqueue(Topics.AUDIT_EVENTS, key, EventPayloads.AUDIT_RECORDED, audit);
    }

    public PageResponse<CashShiftDto> listShifts(AuthContext user, Long cashierId, String from, String to, int page, int size) {
        requireTier2();
        user.requireAuthenticated();
        boolean canViewAll = user.hasPerm("SHIFT_VIEW_ALL");
        if (!canViewAll && !user.hasPerm("SHIFT_OPERATE")) {
            throw ApiException.forbidden("Thiếu quyền xem ca tiền mặt");
        }

        Long effectiveCashierId = canViewAll ? cashierId : user.userId();
        Instant fromInstant = parseRangeStart(from);
        Instant toInstant = parseRangeEnd(to);

        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Page<CashShiftEntity> result = shiftRepo.findFiltered(
                effectiveCashierId, fromInstant, toInstant, PageRequest.of(safePage, safeSize)
        );
        List<CashShiftDto> content = result.getContent().stream().map(this::toDto).toList();
        return PageResponse.of(content, safePage, safeSize, result.getTotalElements());
    }

    public CashShiftDto getShift(AuthContext user, Long id) {
        requireTier2();
        user.requireAuthenticated();
        boolean canViewAll = user.hasPerm("SHIFT_VIEW_ALL");
        if (!canViewAll && !user.hasPerm("SHIFT_OPERATE")) {
            throw ApiException.forbidden("Thiếu quyền xem ca tiền mặt");
        }
        CashShiftEntity shift = shiftRepo.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ca tiền mặt"));
        if (!canViewAll && !shift.getCashierId().equals(user.userId())) {
            throw ApiException.forbidden("Không có quyền xem ca của thu ngân khác");
        }
        return toDto(shift);
    }

    public CashShiftEntity requireOpenShift(Long cashierId) {
        if (cashierId == null) {
            throw new ApiException(ErrorCode.SHIFT_NOT_OPEN, "Chưa mở ca tiền mặt");
        }
        return shiftRepo.findFirstByCashierIdAndStatusOrderByOpenedAtDesc(cashierId, ShiftStatus.OPEN)
                .orElseThrow(() -> new ApiException(ErrorCode.SHIFT_NOT_OPEN, "Chưa mở ca tiền mặt"));
    }

    public Optional<CashShiftEntity> findOpenShift(Long cashierId) {
        if (cashierId == null) {
            return Optional.empty();
        }
        return shiftRepo.findFirstByCashierIdAndStatusOrderByOpenedAtDesc(cashierId, ShiftStatus.OPEN);
    }

    @Transactional
    public void recordCashIn(CashShiftEntity shift, long amount) {
        if (shift.getStatus() != ShiftStatus.OPEN) {
            throw new ApiException(ErrorCode.CONFLICT, "Ca tiền mặt đã đóng, không thể ghi nhận giao dịch");
        }
        shift.setCashIn(shift.getCashIn() + amount);
        shift.setOrderCount(shift.getOrderCount() + 1);
        shift.setExpectedCash(CashShiftCalculator.expectedCash(
                shift.getOpeningFloat(), shift.getCashIn(), shift.getCashRefunded()
        ));
        shiftRepo.save(shift);
    }

    @Transactional
    public Long recordNonCashOrderIfShiftOpen(Long cashierId) {
        Optional<CashShiftEntity> open = findOpenShift(cashierId);
        if (open.isEmpty()) {
            return null;
        }
        CashShiftEntity shift = open.get();
        shift.setOrderCount(shift.getOrderCount() + 1);
        shiftRepo.save(shift);
        return shift.getId();
    }

    @Transactional
    public void recordCashRefundIfShiftOpen(Long cashierId, long amount) {
        if (cashierId == null || amount <= 0) {
            return;
        }
        Optional<CashShiftEntity> open = findOpenShift(cashierId);
        if (open.isEmpty()) {
            return;
        }
        CashShiftEntity shift = open.get();
        shift.setCashRefunded(shift.getCashRefunded() + amount);
        shift.setExpectedCash(CashShiftCalculator.expectedCash(
                shift.getOpeningFloat(), shift.getCashIn(), shift.getCashRefunded()
        ));
        shiftRepo.save(shift);
    }

    private void requireTier2() {
        if (appTier < 2) {
            throw ApiException.featureUnavailable("Tính năng ca tiền mặt chỉ khả dụng từ Tầng 2");
        }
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

    private Instant parseRangeStart(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim()).atStartOfDay(TimeUtil.VN_ZONE).toInstant();
        } catch (Exception ignored) {
        }
        try {
            return OffsetDateTime.parse(raw.trim()).toInstant();
        } catch (Exception ignored) {
        }
        try {
            return Instant.parse(raw.trim());
        } catch (Exception e) {
            throw ApiException.validation("Tham số from không đúng định dạng ngày giờ");
        }
    }

    private Instant parseRangeEnd(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim()).plusDays(1).atStartOfDay(TimeUtil.VN_ZONE).toInstant();
        } catch (Exception ignored) {
        }
        try {
            return OffsetDateTime.parse(raw.trim()).toInstant();
        } catch (Exception ignored) {
        }
        try {
            return Instant.parse(raw.trim());
        } catch (Exception e) {
            throw ApiException.validation("Tham số to không đúng định dạng ngày giờ");
        }
    }

    private CashShiftDto toDto(CashShiftEntity s) {
        Map<PaymentMethod, Long> totalsByMethod = new EnumMap<>(PaymentMethod.class);
        for (PaymentMethod m : PaymentMethod.values()) {
            totalsByMethod.put(m, 0L);
        }
        if (s.getId() != null) {
            List<PaymentEntity> payments = paymentRepo.findByShiftIdAndStatus(s.getId(), PaymentState.SUCCEEDED);
            if (payments != null) {
                for (PaymentEntity p : payments) {
                    totalsByMethod.merge(p.getMethod(), p.getAmount(), Long::sum);
                }
            }
        }
        if (totalsByMethod.get(PaymentMethod.CASH) == 0L && s.getCashIn() > 0L) {
            totalsByMethod.put(PaymentMethod.CASH, s.getCashIn());
        }

        long expected = CashShiftCalculator.expectedCash(s.getOpeningFloat(), s.getCashIn(), s.getCashRefunded());
        return new CashShiftDto(
                s.getId(),
                s.getCashierId(),
                s.getCashierName(),
                s.getStatus(),
                TimeUtil.toVn(s.getOpenedAt()),
                TimeUtil.toVn(s.getClosedAt()),
                s.getOpeningFloat(),
                s.getCashIn(),
                s.getCashRefunded(),
                expected,
                s.getCountedCash(),
                s.getVariance(),
                totalsByMethod,
                s.getOrderCount(),
                s.getNote()
        );
    }
}
