package com.example.cafe.report.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.PageResponse;
import com.example.cafe.report.dto.ReportDtos.AuditLogDto;
import com.example.cafe.report.entity.AuditLogEntity;
import com.example.cafe.report.repository.AuditLogRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class AuditLogService {

    private final AuditLogRepository auditLogRepo;
    private final ObjectMapper objectMapper;
    private final int appTier;

    public AuditLogService(AuditLogRepository auditLogRepo,
                           ObjectMapper objectMapper,
                           @Value("${app.tier:1}") int appTier) {
        this.auditLogRepo = auditLogRepo;
        this.objectMapper = objectMapper;
        this.appTier = appTier;
    }

    public PageResponse<AuditLogDto> search(String action,
                                            Long actorId,
                                            String entityType,
                                            Instant from,
                                            Instant to,
                                            int page,
                                            int size) {
        requireTier2();
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));

        Specification<AuditLogEntity> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (action != null && !action.isBlank()) {
                predicates.add(cb.equal(root.get("action"), action.trim()));
            }
            if (actorId != null) {
                predicates.add(cb.equal(root.get("actorId"), actorId));
            }
            if (entityType != null && !entityType.isBlank()) {
                predicates.add(cb.equal(root.get("entityType"), entityType.trim()));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("at"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("at"), to));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        PageRequest pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Order.desc("at"), Sort.Order.desc("id")));
        Page<AuditLogEntity> result = auditLogRepo.findAll(spec, pageable);
        List<AuditLogDto> content = result.getContent().stream().map(this::toDto).toList();
        return PageResponse.of(content, safePage, safeSize, result.getTotalElements());
    }

    public AuditLogDto getById(Long id) {
        requireTier2();
        AuditLogEntity entity = auditLogRepo.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy bản ghi nhật ký kiểm toán"));
        return toDto(entity);
    }

    private void requireTier2() {
        if (appTier < 2) {
            throw ApiException.featureUnavailable("Nhật ký kiểm toán yêu cầu tầng 2 trở lên");
        }
    }

    private AuditLogDto toDto(AuditLogEntity entity) {
        return new AuditLogDto(
                entity.getId(),
                TimeUtil.toVn(entity.getAt()),
                entity.getActorId(),
                entity.getActorName(),
                entity.getActorRole(),
                entity.getAction(),
                entity.getEntityType(),
                entity.getEntityId(),
                parseJson(entity.getBeforeJson()),
                parseJson(entity.getAfterJson()),
                entity.getReason(),
                entity.getTraceId()
        );
    }

    private JsonNode parseJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(raw);
        } catch (Exception e) {
            return null;
        }
    }
}
