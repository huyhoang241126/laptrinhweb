package com.example.cafe.store.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.util.TimeUtil;
import com.cafe.common.web.AuthContext;
import com.example.cafe.store.client.OrderServiceGateway;
import com.example.cafe.store.config.CacheConfig;
import com.example.cafe.store.dto.StoreDtos.*;
import com.example.cafe.store.entity.Branch;
import com.example.cafe.store.event.StoreEventPublisher;
import com.example.cafe.store.repository.BranchRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.function.Function;

@Service
public class BranchService {
    public static final ZoneId VN_ZONE = TimeUtil.VN_ZONE;
    private static final double EARTH_RADIUS_KM = 6371.0;

    private final BranchRepository branchRepository;
    private final BranchConfigCache branchConfigCache;
    private final OrderServiceGateway orderServiceGateway;
    private final StoreEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public BranchService(BranchRepository branchRepository,
                         BranchConfigCache branchConfigCache,
                         OrderServiceGateway orderServiceGateway,
                         StoreEventPublisher eventPublisher,
                         ObjectMapper objectMapper,
                         Clock clock) {
        this.branchRepository = branchRepository;
        this.branchConfigCache = branchConfigCache;
        this.orderServiceGateway = orderServiceGateway;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<BranchDto> listAll() {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(VN_ZONE));
        return branchRepository.findAll().stream()
                .map(b -> toDto(branchConfigCache.toCachedConfig(b), now))
                .toList();
    }

    @Transactional(readOnly = true)
    public BranchDto getById(Long id) {
        CachedBranchConfig cfg = branchConfigCache.getBranchConfig(id);
        return toDto(cfg, ZonedDateTime.now(clock.withZone(VN_ZONE)));
    }

    @Transactional(readOnly = true)
    public BranchOrderContext getOrderContext(Long id) {
        CachedBranchConfig cfg = branchConfigCache.getBranchConfig(id);
        boolean openNow = computeIsOpenNow(cfg.openingHours(), ZonedDateTime.now(clock.withZone(VN_ZONE)));
        return new BranchOrderContext(
                cfg.id(),
                cfg.openingHours(),
                openNow,
                cfg.pickup(),
                cfg.shipping(),
                cfg.acceptTimeoutMinutes()
        );
    }

    @Transactional(readOnly = true)
    public BranchPaymentConfig getPaymentConfig(Long id) {
        CachedBranchConfig cfg = branchConfigCache.getBranchConfig(id);
        return new BranchPaymentConfig(
                cfg.id(),
                cfg.name(),
                cfg.address(),
                cfg.phone(),
                cfg.vietQr()
        );
    }

    @Transactional
    public BranchDto create(BranchInput input, AuthContext actor) {
        Branch b = new Branch();
        b.setName(input.name().trim());
        b.setAddress(input.address().trim());
        b.setPhone(input.phone().trim());
        b.setLat(input.lat());
        b.setLng(input.lng());
        b.setOpeningHoursJson(writeJson(input.openingHours()));
        b.setVietQrJson(input.vietQr() == null ? null : writeJson(input.vietQr()));
        b.setShippingJson(writeJson(input.shipping()));
        b.setPickupJson(writeJson(input.pickup()));
        b.setAcceptTimeoutMinutes(input.acceptTimeoutMinutes());
        Branch saved = branchRepository.save(b);

        Map<String, Object> after = branchSnapshot(saved);
        eventPublisher.publishConfigAudit(actor, "BRANCH", String.valueOf(saved.getId()),
                null, after, "Tạo chi nhánh mới");

        return toDto(branchConfigCache.toCachedConfig(saved), ZonedDateTime.now(clock.withZone(VN_ZONE)));
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.BRANCH_CONFIG_CACHE, key = "#id")
    public BranchDto update(Long id, BranchInput input, AuthContext actor) {
        Branch b = branchRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy chi nhánh"));
        Map<String, Object> before = branchSnapshot(b);

        b.setName(input.name().trim());
        b.setAddress(input.address().trim());
        b.setPhone(input.phone().trim());
        b.setLat(input.lat());
        b.setLng(input.lng());
        b.setOpeningHoursJson(writeJson(input.openingHours()));
        b.setVietQrJson(input.vietQr() == null ? null : writeJson(input.vietQr()));
        b.setShippingJson(writeJson(input.shipping()));
        b.setPickupJson(writeJson(input.pickup()));
        b.setAcceptTimeoutMinutes(input.acceptTimeoutMinutes());
        Branch saved = branchRepository.save(b);

        Map<String, Object> after = branchSnapshot(saved);
        eventPublisher.publishConfigAudit(actor, "BRANCH", String.valueOf(saved.getId()),
                before, after, "Cập nhật cấu hình chi nhánh");

        return toDto(branchConfigCache.toCachedConfig(saved), ZonedDateTime.now(clock.withZone(VN_ZONE)));
    }

