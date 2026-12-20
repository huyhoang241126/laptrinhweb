package com.example.cafe.order.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.web.AuthContext;
import com.example.cafe.order.client.ProductClient;
import com.example.cafe.order.dto.CartDtos.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Giỏ hàng Redis theo B8:
 * khoá cart:{ownerKey} (u:{userId} TTL 7 ngày, g:{sessionId} TTL 4 giờ, gia hạn khi ghi).
 */
@Service
public class CartService {
    public static final Duration USER_CART_TTL = Duration.ofDays(7);
    public static final Duration GUEST_CART_TTL = Duration.ofHours(4);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final ProductClient productClient;

    public CartService(StringRedisTemplate redis, ObjectMapper objectMapper, ProductClient productClient) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.productClient = productClient;
    }

    public String cartKey(AuthContext user) {
        return "cart:" + user.ownerKey();
    }

    public Duration cartTtl(AuthContext user) {
        return user.isGuest() ? GUEST_CART_TTL : USER_CART_TTL;
    }

    public List<StoredCartItem> loadStored(AuthContext user) {
        String raw = redis.opsForValue().get(cartKey(user));
        if (raw == null || raw.isBlank()) return new ArrayList<>();
        try {
            return new ArrayList<>(objectMapper.readValue(raw, new TypeReference<List<StoredCartItem>>() {}));
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public void saveStored(AuthContext user, List<StoredCartItem> items) {
        String key = cartKey(user);
        if (items.isEmpty()) {
            redis.delete(key);
            return;
        }
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(items), cartTtl(user));
        } catch (Exception e) {
            throw new IllegalStateException("Cannot serialize cart", e);
        }
    }

    public void clear(AuthContext user) {
        redis.delete(cartKey(user));
    }

    public Cart getCart(AuthContext user) {
        List<StoredCartItem> stored = loadStored(user);
        if (stored.isEmpty()) {
            return new Cart(List.of(), 0, 0L);
        }
        List<ProductClient.ResolveItem> resolveItems = new ArrayList<>(stored.size());
        for (int i = 0; i < stored.size(); i++) {
            StoredCartItem s = stored.get(i);
            resolveItems.add(new ProductClient.ResolveItem(i, s.productId(), s.selections()));
        }
        ProductClient.ResolveResponse resolved = productClient.resolve(new ProductClient.ResolveRequest(resolveItems));
        return buildCart(stored, resolved);
    }

    public Cart addItem(AuthContext user, CartLineInput input) {
        List<OptionSelection> normSel = normalizeSelections(input.selections());
        String normNote = normalizeNote(input.note());

        validateLineStrict(input.productId(), normSel);

        String itemKey = computeItemKey(input.productId(), normSel, normNote);
        List<StoredCartItem> stored = loadStored(user);
        boolean merged = false;
        for (int i = 0; i < stored.size(); i++) {
            if (stored.get(i).itemKey().equals(itemKey)) {
                StoredCartItem existing = stored.get(i);
                stored.set(i, new StoredCartItem(itemKey, existing.productId(),
                        existing.quantity() + input.quantity(), normSel, normNote));
                merged = true;
                break;
            }
        }
        if (!merged) {
            stored.add(new StoredCartItem(itemKey, input.productId(), input.quantity(), normSel, normNote));
        }
        saveStored(user, stored);
        return getCart(user);
    }

    public Cart updateItem(AuthContext user, String itemKey, UpdateCartLineRequest req) {
        List<StoredCartItem> stored = loadStored(user);
        int idx = -1;
        for (int i = 0; i < stored.size(); i++) {
            if (stored.get(i).itemKey().equals(itemKey)) {
                idx = i;
                break;
            }
        }
        if (idx < 0) {
            throw ApiException.notFound();
        }
        if (req.quantity() <= 0) {
            stored.remove(idx);
            saveStored(user, stored);
            return getCart(user);
        }

        StoredCartItem existing = stored.get(idx);
        List<OptionSelection> normSel = req.selections() != null
                ? normalizeSelections(req.selections()) : existing.selections();
        String normNote = normalizeNote(req.note() != null ? req.note() : existing.note());

        validateLineStrict(existing.productId(), normSel);

        String newKey = computeItemKey(existing.productId(), normSel, normNote);
        if (newKey.equals(itemKey)) {
            stored.set(idx, new StoredCartItem(newKey, existing.productId(), req.quantity(), normSel, normNote));
        } else {
            stored.remove(idx);
            boolean merged = false;
            for (int i = 0; i < stored.size(); i++) {
                if (stored.get(i).itemKey().equals(newKey)) {
                    StoredCartItem other = stored.get(i);
                    stored.set(i, new StoredCartItem(newKey, other.productId(),
                            other.quantity() + req.quantity(), normSel, normNote));
                    merged = true;
                    break;
                }
            }
            if (!merged) {
                stored.add(new StoredCartItem(newKey, existing.productId(), req.quantity(), normSel, normNote));
            }
        }
        saveStored(user, stored);
        return getCart(user);
    }

    public Cart removeItem(AuthContext user, String itemKey) {
        List<StoredCartItem> stored = loadStored(user);
        stored.removeIf(i -> i.itemKey().equals(itemKey));
        saveStored(user, stored);
        return getCart(user);
    }

    public Cart clearCart(AuthContext user) {
        clear(user);
        return new Cart(List.of(), 0, 0L);
    }

    public void addRawValidated(AuthContext user, CartLineInput input) {
        List<OptionSelection> normSel = normalizeSelections(input.selections());
        String normNote = normalizeNote(input.note());
        String itemKey = computeItemKey(input.productId(), normSel, normNote);
        List<StoredCartItem> stored = loadStored(user);
        for (int i = 0; i < stored.size(); i++) {
            if (stored.get(i).itemKey().equals(itemKey)) {
                StoredCartItem existing = stored.get(i);
                stored.set(i, new StoredCartItem(itemKey, existing.productId(),
                        existing.quantity() + input.quantity(), normSel, normNote));
                saveStored(user, stored);
                return;
            }
        }
        stored.add(new StoredCartItem(itemKey, input.productId(), input.quantity(), normSel, normNote));
        saveStored(user, stored);
    }

    private void validateLineStrict(Long productId, List<OptionSelection> selections) {
        ProductClient.ResolveResponse res = productClient.resolve(
                new ProductClient.ResolveRequest(List.of(new ProductClient.ResolveItem(0, productId, selections)))
        );
        if (res != null && res.problems() != null && !res.problems().isEmpty()) {
            ProductClient.ResolveProblem p = res.problems().get(0);
            throw mapResolveProblem(p);
        }
    }

    public static ApiException mapResolveProblem(ProductClient.ResolveProblem p) {
        ErrorCode code = parseErrorCode(p.code());
        String message = switch (code) {
            case PRODUCT_UNAVAILABLE -> "Sản phẩm hiện không khả dụng";
            case OPTION_UNAVAILABLE -> "Tuỳ chọn hiện không khả dụng";
            case OPTION_INVALID -> "Tuỳ chọn không hợp lệ";
            case NOT_FOUND -> "Không tìm thấy sản phẩm";
            default -> "Không thể kiểm tra sản phẩm";
        };
        return new ApiException(code, message);
    }

    private static ErrorCode parseErrorCode(String raw) {
        if (raw == null) return ErrorCode.PRODUCT_UNAVAILABLE;
        try {
            return ErrorCode.valueOf(raw);
        } catch (IllegalArgumentException e) {
            return ErrorCode.PRODUCT_UNAVAILABLE;
        }
    }

    private Cart buildCart(List<StoredCartItem> stored, ProductClient.ResolveResponse resolved) {
        Map<Integer, ProductClient.ResolvedLine> lineByRef = new HashMap<>();
        if (resolved != null && resolved.lines() != null) {
            for (ProductClient.ResolvedLine l : resolved.lines()) {
                lineByRef.put(l.ref(), l);
            }
        }
        Map<Integer, ProductClient.ResolveProblem> problemByRef = new HashMap<>();
        if (resolved != null && resolved.problems() != null) {
            for (ProductClient.ResolveProblem p : resolved.problems()) {
                problemByRef.putIfAbsent(p.ref(), p);
            }
        }

        List<CartLine> lines = new ArrayList<>();
        int itemCount = 0;
        long subtotal = 0L;
        for (int i = 0; i < stored.size(); i++) {
            StoredCartItem s = stored.get(i);
            ProductClient.ResolvedLine rl = lineByRef.get(i);
            ProductClient.ResolveProblem prob = problemByRef.get(i);
            boolean available = (rl != null && prob == null);
            String issue = prob != null ? prob.code() : (rl == null ? "PRODUCT_UNAVAILABLE" : null);
            long unitPrice = rl != null ? rl.unitPrice() : 0L;
            long lineTotal = unitPrice * s.quantity();
            lines.add(new CartLine(
                    s.itemKey(),
                    s.productId(),
                    rl != null ? rl.productName() : ("Sản phẩm #" + s.productId()),
                    rl != null ? rl.imageUrl() : null,
                    rl != null && rl.chosen() != null ? rl.chosen() : List.of(),
                    s.quantity(),
                    unitPrice,
                    lineTotal,
                    s.note(),
                    available,
                    issue
            ));
            itemCount += s.quantity();
            subtotal += lineTotal;
        }
        return new Cart(lines, itemCount, subtotal);
    }

    public static List<OptionSelection> normalizeSelections(List<OptionSelection> selections) {
        if (selections == null || selections.isEmpty()) return List.of();
        return selections.stream()
                .filter(s -> s.optionIds() != null && !s.optionIds().isEmpty())
                .map(s -> new OptionSelection(
                        s.groupId(),
                        s.optionIds().stream().distinct().sorted().toList()
                ))
                .sorted(Comparator.comparing(OptionSelection::groupId))
                .toList();
    }

    public static String normalizeNote(String note) {
        if (note == null) return null;
        String trimmed = note.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String computeItemKey(Long productId, List<OptionSelection> normSel, String normNote) {
        String selStr = normSel.stream()
                .map(s -> s.groupId() + ":" + s.optionIds().stream().map(String::valueOf).collect(Collectors.joining(",")))
                .collect(Collectors.joining("|"));
        String raw = productId + "#" + selStr + "#" + (normNote == null ? "" : normNote);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8))).substring(0, 16);
        } catch (Exception e) {
            return Integer.toHexString(raw.hashCode());
        }
    }
}
