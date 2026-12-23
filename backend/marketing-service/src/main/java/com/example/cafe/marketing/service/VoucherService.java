package com.example.cafe.marketing.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.example.cafe.marketing.dto.MarketingDtos.*;
import com.example.cafe.marketing.entity.LoyaltyAccountEntity;
import com.example.cafe.marketing.entity.VoucherEntity;
import com.example.cafe.marketing.repository.LoyaltyAccountRepository;
import com.example.cafe.marketing.repository.VoucherRedemptionRepository;
import com.example.cafe.marketing.repository.VoucherRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Service
public class VoucherService {
    private final VoucherRepository voucherRepo;
    private final VoucherRedemptionRepository redemptionRepo;
    private final LoyaltyAccountRepository accountRepo;
    private final VoucherValidator validator;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public VoucherService(VoucherRepository voucherRepo,
                          VoucherRedemptionRepository redemptionRepo,
                          LoyaltyAccountRepository accountRepo,
                          VoucherValidator validator,
                          ObjectMapper objectMapper,
                          Clock clock) {
        this.voucherRepo = voucherRepo;
        this.redemptionRepo = redemptionRepo;
        this.accountRepo = accountRepo;
        this.validator = validator;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<VoucherDto> listMine(Long userId) {
        Instant now = clock.instant();
        return voucherRepo.findAvailableForUser(userId, now).stream()
                .filter(v -> v.getUsageLimit() == null || v.getUsedCount() < v.getUsageLimit())
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public VoucherValidationDto validateForUser(Long userId, VoucherValidateRequest req) {
        if (req.code() == null || req.code().isBlank()) {
            return validator.validate(null, new VoucherValidator.ValidationContext(
                    req.subtotal(), req.channel(), userId, MemberTier.MEMBER, 0, clock.instant()));
        }
        VoucherEntity voucher = voucherRepo.findByCodeIgnoreCase(req.code().trim()).orElse(null);
        MemberTier tier = userId == null ? MemberTier.MEMBER : accountRepo.findById(userId)
                .map(LoyaltyAccountEntity::getTier)
                .orElse(MemberTier.MEMBER);
        int userUsed = (voucher != null && userId != null)
                ? redemptionRepo.countActiveByVoucherAndUser(voucher.getId(), userId)
                : 0;
        VoucherValidator.VoucherCandidate candidate = voucher == null ? null : toCandidate(voucher);
        return validator.validate(candidate, new VoucherValidator.ValidationContext(
                req.subtotal(), req.channel(), userId, tier, userUsed, clock.instant()));
    }

    @Transactional(readOnly = true)
    public List<VoucherDto> listAll(Boolean active) {
        return voucherRepo.findAllByOrderByIdDesc().stream()
                .filter(v -> active == null || v.isActive() == active)
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public VoucherDto getById(Long id) {
        return toDto(voucherRepo.findById(id).orElseThrow(ApiException::notFound));
    }

    @Transactional
    public VoucherDto create(VoucherInput input) {
        validateInput(input);
        String code = input.code().trim().toUpperCase(Locale.ROOT);
        if (voucherRepo.existsByCodeIgnoreCase(code)) {
            throw new ApiException(ErrorCode.CONFLICT, "Mã voucher đã tồn tại: " + code);
        }
        Instant now = clock.instant();
        VoucherEntity entity = new VoucherEntity();
        entity.setCode(code);
        applyInput(entity, input);
        entity.setUsedCount(0);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return toDto(voucherRepo.save(entity));
    }

    @Transactional
    public VoucherDto update(Long id, VoucherInput input) {
        validateInput(input);
        VoucherEntity entity = voucherRepo.findById(id).orElseThrow(ApiException::notFound);
        String code = input.code().trim().toUpperCase(Locale.ROOT);
        if (!entity.getCode().equalsIgnoreCase(code) && voucherRepo.existsByCodeIgnoreCase(code)) {
            throw new ApiException(ErrorCode.CONFLICT, "Mã voucher đã tồn tại: " + code);
        }
        entity.setCode(code);
        applyInput(entity, input);
        entity.setUpdatedAt(clock.instant());
        return toDto(voucherRepo.save(entity));
    }

    @Transactional
    public VoucherDto setActive(Long id, boolean active) {
        VoucherEntity entity = voucherRepo.findById(id).orElseThrow(ApiException::notFound);
        entity.setActive(active);
        entity.setUpdatedAt(clock.instant());
        return toDto(voucherRepo.save(entity));
    }

    public VoucherValidator.VoucherCandidate toCandidate(VoucherEntity v) {
        return new VoucherValidator.VoucherCandidate(
                v.getId(),
                v.getCode(),
                v.getName(),
                v.getType(),
                v.getVoucherValue(),
                v.getMaxDiscount(),
                v.getMinOrder(),
                v.getStartAt(),
                v.getEndAt(),
                v.getTimeWindowFrom(),
                v.getTimeWindowTo(),
                parseWeekdays(v.getWeekdaysJson()),
                parseChannels(v.getChannelsJson()),
                v.getMinTier(),
                v.getUsageLimit(),
                v.getPerUserLimit(),
                v.getUsedCount(),
                v.getOwnerUserId(),
                v.isActive()
        );
    }

    public VoucherDto toDto(VoucherEntity v) {
        TimeWindowDto tw = (v.getTimeWindowFrom() != null && v.getTimeWindowTo() != null)
                ? new TimeWindowDto(v.getTimeWindowFrom(), v.getTimeWindowTo())
                : null;
        return new VoucherDto(
                v.getId(),
                v.getCode(),
                v.getName(),
                v.getType(),
                v.getVoucherValue(),
                v.getMaxDiscount(),
                v.getMinOrder(),
                TimeUtil.toVn(v.getStartAt()),
                TimeUtil.toVn(v.getEndAt()),
                tw,
                parseWeekdays(v.getWeekdaysJson()),
                parseChannels(v.getChannelsJson()),
                v.getMinTier(),
                v.getUsageLimit(),
                v.getPerUserLimit(),
                v.getUsedCount(),
                v.getOwnerUserId(),
                v.isActive()
        );
    }

    private void validateInput(VoucherInput input) {
        String type = input.type().trim().toUpperCase(Locale.ROOT);
        if (!"PERCENT".equals(type) && !"FIXED".equals(type)) {
            throw ApiException.validation("Loại voucher phải là PERCENT hoặc FIXED");
        }
        if ("PERCENT".equals(type) && (input.value() <= 0 || input.value() > 100)) {
            throw ApiException.validation("Giá trị phần trăm phải trong khoảng 1..100");
        }
        if (input.endAt().isBefore(input.startAt())) {
            throw ApiException.validation("Thời gian kết thúc phải sau thời gian bắt đầu");
        }
    }

    private void applyInput(VoucherEntity entity, VoucherInput input) {
        entity.setName(input.name().trim());
        entity.setType(input.type().trim().toUpperCase(Locale.ROOT));
        entity.setVoucherValue(input.value());
        entity.setMaxDiscount(input.maxDiscount());
        entity.setMinOrder(input.minOrder());
        entity.setStartAt(input.startAt().toInstant());
        entity.setEndAt(input.endAt().toInstant());
        if (input.timeWindow() != null && input.timeWindow().from() != null && input.timeWindow().to() != null) {
            entity.setTimeWindowFrom(input.timeWindow().from());
            entity.setTimeWindowTo(input.timeWindow().to());
        } else {
            entity.setTimeWindowFrom(null);
            entity.setTimeWindowTo(null);
        }
        entity.setWeekdaysJson(writeJson(input.weekdays()));
        entity.setChannelsJson(writeJson(input.channels()));
        entity.setMinTier(input.minTier());
        entity.setUsageLimit(input.usageLimit());
        entity.setPerUserLimit(input.perUserLimit());
        entity.setOwnerUserId(input.ownerUserId());
        entity.setActive(input.active() == null || input.active());
    }

    private String writeJson(Object obj) {
        if (obj == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw ApiException.validation("Dữ liệu danh sách không hợp lệ");
        }
    }

    private List<Integer> parseWeekdays(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> parseChannels(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return null;
        }
    }
}
