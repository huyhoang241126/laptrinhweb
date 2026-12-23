package com.example.cafe.order.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.example.cafe.order.client.ProductClient;
import com.example.cafe.order.client.UserClient;
import com.example.cafe.order.dto.CartDtos.CartLineInput;
import com.example.cafe.order.dto.CartDtos.OptionSelection;
import com.example.cafe.order.dto.GroupOrderDtos.*;
import com.example.cafe.order.dto.OrderDtos.CreateOrderRequest;
import com.example.cafe.order.dto.OrderDtos.OrderChannel;
import com.example.cafe.order.dto.OrderDtos.OrderDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Đơn nhóm Tầng 3 (H6.5, B6.5):
 * - Lưu trạng thái trong Redis `group:{code}` (mã 8 ký tự ngẫu nhiên, TTL 2 giờ, gia hạn khi còn hoạt động).
 * - Token người tham gia sinh bằng SecureRandom (32 ký tự base64url >= 22).
 * - Đồng bộ realtime qua SSE `group-order.updated` & Redis pub/sub `rt:group`.
 */
@Service
public class GroupOrderService {
    public static final Duration GROUP_TTL = Duration.ofHours(2);
    public static final String KEY_PREFIX = "group:";
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 8;
    private static final int TOKEN_BYTES = 24; // 32 base64url chars (>= 22)

    private final SecureRandom secureRandom = new SecureRandom();
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final ProductClient productClient;
    private final UserClient userClient;
    private final OrderService orderService;
    private final GroupOrderSseHub sseHub;
    private final Clock clock;
    private final int appTier;

