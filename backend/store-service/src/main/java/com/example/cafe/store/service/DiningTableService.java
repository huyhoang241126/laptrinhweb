package com.example.cafe.store.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.web.AuthContext;
import com.example.cafe.store.client.OrderServiceGateway;
import com.example.cafe.store.dto.StoreDtos.*;
import com.example.cafe.store.entity.DiningTable;
import com.example.cafe.store.event.StoreEventPublisher;
import com.example.cafe.store.repository.BranchRepository;
import com.example.cafe.store.repository.DiningTableRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class DiningTableService {
    private static final Logger log = LoggerFactory.getLogger(DiningTableService.class);
    public static final String GUEST_SESSION_PREFIX = "guest:session:";
    public static final Duration GUEST_SESSION_TTL = Duration.ofHours(4);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final DiningTableRepository tableRepository;
    private final BranchRepository branchRepository;
    private final BranchConfigCache branchConfigCache;
    private final OrderServiceGateway orderServiceGateway;
    private final StoreEventPublisher eventPublisher;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final String publicBaseUrl;

    public DiningTableService(DiningTableRepository tableRepository,
                              BranchRepository branchRepository,
                              BranchConfigCache branchConfigCache,
                              OrderServiceGateway orderServiceGateway,
                              StoreEventPublisher eventPublisher,
                              StringRedisTemplate redisTemplate,
                              ObjectMapper objectMapper,
                              Clock clock,
                              @Value("${app.public-base-url:http://localhost:8080}") String publicBaseUrl) {
        this.tableRepository = tableRepository;
        this.branchRepository = branchRepository;
        this.branchConfigCache = branchConfigCache;
        this.orderServiceGateway = orderServiceGateway;
        this.eventPublisher = eventPublisher;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    @Transactional(readOnly = true)
    public TableLanding getLandingByToken(String qrToken) {
        DiningTable t = tableRepository.findByQrToken(qrToken)
                .orElseThrow(() -> new ApiException(ErrorCode.TABLE_TOKEN_INVALID, "Mã QR bàn không hợp lệ hoặc đã đổi"));
        if (t.getMergedIntoId() != null) {
            throw new ApiException(ErrorCode.TABLE_TOKEN_INVALID, "Bàn đang được gộp vào bàn khác");
        }
        CachedBranchConfig cfg = branchConfigCache.getBranchConfig(t.getBranchId());
        boolean openNow = BranchService.computeIsOpenNow(
                cfg.openingHours(),
                ZonedDateTime.now(clock.withZone(BranchService.VN_ZONE))
        );
        return new TableLanding(
                new TableLanding.TableBrief(t.getId(), t.getName(), t.getZone()),
                new TableLanding.BranchBrief(cfg.id(), cfg.name(), openNow)
        );
    }

    @Transactional(readOnly = true)
    public DiningTableDto getMine(AuthContext user) {
        user.requireAuthenticated();
        if (!user.isGuest()) {
            throw ApiException.forbidden("Chỉ dành cho phiên khách tại bàn");
        }
        DiningTable table = null;
        if (user.sessionId() != null && !user.sessionId().isBlank()) {
            table = tableRepository.findFirstBySessionIdOrderByIdAsc(user.sessionId()).orElse(null);
        }
        if (table == null && user.tableId() != null) {
            table = tableRepository.findById(user.tableId()).orElse(null);
        }
        if (table == null) {
            throw ApiException.notFound("Không tìm thấy bàn của phiên hiện tại");
        }
        Map<Long, TableOrderSummary> summaries = orderServiceGateway.getTableSummariesWithFallback(List.of(table.getId()));
        List<Long> mergedWith = tableRepository.findByMergedIntoId(table.getId()).stream()
                .map(DiningTable::getId).toList();
        return toDto(table, mergedWith, summaries.get(table.getId()));
    }

    @Transactional(readOnly = true)
    public List<DiningTableDto> listByBranch(long branchId) {
        List<DiningTable> tables = tableRepository.findByBranchIdOrderByIdAsc(branchId);
        Map<Long, List<Long>> mergedMap = buildMergedWithMap(tables);
        List<Long> tableIds = tables.stream().map(DiningTable::getId).toList();
        Map<Long, TableOrderSummary> summaries = orderServiceGateway.getTableSummariesWithFallback(tableIds);
        return tables.stream()
                .map(t -> toDto(t, mergedMap.getOrDefault(t.getId(), List.of()), summaries.get(t.getId())))
                .toList();
    }

    @Transactional
    public DiningTableDto create(long branchId, TableInput input, AuthContext actor) {
        if (!branchRepository.existsById(branchId)) {
            throw ApiException.notFound("Không tìm thấy chi nhánh");
        }
        DiningTable t = new DiningTable();
        t.setBranchId(branchId);
        t.setName(input.name().trim());
        t.setZone(input.zone().trim());
        t.setSeats(input.seats());
        t.setX(input.x());
        t.setY(input.y());
        t.setStatus("EMPTY");
        t.setQrToken(generateQrToken());
        t.setOpenOrderIdsJson("[]");
        DiningTable saved = tableRepository.save(t);
        DiningTableDto dto = toDto(saved, List.of(), null);
        eventPublisher.publishTableStatusChanged(dto);
        eventPublisher.publishConfigAudit(actor, "TABLE", String.valueOf(saved.getId()),
                null, tableSnapshot(saved), "Tạo bàn mới");
        return dto;
    }

    @Transactional
    public DiningTableDto update(Long id, TableInput input, AuthContext actor) {
        DiningTable t = findTable(id);
        Map<String, Object> before = tableSnapshot(t);
        t.setName(input.name().trim());
        t.setZone(input.zone().trim());
        t.setSeats(input.seats());
        t.setX(input.x());
        t.setY(input.y());
        DiningTable saved = tableRepository.save(t);
        DiningTableDto dto = toDto(saved);
        eventPublisher.publishTableStatusChanged(dto);
        eventPublisher.publishConfigAudit(actor, "TABLE", String.valueOf(saved.getId()),
                before, tableSnapshot(saved), "Cập nhật thông tin bàn");
        return dto;
    }

    @Transactional
    public void delete(Long id, AuthContext actor) {
        DiningTable t = findTable(id);
        if (!"EMPTY".equals(t.getStatus()) || t.getMergedIntoId() != null || tableRepository.existsByMergedIntoId(id)) {
            throw new ApiException(ErrorCode.TABLE_BUSY, "Chỉ được xoá bàn đang trống");
        }
        Map<String, Object> before = tableSnapshot(t);
        tableRepository.delete(t);
        eventPublisher.publishConfigAudit(actor, "TABLE", String.valueOf(id),
                before, null, "Xoá bàn");
    }

    @Transactional
    public List<DiningTableDto> updateLayout(long branchId, LayoutRequest request, AuthContext actor) {
        List<DiningTable> tables = tableRepository.findByBranchIdOrderByIdAsc(branchId);
        Map<Long, DiningTable> byId = tables.stream().collect(Collectors.toMap(DiningTable::getId, t -> t));
        List<DiningTable> updated = new ArrayList<>();
        for (TablePosition pos : request.positions()) {
            DiningTable t = byId.get(pos.id());
            if (t == null) {
                throw ApiException.notFound("Không tìm thấy bàn #" + pos.id());
            }
            t.setX(pos.x());
            t.setY(pos.y());
            updated.add(t);
        }
        tableRepository.saveAll(updated);
        Map<Long, List<Long>> mergedMap = buildMergedWithMap(tables);
        List<DiningTableDto> dtos = tables.stream()
                .map(t -> toDto(t, mergedMap.getOrDefault(t.getId(), List.of()), null))
                .toList();
        for (DiningTable t : updated) {
            DiningTableDto dto = toDto(t, mergedMap.getOrDefault(t.getId(), List.of()), null);
            eventPublisher.publishTableStatusChanged(dto);
        }
        eventPublisher.publishConfigAudit(actor, "TABLE_LAYOUT", String.valueOf(branchId),
                null, Map.of("updatedCount", updated.size()), "Cập nhật sơ đồ bàn");
        return dtos;
    }

    @Transactional(readOnly = true)
    public TableQr getQr(Long id) {
        DiningTable t = findTable(id);
        return new TableQr(t.getId(), t.getQrToken(), publicBaseUrl + "/t/" + t.getQrToken());
    }

    @Transactional
    public TableQr rotateQr(Long id, AuthContext actor) {
        DiningTable t = findTable(id);
        String oldToken = t.getQrToken();
        t.setQrToken(generateQrToken());
        DiningTable saved = tableRepository.save(t);
        eventPublisher.publishConfigAudit(actor, "TABLE", String.valueOf(saved.getId()),
                Map.of("qrToken", oldToken), Map.of("qrToken", saved.getQrToken()), "Đổi mã QR bàn");
        return new TableQr(saved.getId(), saved.getQrToken(), publicBaseUrl + "/t/" + saved.getQrToken());
    }

    @Transactional
    public DiningTableDto seat(Long id) {
        DiningTable t = findTable(id);
        if (!"EMPTY".equals(t.getStatus())) {
            throw new ApiException(ErrorCode.TABLE_BUSY, "Bàn không ở trạng thái trống");
        }
        String sessionId = UUID.randomUUID().toString();
        t.setStatus("OCCUPIED");
        t.setSessionId(sessionId);
        t.setOpenedAt(Instant.now(clock));
        t.setOpenOrderIdsJson("[]");
        t.setAmountDue(0);
        DiningTable saved = tableRepository.save(t);
        writeGuestSessionToRedis(sessionId, saved.getId());
        DiningTableDto dto = toDto(saved);
        eventPublisher.publishTableStatusChanged(dto);
        return dto;
    }

    @Transactional
    public DiningTableDto requestBill(Long id, AuthContext user) {
        user.requireAuthenticated();
        DiningTable t = findTable(id);
        boolean allowed = user.hasPerm("TABLE_MANAGE")
                || (user.isGuest() && (
                        (t.getSessionId() != null && t.getSessionId().equals(user.sessionId()))
                        || id.equals(user.tableId())
                ));
        if (!allowed) {
            throw ApiException.forbidden("Không có quyền yêu cầu thanh toán bàn này");
        }
        if (!"OCCUPIED".equals(t.getStatus()) && !"AWAITING_PAYMENT".equals(t.getStatus())) {
            throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION, "Bàn đang trống, không thể yêu cầu tính tiền",
                    Map.of("from", t.getStatus(), "to", "AWAITING_PAYMENT"));
        }
        t.setStatus("AWAITING_PAYMENT");
        DiningTable saved = tableRepository.save(t);
        DiningTableDto dto = toDto(saved);
        eventPublisher.publishTableStatusChanged(dto);
        return dto;
    }

    @Transactional
    public DiningTableDto release(Long id) {
        DiningTable t = findTable(id);
        List<DiningTable> children = tableRepository.findByMergedIntoId(id);

        List<Long> checkIds = new ArrayList<>();
        checkIds.add(t.getId());
        for (DiningTable child : children) {
            checkIds.add(child.getId());
        }

        // Bắt buộc gọi order-service (không fallback -> lỗi sẽ ném 503 SERVICE_UNAVAILABLE)
        Map<Long, TableOrderSummary> summaries = orderServiceGateway.getTableSummariesStrict(checkIds);
        for (TableOrderSummary summary : summaries.values()) {
            if (summary != null && (summary.openOrders() > 0 || summary.unpaidOrders() > 0)) {
                throw new ApiException(ErrorCode.TABLE_HAS_OPEN_ORDERS,
                        "Bàn còn đơn chưa hoàn tất hoặc chưa thanh toán");
            }
        }

        Set<String> sessionsToClose = new LinkedHashSet<>();
        if (t.getSessionId() != null && !t.getSessionId().isBlank()) {
            sessionsToClose.add(t.getSessionId());
        }
        for (DiningTable child : children) {
            if (child.getSessionId() != null && !child.getSessionId().isBlank()) {
                sessionsToClose.add(child.getSessionId());
            }
        }

        resetTable(t);
        DiningTable savedMain = tableRepository.save(t);

        for (DiningTable child : children) {
            resetTable(child);
            DiningTable savedChild = tableRepository.save(child);
            eventPublisher.publishTableStatusChanged(toDto(savedChild, List.of(), null));
        }

        for (String sid : sessionsToClose) {
            deleteGuestSessionFromRedis(sid);
        }

        DiningTableDto mainDto = toDto(savedMain, List.of(), null);
        eventPublisher.publishTableStatusChanged(mainDto);
        return mainDto;
    }

    @Transactional
    public DiningTableDto move(Long id, MoveTableRequest request) {
        if (id.equals(request.toTableId())) {
            throw ApiException.validation("Bàn đích phải khác bàn nguồn");
        }
        DiningTable src = findTable(id);
        DiningTable dest = findTable(request.toTableId());

        if (!"OCCUPIED".equals(src.getStatus()) && !"AWAITING_PAYMENT".equals(src.getStatus())) {
            throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION, "Bàn nguồn không có khách",
                    Map.of("from", src.getStatus(), "to", "EMPTY"));
        }
        if (!"EMPTY".equals(dest.getStatus()) || dest.getMergedIntoId() != null) {
            throw new ApiException(ErrorCode.TABLE_BUSY, "Bàn đích đang có khách hoặc đang được gộp");
        }

        // Gọi order-service chuyển đơn trước; nếu lỗi sẽ ném 503 và rollback giao dịch
        orderServiceGateway.reassignTable(src.getId(), dest.getId(), dest.getName());

        String sessionId = src.getSessionId();
        dest.setStatus(src.getStatus());
        dest.setSessionId(sessionId);
        dest.setOpenOrderIdsJson(src.getOpenOrderIdsJson());
        dest.setAmountDue(src.getAmountDue());
        dest.setOpenedAt(src.getOpenedAt() != null ? src.getOpenedAt() : Instant.now(clock));

        resetTable(src);
        DiningTable savedSrc = tableRepository.save(src);
        DiningTable savedDest = tableRepository.save(dest);

        List<DiningTable> children = tableRepository.findByMergedIntoId(id);
        for (DiningTable child : children) {
            child.setMergedIntoId(dest.getId());
            child.setSessionId(sessionId);
            DiningTable savedChild = tableRepository.save(child);
            eventPublisher.publishTableStatusChanged(toDto(savedChild, List.of(), null));
        }

        if (sessionId != null && !sessionId.isBlank()) {
            writeGuestSessionToRedis(sessionId, dest.getId());
        }

        DiningTableDto srcDto = toDto(savedSrc, List.of(), null);
        DiningTableDto destDto = toDto(savedDest);
        eventPublisher.publishTableStatusChanged(srcDto);
        eventPublisher.publishTableStatusChanged(destDto);
        return destDto;
    }

    @Transactional
    public DiningTableDto merge(Long id, MergeTableRequest request) {
        DiningTable main = findTable(id);
        if (main.getMergedIntoId() != null) {
            throw new ApiException(ErrorCode.TABLE_BUSY, "Bàn này đang là bàn phụ của bàn khác");
        }
        List<Long> targetIds = request.withTableIds().stream().distinct().toList();
        if (targetIds.contains(id)) {
            throw ApiException.validation("Không thể gộp bàn với chính nó");
        }

        List<DiningTable> targets = new ArrayList<>();
        for (Long tid : targetIds) {
            DiningTable child = findTable(tid);
            if (child.getMergedIntoId() != null || tableRepository.existsByMergedIntoId(tid)) {
                throw new ApiException(ErrorCode.TABLE_BUSY, "Bàn " + child.getName() + " đang thuộc nhóm gộp khác");
            }
            targets.add(child);
        }

        if ("EMPTY".equals(main.getStatus())) {
            String newSession = UUID.randomUUID().toString();
            main.setStatus("OCCUPIED");
            main.setSessionId(newSession);
            main.setOpenedAt(Instant.now(clock));
            tableRepository.save(main);
            writeGuestSessionToRedis(newSession, main.getId());
        }

        List<Long> mainOrderIds = new ArrayList<>(parseLongList(main.getOpenOrderIdsJson()));
        long totalDue = main.getAmountDue();
        List<String> oldChildSessions = new ArrayList<>();

        for (DiningTable child : targets) {
            boolean childHasActivity = !"EMPTY".equals(child.getStatus())
                    || (child.getSessionId() != null && !child.getSessionId().isBlank());
            if (childHasActivity) {
                // Gọi order-service chuyển đơn từ bàn phụ sang bàn chính; lỗi -> rollback & 503
                orderServiceGateway.reassignTable(child.getId(), main.getId(), main.getName());
                for (Long oid : parseLongList(child.getOpenOrderIdsJson())) {
                    if (!mainOrderIds.contains(oid)) {
                        mainOrderIds.add(oid);
                    }
                }
                totalDue += child.getAmountDue();
                if (child.getSessionId() != null && !child.getSessionId().equals(main.getSessionId())) {
                    oldChildSessions.add(child.getSessionId());
                }
            }
            child.setMergedIntoId(main.getId());
            child.setStatus(main.getStatus());
            child.setSessionId(main.getSessionId());
            child.setOpenOrderIdsJson("[]");
            child.setAmountDue(0);
            child.setOpenedAt(main.getOpenedAt());
            DiningTable savedChild = tableRepository.save(child);
            eventPublisher.publishTableStatusChanged(toDto(savedChild, List.of(), null));
        }

        main.setOpenOrderIdsJson(writeJson(mainOrderIds));
        main.setAmountDue(totalDue);
        DiningTable savedMain = tableRepository.save(main);

        for (String oldSid : oldChildSessions) {
            deleteGuestSessionFromRedis(oldSid);
        }

        DiningTableDto mainDto = toDto(savedMain);
        eventPublisher.publishTableStatusChanged(mainDto);
        return mainDto;
    }

    @Transactional
    public List<DiningTableDto> unmerge(Long id) {
        DiningTable table = findTable(id);
        List<DiningTableDto> affected = new ArrayList<>();

        if (table.getMergedIntoId() != null) {
            Long parentId = table.getMergedIntoId();
            resetTable(table);
            DiningTable savedChild = tableRepository.save(table);
            DiningTable parent = findTable(parentId);

            DiningTableDto parentDto = toDto(parent);
            DiningTableDto childDto = toDto(savedChild, List.of(), null);
            eventPublisher.publishTableStatusChanged(parentDto);
            eventPublisher.publishTableStatusChanged(childDto);
            affected.add(parentDto);
            affected.add(childDto);
            return affected;
        }

        List<DiningTable> children = tableRepository.findByMergedIntoId(id);
        for (DiningTable child : children) {
            resetTable(child);
            DiningTable savedChild = tableRepository.save(child);
            DiningTableDto childDto = toDto(savedChild, List.of(), null);
            eventPublisher.publishTableStatusChanged(childDto);
            affected.add(childDto);
        }
        DiningTableDto mainDto = toDto(table, List.of(), null);
        eventPublisher.publishTableStatusChanged(mainDto);
        affected.add(0, mainDto);
        return affected;
    }

    // --- Internal endpoints (B5.4, B5.11, B8) ---

    @Transactional
    public TableSession openSession(String tableToken) {
        DiningTable t = tableRepository.findByQrToken(tableToken)
                .orElseThrow(() -> new ApiException(ErrorCode.TABLE_TOKEN_INVALID, "Mã QR bàn không hợp lệ"));
        if (t.getMergedIntoId() != null) {
            throw new ApiException(ErrorCode.TABLE_TOKEN_INVALID, "Bàn phụ đang được gộp không thể mở phiên riêng");
        }
        if ("EMPTY".equals(t.getStatus()) || t.getSessionId() == null || t.getSessionId().isBlank()) {
            t.setSessionId(UUID.randomUUID().toString());
            tableRepository.save(t);
        }
        writeGuestSessionToRedis(t.getSessionId(), t.getId());
        return new TableSession(t.getId(), t.getName(), t.getBranchId(), t.getSessionId());
    }

    @Transactional(readOnly = true)
    public InternalTableInfo internalById(Long id) {
        DiningTable t = findTable(id);
        return new InternalTableInfo(t.getId(), t.getName(), t.getBranchId(), t.getStatus(), t.getSessionId(), t.getMergedIntoId());
    }

    @Transactional
    public OrderAttachedResponse internalOrderAttached(Long id, OrderAttachedRequest req) {
        DiningTable t = findTable(id);
        if (t.getMergedIntoId() != null) {
            t = findTable(t.getMergedIntoId());
        }
        if (t.getSessionId() == null || t.getSessionId().isBlank()) {
            t.setSessionId((req.sessionId() != null && !req.sessionId().isBlank())
                    ? req.sessionId()
                    : UUID.randomUUID().toString());
        }
        if ("EMPTY".equals(t.getStatus()) || "AWAITING_PAYMENT".equals(t.getStatus())) {
            t.setStatus("OCCUPIED");
        }
        if (t.getOpenedAt() == null) {
            t.setOpenedAt(Instant.now(clock));
        }
        List<Long> openIds = new ArrayList<>(parseLongList(t.getOpenOrderIdsJson()));
        if (!openIds.contains(req.orderId())) {
            openIds.add(req.orderId());
        }
        t.setOpenOrderIdsJson(writeJson(openIds));
        t.setAmountDue(Math.max(0, t.getAmountDue() + req.amountDelta()));

        DiningTable saved = tableRepository.save(t);
        writeGuestSessionToRedis(saved.getSessionId(), saved.getId());
        eventPublisher.publishTableStatusChanged(toDto(saved));
        return new OrderAttachedResponse(saved.getId(), saved.getName(), saved.getSessionId());
    }

    @Transactional
    public void internalOrderUpdated(Long id, OrderUpdatedRequest req) {
        DiningTable t = findTable(id);
        if (t.getMergedIntoId() != null) {
            t = findTable(t.getMergedIntoId());
        }
        t.setAmountDue(Math.max(0, t.getAmountDue() + req.amountDueDelta()));
        if (req.closed()) {
            List<Long> openIds = new ArrayList<>(parseLongList(t.getOpenOrderIdsJson()));
            openIds.removeIf(oid -> oid.equals(req.orderId()));
            t.setOpenOrderIdsJson(writeJson(openIds));
        }
        DiningTable saved = tableRepository.save(t);
        eventPublisher.publishTableStatusChanged(toDto(saved));
    }

    // --- Helpers ---

    private DiningTable findTable(Long id) {
        return tableRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy bàn #" + id));
    }

    private void resetTable(DiningTable t) {
        t.setStatus("EMPTY");
        t.setSessionId(null);
        t.setMergedIntoId(null);
        t.setOpenOrderIdsJson("[]");
        t.setAmountDue(0);
        t.setOpenedAt(null);
    }

    private void writeGuestSessionToRedis(String sessionId, Long tableId) {
        if (sessionId == null || sessionId.isBlank() || tableId == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(GUEST_SESSION_PREFIX + sessionId, String.valueOf(tableId), GUEST_SESSION_TTL);
        } catch (Exception e) {
            log.warn("Redis write failed for {}{}: {}", GUEST_SESSION_PREFIX, sessionId, e.getMessage());
        }
    }

    private void deleteGuestSessionFromRedis(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        try {
            redisTemplate.delete(GUEST_SESSION_PREFIX + sessionId);
        } catch (Exception e) {
            log.warn("Redis delete failed for {}{}: {}", GUEST_SESSION_PREFIX, sessionId, e.getMessage());
        }
    }

    private Map<Long, List<Long>> buildMergedWithMap(List<DiningTable> tables) {
        Map<Long, List<Long>> map = new HashMap<>();
        for (DiningTable t : tables) {
            if (t.getMergedIntoId() != null) {
                map.computeIfAbsent(t.getMergedIntoId(), k -> new ArrayList<>()).add(t.getId());
            }
        }
        return map;
    }

    private DiningTableDto toDto(DiningTable t) {
        List<Long> mergedWith = tableRepository.findByMergedIntoId(t.getId()).stream()
                .map(DiningTable::getId)
                .toList();
        return toDto(t, mergedWith, null);
    }

    private DiningTableDto toDto(DiningTable t, List<Long> mergedWithIds, TableOrderSummary summary) {
        OffsetDateTime openedAt = t.getOpenedAt() == null
                ? null
                : t.getOpenedAt().atZone(BranchService.VN_ZONE).toOffsetDateTime();
        List<Long> openOrderIds = (summary != null && summary.openOrderIds() != null)
                ? summary.openOrderIds()
                : parseLongList(t.getOpenOrderIdsJson());
        long amountDue = summary != null ? summary.amountDue() : t.getAmountDue();
        return new DiningTableDto(
                t.getId(), t.getName(), t.getZone(), t.getSeats(), t.getStatus(),
                t.getX(), t.getY(), t.getMergedIntoId(), mergedWithIds,
                t.getSessionId(), openOrderIds, amountDue, openedAt
        );
    }

    private Map<String, Object> tableSnapshot(DiningTable t) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", t.getName());
        map.put("zone", t.getZone());
        map.put("seats", t.getSeats());
        map.put("x", t.getX());
        map.put("y", t.getY());
        return map;
    }

    private List<Long> parseLongList(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, new TypeReference<List<Long>>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    private String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "[]";
        }
    }

    private String generateQrToken() {
        byte[] bytes = new byte[12];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