    @Transactional(readOnly = true)
    public List<PickupSlot> getPickupSlots(long branchId, String dateStr) {
        CachedBranchConfig cfg = branchConfigCache.getBranchConfig(branchId);
        ZonedDateTime nowVn = ZonedDateTime.now(clock.withZone(VN_ZONE));
        LocalDate requestedDate;
        if (dateStr == null || dateStr.isBlank()) {
            requestedDate = nowVn.toLocalDate();
        } else {
            try {
                requestedDate = LocalDate.parse(dateStr.trim());
            } catch (DateTimeParseException e) {
                throw ApiException.validation("Định dạng ngày phải là YYYY-MM-DD");
            }
        }
        if (!requestedDate.equals(nowVn.toLocalDate())) {
            return List.of();
        }
        List<PickupSlotLoad> loads = orderServiceGateway.getPickupLoadWithFallback(branchId, requestedDate.toString());
        Map<Long, Integer> loadByEpoch = new HashMap<>();
        for (PickupSlotLoad load : loads) {
            if (load != null && load.slotStart() != null) {
                loadByEpoch.put(load.slotStart().toEpochSecond(), Math.max(0, load.bookedCount()));
            }
        }
        return generatePickupSlots(cfg.openingHours(), cfg.pickup(), nowVn, requestedDate,
                slotStart -> loadByEpoch.getOrDefault(slotStart.toEpochSecond(), 0));
    }

    @Transactional(readOnly = true)
    public DeliveryQuote getDeliveryQuote(long branchId, double lat, double lng, long subtotal) {
        CachedBranchConfig cfg = branchConfigCache.getBranchConfig(branchId);
        boolean openNow = computeIsOpenNow(cfg.openingHours(), ZonedDateTime.now(clock.withZone(VN_ZONE)));
        return calculateDeliveryQuote(cfg.lat(), cfg.lng(), cfg.shipping(), openNow, lat, lng, subtotal);
    }