    @Autowired
    public GroupOrderService(StringRedisTemplate redis,
                             ObjectMapper objectMapper,
                             ProductClient productClient,
                             UserClient userClient,
                             OrderService orderService,
                             GroupOrderSseHub sseHub,
                             Clock clock,
                             @Value("${app.tier:1}") int appTier) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.productClient = productClient;
        this.userClient = userClient;
        this.orderService = orderService;
        this.sseHub = sseHub;
        this.clock = clock;
        this.appTier = appTier;
    }

    public GroupOrder create(AuthContext user, CreateGroupOrderRequest req) {
        requireTier3();
        user.requireAnyRole("CUSTOMER", "GUEST");

        if (req.channel() == OrderChannel.POS) {
            throw ApiException.forbidden("Không hỗ trợ đơn nhóm cho kênh POS");
        }
        if (user.isGuest() && req.channel() != OrderChannel.QR_TABLE) {
            throw ApiException.forbidden("Khách tại bàn chỉ được tạo đơn nhóm kênh QR_TABLE");
        }
        if (req.channel() == OrderChannel.QR_TABLE && (req.tableToken() == null || req.tableToken().isBlank())) {
            throw new ApiException(ErrorCode.TABLE_TOKEN_INVALID, "Thiếu mã bàn QR");
        }

        String code = generateUniqueCode();
        Instant now = clock.instant();
        Instant expiresAt = now.plus(GROUP_TTL);
        String hostId = "p-" + UUID.randomUUID().toString().substring(0, 8);
        String hostName = resolveHostDisplayName(user);

        StoredParticipant host = new StoredParticipant(
                hostId,
                hostName,
                true,
                null,
                user.ownerKey(),
                now
        );

        StoredGroupOrder stored = new StoredGroupOrder(
                code,
                GroupOrderStatus.OPEN,
                req.channel(),
                req.tableToken(),
                user.ownerKey(),
                hostId,
                user.branchId(),
                expiresAt,
                null,
                List.of(host),
                List.of()
        );
        saveStored(stored);
        return toGroupOrder(stored);
    }

    public GroupOrder get(String code) {
        requireTier3();
        StoredGroupOrder stored = loadStoredOrThrow(code);
        if (isExpired(stored)) {
            StoredGroupOrder expired = withStatus(stored, GroupOrderStatus.EXPIRED, stored.expiresAt(), stored.orderId());
            return toGroupOrder(expired);
        }
        return toGroupOrder(stored);
    }

    public JoinGroupOrderResponse join(String code, JoinGroupOrderRequest req) {
        requireTier3();
        StoredGroupOrder stored = loadStoredOrThrow(code);
        requireNotExpired(stored);
        requireOpen(stored);

        String displayName = req.displayName() == null ? "" : req.displayName().trim();
        if (displayName.isEmpty()) {
            throw ApiException.validation("Tên hiển thị không được để trống");
        }

        Instant now = clock.instant();
        String token = generateParticipantToken();
        String participantId = "p-" + UUID.randomUUID().toString().substring(0, 8);

        List<StoredParticipant> participants = new ArrayList<>(stored.participants());
        participants.add(new StoredParticipant(
                participantId,
                displayName,
                false,
                sha256Hex(token),
                null,
                now
        ));

        StoredGroupOrder updated = new StoredGroupOrder(
                stored.code(),
                stored.status(),
                stored.channel(),
                stored.tableToken(),
                stored.hostOwnerKey(),
                stored.hostParticipantId(),
                stored.branchId(),
                now.plus(GROUP_TTL),
                stored.orderId(),
                participants,
                stored.items()
        );
        saveStored(updated);

        GroupOrder group = toGroupOrder(updated);
        sseHub.publish(group);
        return new JoinGroupOrderResponse(token, group);
    }

    public GroupOrder putItem(String code, String participantToken, AuthContext user, CartLineInput input) {
        requireTier3();
        StoredGroupOrder stored = loadStoredOrThrow(code);
        requireNotExpired(stored);
        requireOpen(stored);

        StoredParticipant actor = resolveParticipant(stored, participantToken, user);

        List<OptionSelection> normSel = CartService.normalizeSelections(input.selections());
        String normNote = CartService.normalizeNote(input.note());
        validateLineStrict(input.productId(), normSel);

        String itemKey = computeGroupItemKey(actor.id(), input.productId(), normSel, normNote);
        List<StoredGroupItem> items = new ArrayList<>(stored.items());
        boolean merged = false;
        for (int i = 0; i < items.size(); i++) {
            StoredGroupItem existing = items.get(i);
            if (existing.itemKey().equals(itemKey)) {
                items.set(i, new StoredGroupItem(
                        itemKey,
                        existing.participantId(),
                        existing.productId(),
                        existing.quantity() + input.quantity(),
                        normSel,
                        normNote
                ));
                merged = true;
                break;
            }
        }
        if (!merged) {
            items.add(new StoredGroupItem(itemKey, actor.id(), input.productId(), input.quantity(), normSel, normNote));
        }

        Instant now = clock.instant();
        StoredGroupOrder updated = new StoredGroupOrder(
                stored.code(),
                stored.status(),
                stored.channel(),
                stored.tableToken(),
                stored.hostOwnerKey(),
                stored.hostParticipantId(),
                stored.branchId(),
                now.plus(GROUP_TTL),
                stored.orderId(),
                stored.participants(),
                items
        );
        saveStored(updated);

        GroupOrder group = toGroupOrder(updated);
        sseHub.publish(group);
        return group;
    }

    public GroupOrder deleteItem(String code, String itemKey, String participantToken, AuthContext user) {
        requireTier3();
        StoredGroupOrder stored = loadStoredOrThrow(code);
        requireNotExpired(stored);
        requireOpen(stored);

        StoredParticipant actor = resolveParticipant(stored, participantToken, user);

        int idx = -1;
        for (int i = 0; i < stored.items().size(); i++) {
            if (stored.items().get(i).itemKey().equals(itemKey)) {
                idx = i;
                break;
            }
        }
        if (idx < 0) {
            throw ApiException.notFound("Không tìm thấy món trong đơn nhóm");
        }

        StoredGroupItem target = stored.items().get(idx);
        if (!actor.isHost() && !actor.id().equals(target.participantId())) {
            throw ApiException.forbidden("Bạn chỉ có thể xoá món của chính mình");
        }

        List<StoredGroupItem> items = new ArrayList<>(stored.items());
        items.remove(idx);

        Instant now = clock.instant();
        StoredGroupOrder updated = new StoredGroupOrder(
                stored.code(),
                stored.status(),
                stored.channel(),
                stored.tableToken(),
                stored.hostOwnerKey(),
                stored.hostParticipantId(),
                stored.branchId(),
                now.plus(GROUP_TTL),
                stored.orderId(),
                stored.participants(),
                items
        );
        saveStored(updated);

        GroupOrder group = toGroupOrder(updated);
        sseHub.publish(group);
        return group;
    }

    public GroupOrder lock(AuthContext user, String code) {
        requireTier3();
        user.requireAnyRole("CUSTOMER", "GUEST");
        StoredGroupOrder stored = loadStoredOrThrow(code);
        requireNotExpired(stored);
        requireHost(stored, user);

        if (stored.status() == GroupOrderStatus.CHECKED_OUT) {
            throw new ApiException(ErrorCode.GROUP_ORDER_LOCKED, "Đơn nhóm đã được tạo đơn");
        }

        Instant now = clock.instant();
        StoredGroupOrder updated = withStatus(stored, GroupOrderStatus.LOCKED, now.plus(GROUP_TTL), stored.orderId());
        saveStored(updated);

        GroupOrder group = toGroupOrder(updated);
        sseHub.publish(group);
        return group;
    }

    public OrderDto checkout(AuthContext user, String code, CheckoutGroupOrderRequest req) {
        requireTier3();
        user.requireAnyRole("CUSTOMER", "GUEST");
        StoredGroupOrder stored = loadStoredOrThrow(code);
        requireNotExpired(stored);
        requireHost(stored, user);

        if (stored.status() == GroupOrderStatus.CHECKED_OUT) {
            throw new ApiException(ErrorCode.GROUP_ORDER_LOCKED, "Đơn nhóm đã được đặt hàng");
        }
        if (stored.items() == null || stored.items().isEmpty()) {
            throw new ApiException(ErrorCode.CART_EMPTY, "Đơn nhóm chưa có món nào");
        }

        List<CartLineInput> lineInputs = stored.items().stream()
                .map(it -> new CartLineInput(it.productId(), it.quantity(), it.selections(), it.note()))
                .toList();

        CreateOrderRequest orderReq = new CreateOrderRequest(
                stored.channel(),
                req != null ? req.serviceType() : null,
                stored.tableToken(),
                null,
                req != null ? req.pickupSlotStart() : null,
                req != null ? req.delivery() : null,
                lineInputs,
                req != null ? req.voucherCode() : null,
                req != null ? req.usePoints() : 0,
                req != null ? req.paymentMethod() : null,
                req != null ? req.customerPhone() : null,
                req != null ? req.customerName() : null,
                req != null ? req.note() : null
        );

        OrderDto created = orderService.createCustomerOrderFromItems(user, orderReq, lineInputs);

        Instant now = clock.instant();
        StoredGroupOrder checkedOut = withStatus(stored, GroupOrderStatus.CHECKED_OUT, now.plus(GROUP_TTL), created.id());
        saveStored(checkedOut);

        GroupOrder group = toGroupOrder(checkedOut);
        sseHub.publish(group);
        return created;
    }

    public SseEmitter stream(String code) {
        requireTier3();
        loadStoredOrThrow(code);
        return sseHub.subscribe(normalizeCode(code));
    }

    // ==================== HELPERS ====================

    private void requireTier3() {
        if (appTier < 3) {
            throw ApiException.featureUnavailable("Tính năng đơn nhóm chỉ khả dụng từ Tầng 3 (APP_TIER >= 3)");
        }
    }

    private void requireNotExpired(StoredGroupOrder stored) {
        if (isExpired(stored)) {
            throw new ApiException(ErrorCode.GROUP_ORDER_EXPIRED, "Đơn nhóm đã hết hạn");
        }
    }

    private boolean isExpired(StoredGroupOrder stored) {
        return stored.status() == GroupOrderStatus.EXPIRED
                || stored.expiresAt() == null
                || !clock.instant().isBefore(stored.expiresAt());
    }

    private void requireOpen(StoredGroupOrder stored) {
        if (stored.status() == GroupOrderStatus.LOCKED || stored.status() == GroupOrderStatus.CHECKED_OUT) {
            throw new ApiException(ErrorCode.GROUP_ORDER_LOCKED, "Đơn nhóm đã bị khoá");
        }
    }

    private void requireHost(StoredGroupOrder stored, AuthContext user) {
        if (!user.isAuthenticated() || !stored.hostOwnerKey().equals(user.ownerKey())) {
            throw ApiException.forbidden("Chỉ chủ nhóm mới có quyền thực hiện thao tác này");
        }
    }

    private StoredParticipant resolveParticipant(StoredGroupOrder stored, String participantToken, AuthContext user) {
        if (participantToken != null && !participantToken.isBlank()) {
            String hash = sha256Hex(participantToken.trim());
            for (StoredParticipant p : stored.participants()) {
                if (hash.equals(p.tokenHash())) {
                    return p;
                }
            }
            throw ApiException.unauthorized("Token người tham gia không hợp lệ");
        }
        if (user != null && user.isAuthenticated() && stored.hostOwnerKey().equals(user.ownerKey())) {
            for (StoredParticipant p : stored.participants()) {
                if (p.isHost()) {
                    return p;
                }
            }
        }
        throw ApiException.unauthorized("Thiếu header X-Participant-Token");
    }

    private String resolveHostDisplayName(AuthContext user) {
        if (user.isCustomer() && user.userId() != null) {
            if (userClient != null) {
                try {
                    UserClient.UserInfo info = userClient.getUser(user.userId());
                    if (info != null && info.fullName() != null && !info.fullName().isBlank()) {
                        return info.fullName().trim();
                    }
                } catch (Exception ignored) {
                }
            }
            return "Khách #" + user.userId();
        }
        return "Chủ nhóm";
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder sb = new StringBuilder(CODE_LENGTH);
            for (int i = 0; i < CODE_LENGTH; i++) {
                sb.append(CODE_ALPHABET.charAt(secureRandom.nextInt(CODE_ALPHABET.length())));
            }
            String candidate = sb.toString();
            Boolean exists = redis.hasKey(redisKey(candidate));
            if (exists == null || !exists) {
                return candidate;
            }
        }
        throw new IllegalStateException("Cannot generate unique group order code");
    }

    private String generateParticipantToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String redisKey(String code) {
        return KEY_PREFIX + normalizeCode(code);
    }

    private String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }

    private StoredGroupOrder loadStoredOrThrow(String code) {
        String raw = redis.opsForValue().get(redisKey(code));
        if (raw == null || raw.isBlank()) {
            throw ApiException.notFound("Không tìm thấy đơn nhóm");
        }
        try {
            return objectMapper.readValue(raw, StoredGroupOrder.class);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot deserialize group order", e);
        }
    }

    private void saveStored(StoredGroupOrder stored) {
        try {
            redis.opsForValue().set(redisKey(stored.code()), objectMapper.writeValueAsString(stored), GROUP_TTL);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot serialize group order", e);
        }
    }

    private StoredGroupOrder withStatus(StoredGroupOrder stored, GroupOrderStatus status, Instant expiresAt, Long orderId) {
        return new StoredGroupOrder(
                stored.code(),
                status,
                stored.channel(),
                stored.tableToken(),
                stored.hostOwnerKey(),
                stored.hostParticipantId(),
                stored.branchId(),
                expiresAt,
                orderId,
                stored.participants(),
                stored.items()
        );
    }

    private void validateLineStrict(Long productId, List<OptionSelection> selections) {
        ProductClient.ResolveResponse res = productClient.resolve(
                new ProductClient.ResolveRequest(List.of(new ProductClient.ResolveItem(0, productId, selections)))
        );
        if (res != null && res.problems() != null && !res.problems().isEmpty()) {
            throw CartService.mapResolveProblem(res.problems().get(0));
        }
    }

    private GroupOrder toGroupOrder(StoredGroupOrder stored) {
        Map<String, String> nameByParticipantId = new HashMap<>();
        List<GroupParticipant> participants = new ArrayList<>();
        if (stored.participants() != null) {
            for (StoredParticipant p : stored.participants()) {
                nameByParticipantId.put(p.id(), p.displayName());
                participants.add(new GroupParticipant(
                        p.id(),
                        p.displayName(),
                        p.isHost(),
                        TimeUtil.toVn(p.joinedAt())
                ));
            }
        }

        List<StoredGroupItem> storedItems = stored.items() != null ? stored.items() : List.of();
        Map<Integer, ProductClient.ResolvedLine> lineByRef = new HashMap<>();
        Map<Integer, ProductClient.ResolveProblem> problemByRef = new HashMap<>();

        if (!storedItems.isEmpty()) {
            List<ProductClient.ResolveItem> resolveItems = new ArrayList<>(storedItems.size());
            for (int i = 0; i < storedItems.size(); i++) {
                StoredGroupItem it = storedItems.get(i);
                resolveItems.add(new ProductClient.ResolveItem(i, it.productId(), it.selections()));
            }
            ProductClient.ResolveResponse resolved = productClient.resolve(new ProductClient.ResolveRequest(resolveItems));
            if (resolved != null && resolved.lines() != null) {
                for (ProductClient.ResolvedLine rl : resolved.lines()) {
                    lineByRef.put(rl.ref(), rl);
                }
            }
            if (resolved != null && resolved.problems() != null) {
                for (ProductClient.ResolveProblem prob : resolved.problems()) {
                    problemByRef.putIfAbsent(prob.ref(), prob);
                }
            }
        }

        List<GroupLine> lines = new ArrayList<>(storedItems.size());
        long subtotal = 0L;
        for (int i = 0; i < storedItems.size(); i++) {
            StoredGroupItem it = storedItems.get(i);
            ProductClient.ResolvedLine rl = lineByRef.get(i);
            ProductClient.ResolveProblem prob = problemByRef.get(i);
            boolean available = (rl != null && prob == null);
            String issue = prob != null ? prob.code() : (rl == null ? "PRODUCT_UNAVAILABLE" : null);
            long unitPrice = rl != null ? rl.unitPrice() : 0L;
            long lineTotal = unitPrice * it.quantity();
            subtotal += lineTotal;
            lines.add(new GroupLine(
                    it.itemKey(),
                    it.participantId(),
                    nameByParticipantId.getOrDefault(it.participantId(), "Thành viên"),
                    it.productId(),
                    rl != null ? rl.productName() : ("Sản phẩm #" + it.productId()),
                    rl != null ? rl.imageUrl() : null,
                    rl != null && rl.chosen() != null ? rl.chosen() : List.of(),
                    it.quantity(),
                    unitPrice,
                    lineTotal,
                    it.note(),
                    available,
                    issue
            ));
        }

        return new GroupOrder(
                stored.code(),
                stored.status(),
                stored.channel(),
                stored.tableToken(),
                participants,
                lines,
                subtotal,
                TimeUtil.toVn(stored.expiresAt()),
                stored.orderId(),
                "/group/" + stored.code()
        );
    }

    static String computeGroupItemKey(String participantId, Long productId,
                                      List<OptionSelection> normSel, String normNote) {
        return participantId + ":" + CartService.computeItemKey(productId, normSel, normNote);
    }

    static String sha256Hex(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
