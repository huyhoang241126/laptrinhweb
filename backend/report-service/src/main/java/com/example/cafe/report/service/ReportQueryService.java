package com.example.cafe.report.service;

import com.cafe.common.error.ApiException;
import com.example.cafe.report.config.CacheConfig;
import com.example.cafe.report.dto.ReportDtos.DailyPoint;
import com.example.cafe.report.dto.ReportDtos.HourlyPoint;
import com.example.cafe.report.dto.ReportDtos.OverviewReport;
import com.example.cafe.report.dto.ReportDtos.ProductStat;
import com.example.cafe.report.dto.ReportDtos.RetentionReport;
import com.example.cafe.report.entity.FactCogsEntity;
import com.example.cafe.report.entity.FactOrderEntity;
import com.example.cafe.report.entity.FactOrderItemEntity;
import com.example.cafe.report.repository.FactCogsRepository;
import com.example.cafe.report.repository.FactOrderItemRepository;
import com.example.cafe.report.repository.FactOrderRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class ReportQueryService {

    private final FactOrderRepository factOrderRepo;
    private final FactOrderItemRepository factOrderItemRepo;
    private final FactCogsRepository factCogsRepo;
    private final int appTier;

    public ReportQueryService(FactOrderRepository factOrderRepo,
                              FactOrderItemRepository factOrderItemRepo,
                              FactCogsRepository factCogsRepo,
                              @Value("${app.tier:1}") int appTier) {
        this.factOrderRepo = factOrderRepo;
        this.factOrderItemRepo = factOrderItemRepo;
        this.factCogsRepo = factCogsRepo;
        this.appTier = appTier;
    }

    @Cacheable(
            cacheNames = CacheConfig.REPORT_OVERVIEW_CACHE,
            key = "#from.toString() + ':' + #to.toString() + ':' + #includeFinance"
    )
    public OverviewReport getOverview(LocalDate from, LocalDate to, boolean includeFinance) {
        validateRange(from, to);
        List<FactOrderEntity> orders = factOrderRepo.findCompletedInRange(from, to);

        long revenue = 0L;
        long discountTotal = 0L;
        long refundTotal = 0L;
        Map<String, Long> byChannel = new LinkedHashMap<>();
        Map<String, Long> byPaymentMethod = new LinkedHashMap<>();

        for (FactOrderEntity order : orders) {
            long net = order.getTotal() - order.getRefundedTotal();
            revenue += net;
            discountTotal += order.getVoucherDiscount() + order.getPointsDiscount();
            refundTotal += order.getRefundedTotal();

            String ch = (order.getChannel() == null || order.getChannel().isBlank()) ? "UNKNOWN" : order.getChannel();
            byChannel.merge(ch, net, Long::sum);

            String pm = (order.getPaymentMethod() == null || order.getPaymentMethod().isBlank()) ? "UNKNOWN" : order.getPaymentMethod();
            byPaymentMethod.merge(pm, net, Long::sum);
        }

        long orderCount = orders.size();
        long avgOrderValue = orderCount == 0 ? 0L : revenue / orderCount;

        Long cogs = null;
        Long grossProfit = null;
        Double grossMarginPct = null;

        if (includeFinance && !orders.isEmpty()) {
            List<Long> orderIds = orders.stream().map(FactOrderEntity::getOrderId).toList();
            List<FactCogsEntity> cogsRows = factCogsRepo.findByOrderIdIn(orderIds);
            if (!cogsRows.isEmpty()) {
                long cogsSum = cogsRows.stream().mapToLong(FactCogsEntity::getCost).sum();
                cogs = cogsSum;
                grossProfit = revenue - cogsSum;
                grossMarginPct = revenue == 0L ? 0.0 : roundTwoDecimals(((double) grossProfit * 100.0) / revenue);
            }
        }

        return new OverviewReport(
                from,
                to,
                revenue,
                orderCount,
                avgOrderValue,
                discountTotal,
                refundTotal,
                byChannel,
                byPaymentMethod,
                cogs,
                grossProfit,
                grossMarginPct
        );
    }

    public List<DailyPoint> getDailyRevenue(LocalDate from, LocalDate to) {
        validateRange(from, to);
        List<FactOrderEntity> orders = factOrderRepo.findCompletedInRange(from, to);

        Map<LocalDate, long[]> buckets = new LinkedHashMap<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            buckets.put(d, new long[]{0L, 0L});
        }

        for (FactOrderEntity o : orders) {
            if (o.getOrderDate() == null) {
                continue;
            }
            long[] bucket = buckets.get(o.getOrderDate());
            if (bucket != null) {
                bucket[0] += (o.getTotal() - o.getRefundedTotal());
                bucket[1] += 1L;
            }
        }

        List<DailyPoint> result = new ArrayList<>(buckets.size());
        for (Map.Entry<LocalDate, long[]> e : buckets.entrySet()) {
            result.add(new DailyPoint(e.getKey(), e.getValue()[0], e.getValue()[1]));
        }
        return result;
    }

    public List<HourlyPoint> getHourlyRevenue(LocalDate from, LocalDate to) {
        validateRange(from, to);
        List<FactOrderEntity> orders = factOrderRepo.findCompletedInRange(from, to);

        long[] revenues = new long[24];
        long[] counts = new long[24];

        for (FactOrderEntity o : orders) {
            Integer hour = o.getOrderHour();
            if (hour != null && hour >= 0 && hour < 24) {
                revenues[hour] += (o.getTotal() - o.getRefundedTotal());
                counts[hour] += 1L;
            }
        }

        List<HourlyPoint> result = new ArrayList<>(24);
        for (int h = 0; h < 24; h++) {
            result.add(new HourlyPoint(h, revenues[h], counts[h]));
        }
        return result;
    }

    public List<ProductStat> getProductStats(LocalDate from, LocalDate to, String sort, int limit) {
        validateRange(from, to);
        List<FactOrderEntity> orders = factOrderRepo.findCompletedInRange(from, to);
        if (orders.isEmpty()) {
            return List.of();
        }
        List<Long> orderIds = orders.stream().map(FactOrderEntity::getOrderId).toList();
        List<FactOrderItemEntity> items = factOrderItemRepo.findByOrderIdIn(orderIds);

        Map<Long, ProductAcc> map = new HashMap<>();
        for (FactOrderItemEntity item : items) {
            ProductAcc acc = map.computeIfAbsent(item.getProductId(), id -> new ProductAcc(id, item.getProductName()));
            if (item.getProductName() != null && !item.getProductName().isBlank()) {
                acc.name = item.getProductName();
            }
            acc.quantity += item.getQuantity();
            acc.revenue += item.getLineTotal();
        }

        boolean slow = "slow".equalsIgnoreCase(sort);
        Comparator<ProductStat> cmp = slow
                ? Comparator.comparingLong(ProductStat::quantity)
                .thenComparingLong(ProductStat::revenue)
                .thenComparingLong(ProductStat::productId)
                : Comparator.comparingLong(ProductStat::quantity).reversed()
                .thenComparing(Comparator.comparingLong(ProductStat::revenue).reversed())
                .thenComparingLong(ProductStat::productId);

        int safeLimit = Math.max(1, Math.min(limit, 100));
        return map.values().stream()
                .map(a -> new ProductStat(a.productId, a.name == null ? "" : a.name, a.quantity, a.revenue))
                .sorted(cmp)
                .limit(safeLimit)
                .toList();
    }

    public RetentionReport getRetention(LocalDate from, LocalDate to) {
        if (appTier < 2) {
            throw ApiException.featureUnavailable("Báo cáo giữ chân khách hàng yêu cầu tầng 2 trở lên");
        }
        validateRange(from, to);
        List<FactOrderEntity> orders = factOrderRepo.findCompletedInRange(from, to);
        Set<Long> customerIds = orders.stream()
                .map(FactOrderEntity::getCustomerId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        if (customerIds.isEmpty()) {
            return new RetentionReport(from, to, 0L, 0L, 0.0);
        }

        List<Object[]> firstDates = factOrderRepo.findFirstCompletedDateByCustomers(customerIds);
        long newCustomers = 0L;
        long returningCustomers = 0L;
        for (Object[] row : firstDates) {
            LocalDate firstDate = (LocalDate) row[1];
            if (firstDate != null && firstDate.isBefore(from)) {
                returningCustomers++;
            } else {
                newCustomers++;
            }
        }

        long total = newCustomers + returningCustomers;
        double rate = total == 0L ? 0.0 : roundTwoDecimals(((double) returningCustomers * 100.0) / total);
        return new RetentionReport(from, to, newCustomers, returningCustomers, rate);
    }

    public byte[] exportCsv(String type, LocalDate from, LocalDate to) {
        validateRange(from, to);
        if (type == null || type.isBlank()) {
            throw ApiException.validation("Thiếu tham số type (daily|hourly|products)");
        }
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF'); // UTF-8 BOM
        switch (type.toLowerCase()) {
            case "daily" -> {
                sb.append("date,revenue,orderCount\n");
                for (DailyPoint p : getDailyRevenue(from, to)) {
                    sb.append(p.date()).append(',')
                            .append(p.revenue()).append(',')
                            .append(p.orderCount()).append('\n');
                }
            }
            case "hourly" -> {
                sb.append("hour,revenue,orderCount\n");
                for (HourlyPoint p : getHourlyRevenue(from, to)) {
                    sb.append(p.hour()).append(',')
                            .append(p.revenue()).append(',')
                            .append(p.orderCount()).append('\n');
                }
            }
            case "products" -> {
                sb.append("productId,productName,quantity,revenue\n");
                for (ProductStat p : getProductStats(from, to, "top", 100)) {
                    sb.append(p.productId()).append(',')
                            .append(csvEscape(p.productName())).append(',')
                            .append(p.quantity()).append(',')
                            .append(p.revenue()).append('\n');
                }
            }
            default -> throw ApiException.validation("Loại xuất báo cáo không hợp lệ: " + type);
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw ApiException.validation("Thiếu tham số ngày from hoặc to");
        }
        if (from.isAfter(to)) {
            throw ApiException.validation("Ngày bắt đầu không được lớn hơn ngày kết thúc");
        }
    }

    private static double roundTwoDecimals(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static String csvEscape(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private static final class ProductAcc {
        final long productId;
        String name;
        long quantity;
        long revenue;

        ProductAcc(long productId, String name) {
            this.productId = productId;
            this.name = name;
        }
    }
}