    /** Tính khoảng cách Haversine (km) giữa 2 toạ độ địa lý. */
    public static double haversineKm(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2.0) * Math.sin(dLat / 2.0)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2.0) * Math.sin(dLng / 2.0);
        double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0.0, 1.0 - a)));
        return EARTH_RADIUS_KM * c;
    }

    /** Làm tròn lên 0,1 km (H5.2). */
    public static double roundUpTenthKm(double rawKm) {
        if (rawKm <= 0.0) {
            return 0.0;
        }
        return Math.ceil(rawKm * 10.0 - 1e-9) / 10.0;
    }

    /** Tính báo giá giao hàng theo H5.2. */
    public static DeliveryQuote calculateDeliveryQuote(double branchLat, double branchLng,
                                                       ShippingPolicy shipping, boolean isOpenNow,
                                                       double lat, double lng, long subtotal) {
        double distanceKm = roundUpTenthKm(haversineKm(branchLat, branchLng, lat, lng));
        return calculateDeliveryQuoteForDistance(distanceKm, shipping, isOpenNow, subtotal);
    }

    /** Tính báo giá giao hàng từ khoảng cách đã làm tròn 0,1 km (H5.2). */
    public static DeliveryQuote calculateDeliveryQuoteForDistance(double distanceKm,
                                                                  ShippingPolicy shipping,
                                                                  boolean isOpenNow,
                                                                  long subtotal) {
        if (shipping == null || !shipping.enabled()) {
            return new DeliveryQuote(false, distanceKm, 0L, 0, false, false, "DELIVERY_DISABLED");
        }
        if (distanceKm > shipping.maxRadiusKm()) {
            return new DeliveryQuote(false, distanceKm, 0L, 0, false, false, "OUT_OF_DELIVERY_RANGE");
        }
        DeliveryTier matched = null;
        if (shipping.tiers() != null) {
            List<DeliveryTier> sorted = shipping.tiers().stream()
                    .sorted(Comparator.comparingDouble(DeliveryTier::uptoKm))
                    .toList();
            for (DeliveryTier tier : sorted) {
                if (distanceKm <= tier.uptoKm()) {
                    matched = tier;
                    break;
                }
            }
        }
        if (matched == null) {
            return new DeliveryQuote(false, distanceKm, 0L, 0, false, false, "OUT_OF_DELIVERY_RANGE");
        }
        boolean free = shipping.freeShipThreshold() != null && subtotal >= shipping.freeShipThreshold();
        long fee = free ? 0L : matched.fee();
        int etaMinutes = shipping.etaBaseMinutes() + (int) Math.ceil(distanceKm * shipping.etaPerKmMinutes());
        if (!isOpenNow) {
            return new DeliveryQuote(false, distanceKm, fee, etaMinutes, free, true, "CLOSED");
        }
        return new DeliveryQuote(true, distanceKm, fee, etaMinutes, free, true, null);
    }

    /** Tính trạng thái đang mở cửa theo múi giờ Asia/Ho_Chi_Minh. */
    public static boolean computeIsOpenNow(List<OpeningHours> hours, ZonedDateTime nowVn) {
        if (hours == null || hours.isEmpty()) return false;
        int weekday = nowVn.getDayOfWeek().getValue(); // 1 (Mon) .. 7 (Sun)
        OpeningHours today = hours.stream().filter(h -> h.weekday() == weekday).findFirst().orElse(null);
        if (today == null || today.closed()) return false;
        LocalTime open = LocalTime.parse(today.open());
        LocalTime close = LocalTime.parse(today.close());
        LocalTime nowTime = nowVn.toLocalTime();
        if (!close.isBefore(open)) {
            return !nowTime.isBefore(open) && nowTime.isBefore(close);
        }
        return !nowTime.isBefore(open) || nowTime.isBefore(close);
    }

    /** Sinh danh sách khung giờ nhận (chỉ hôm nay, sau now + leadMinutes, end <= close). */
    public static List<PickupSlot> generatePickupSlots(
            List<OpeningHours> hours,
            PickupConfig pickup,
            ZonedDateTime nowVn,
            LocalDate requestedDate,
            Function<OffsetDateTime, Integer> bookedLookup
    ) {
        LocalDate today = nowVn.toLocalDate();
        if (!requestedDate.equals(today)) {
            return List.of();
        }
        if (pickup == null || pickup.slotMinutes() <= 0 || pickup.maxOrdersPerSlot() <= 0) {
            return List.of();
        }
        int weekday = today.getDayOfWeek().getValue();
        OpeningHours oh = hours.stream().filter(h -> h.weekday() == weekday).findFirst().orElse(null);
        if (oh == null || oh.closed()) {
            return List.of();
        }
        LocalTime openTime = LocalTime.parse(oh.open());
        LocalTime closeTime = LocalTime.parse(oh.close());
        OffsetDateTime openDt = today.atTime(openTime).atZone(VN_ZONE).toOffsetDateTime();
        OffsetDateTime closeDt = today.atTime(closeTime).atZone(VN_ZONE).toOffsetDateTime();
        OffsetDateTime minStart = nowVn.toOffsetDateTime().plusMinutes(pickup.leadMinutes());

        List<PickupSlot> slots = new ArrayList<>();
        OffsetDateTime cursor = openDt;
        while (!cursor.plusMinutes(pickup.slotMinutes()).isAfter(closeDt)) {
            OffsetDateTime slotEnd = cursor.plusMinutes(pickup.slotMinutes());
            if (!cursor.isBefore(minStart)) {
                int booked = bookedLookup == null ? 0 : Math.max(0, bookedLookup.apply(cursor));
                int remaining = Math.max(0, pickup.maxOrdersPerSlot() - booked);
                slots.add(new PickupSlot(cursor, slotEnd, remaining, remaining > 0));
            }
            cursor = slotEnd;
        }
        return slots;
    }

    public List<OpeningHours> parseOpeningHours(String json) {
        return branchConfigCache.parseOpeningHours(json);
    }

    private BranchDto toDto(CachedBranchConfig cfg, ZonedDateTime nowVn) {
        boolean openNow = computeIsOpenNow(cfg.openingHours(), nowVn);
        return new BranchDto(
                cfg.id(), cfg.name(), cfg.address(), cfg.phone(),
                cfg.lat(), cfg.lng(), cfg.openingHours(), openNow,
                cfg.vietQr(), cfg.shipping(), cfg.pickup(), cfg.acceptTimeoutMinutes()
        );
    }

    private Map<String, Object> branchSnapshot(Branch b) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", b.getName());
        map.put("address", b.getAddress());
        map.put("phone", b.getPhone());
        map.put("lat", b.getLat());
        map.put("lng", b.getLng());
        map.put("acceptTimeoutMinutes", b.getAcceptTimeoutMinutes());
        return map;
    }

    private String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            throw ApiException.validation("Không tuần tự hoá được dữ liệu cấu hình");
        }
    }
}
