package com.example.cafe.report;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.cafe.common.util.TimeUtil;
import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.example.cafe.report.config.EurekaMetadataConfig;
import com.example.cafe.report.dto.ReportDtos.DailyPoint;
import com.example.cafe.report.dto.ReportDtos.HourlyPoint;
import com.example.cafe.report.dto.ReportDtos.OverviewReport;
import com.example.cafe.report.dto.ReportDtos.ProductStat;
import com.example.cafe.report.dto.ReportDtos.RetentionReport;
import com.example.cafe.report.entity.FactOrderEntity;
import com.example.cafe.report.repository.AuditLogRepository;
import com.example.cafe.report.repository.FactCogsRepository;
import com.example.cafe.report.repository.FactOrderItemRepository;
import com.example.cafe.report.repository.FactOrderRepository;
import com.example.cafe.report.repository.FactPaymentRepository;
import com.example.cafe.report.repository.ProcessedEventRepository;
import com.example.cafe.report.service.AuditLogService;
import com.example.cafe.report.service.ReportIngestionService;
import com.example.cafe.report.service.ReportQueryService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.TestPropertySource;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:report_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class ReportAggregationTest {

    @Autowired
    private FactOrderRepository factOrderRepo;

    @Autowired
    private FactOrderItemRepository factOrderItemRepo;

    @Autowired
    private FactPaymentRepository factPaymentRepo;

    @Autowired
    private FactCogsRepository factCogsRepo;

    @Autowired
    private AuditLogRepository auditLogRepo;

    @Autowired
    private ProcessedEventRepository processedEventRepo;

    private ObjectMapper objectMapper;
    private Clock clock;
    private ReportIngestionService ingestionService;
    private ReportQueryService tier1QueryService;
    private ReportQueryService tier2QueryService;
    private AuditLogService tier1AuditService;
    private AuditLogService tier2AuditService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        clock = Clock.fixed(Instant.parse("2026-12-20T03:00:00Z"), TimeUtil.VN_ZONE);

        ingestionService = new ReportIngestionService(
                factOrderRepo, factOrderItemRepo, factPaymentRepo, factCogsRepo,
                auditLogRepo, processedEventRepo, objectMapper, clock
        );
        tier1QueryService = new ReportQueryService(factOrderRepo, factOrderItemRepo, factCogsRepo, 1);
        tier2QueryService = new ReportQueryService(factOrderRepo, factOrderItemRepo, factCogsRepo, 2);
        tier1AuditService = new AuditLogService(auditLogRepo, objectMapper, 1);
        tier2AuditService = new AuditLogService(auditLogRepo, objectMapper, 2);
    }

    @Test
    void paymentCompletedBeforeOrderCreated_isUpsertedAndIdempotent() throws Exception {
        OffsetDateTime paidAt = OffsetDateTime.parse("2026-12-20T09:15:00+07:00");
        OffsetDateTime createdAt = OffsetDateTime.parse("2026-12-20T09:10:00+07:00");
        OffsetDateTime completedAt = OffsetDateTime.parse("2026-12-20T09:20:00+07:00");

        // 1. PAYMENT_COMPLETED arrives BEFORE ORDER_CREATED
        EventEnvelope<EventPayloads.PaymentCompletedPayload> paymentEvent = new EventEnvelope<>(
                "evt-pay-1", EventPayloads.PAYMENT_COMPLETED, 1, paidAt, "trace-1", "payment-service",
                new EventPayloads.PaymentCompletedPayload(501L, 101L, 85_000L, "VIETQR", 10L, 1L, 1L, paidAt)
        );
        String paymentJson = objectMapper.writeValueAsString(paymentEvent);
        ingestionService.handlePaymentEventMessage(paymentJson);
        // Replay same eventId -> must be ignored idempotently
        ingestionService.handlePaymentEventMessage(paymentJson);

        FactOrderEntity afterPayment = factOrderRepo.findById(101L).orElseThrow();
        assertThat(afterPayment.getPaymentMethod()).isEqualTo("VIETQR");
        assertThat(afterPayment.getPaymentStatus()).isEqualTo("PAID");
        assertThat(factPaymentRepo.findById(501L)).isPresent();

        // 2. ORDER_CREATED arrives later with UNPAID & null paymentMethod
        Map<String, Object> orderPayload = Map.ofEntries(
                Map.entry("id", 101L),
                Map.entry("code", "MC-261220-0001"),
                Map.entry("branchId", 1L),
                Map.entry("channel", "QR_TABLE"),
                Map.entry("status", "CONFIRMED"),
                Map.entry("paymentStatus", "UNPAID"),
                Map.entry("customerId", 2001L),
                Map.entry("subtotal", 100_000L),
                Map.entry("voucherDiscount", 10_000L),
                Map.entry("pointsDiscount", 5_000L),
                Map.entry("deliveryFee", 0L),
                Map.entry("total", 85_000L),
                Map.entry("refundedTotal", 0L),
                Map.entry("createdAt", createdAt.toString()),
                Map.entry("updatedAt", createdAt.toString()),
                Map.entry("items", List.of(
                        Map.of("productId", 11L, "productName", "Cà phê sữa", "quantity", 2, "lineTotal", 60_000L),
                        Map.of("productId", 12L, "productName", "Trà đào", "quantity", 1, "lineTotal", 40_000L)
                ))
        );
        EventEnvelope<Map<String, Object>> orderEvent = new EventEnvelope<>(
                "evt-ord-1", EventPayloads.ORDER_CREATED, 1, createdAt, "trace-1", "order-service", orderPayload
        );
        String orderJson = objectMapper.writeValueAsString(orderEvent);
        ingestionService.handleOrderEventMessage(orderJson);
        ingestionService.handleOrderEventMessage(orderJson); // idempotent replay

        FactOrderEntity afterOrder = factOrderRepo.findById(101L).orElseThrow();
        assertThat(afterOrder.getOrderCode()).isEqualTo("MC-261220-0001");
        assertThat(afterOrder.getChannel()).isEqualTo("QR_TABLE");
        assertThat(afterOrder.getPaymentMethod()).isEqualTo("VIETQR"); // preserved!
        assertThat(afterOrder.getPaymentStatus()).isEqualTo("PAID");   // not downgraded!
        assertThat(afterOrder.getTotal()).isEqualTo(85_000L);
        assertThat(factOrderItemRepo.findByOrderId(101L)).hasSize(2);

        // 3. ORDER_STATUS_CHANGED -> COMPLETED at 09:20+07:00
        EventEnvelope<EventPayloads.OrderStatusChangedPayload> statusEvent = new EventEnvelope<>(
                "evt-st-1", EventPayloads.ORDER_STATUS_CHANGED, 1, completedAt, "trace-1", "order-service",
                new EventPayloads.OrderStatusChangedPayload(
                        101L, "MC-261220-0001", "READY", "COMPLETED", "PAID", 2001L, null, 5L, null, null, completedAt
                )
        );
        ingestionService.handleOrderEventMessage(objectMapper.writeValueAsString(statusEvent));

        FactOrderEntity completed = factOrderRepo.findById(101L).orElseThrow();
        assertThat(completed.getStatus()).isEqualTo("COMPLETED");
        assertThat(completed.getOrderDate()).isEqualTo(LocalDate.of(2026, 12, 20));
        assertThat(completed.getOrderHour()).isEqualTo(9);
    }

    @Test
    void revenueSubtractsRefunds_hourlyHas24Buckets_andFinanceFieldsHiddenWithoutPermission() throws Exception {
        LocalDate day = LocalDate.of(2026, 12, 20);

        // Order 1: 100,000 total, 20,000 refunded -> net 80,000 at hour 8
        ingestCompletedOrder(1L, "MC-01", "POS", "CASH", 1001L,
                110_000L, 10_000L, 0L, 100_000L,
                OffsetDateTime.parse("2026-12-20T08:30:00+07:00"),
                List.of(Map.of("productId", 1L, "productName", "Bạc xỉu", "quantity", 2, "lineTotal", 110_000L)));
        // Refund 20,000 on order 1
        EventEnvelope<EventPayloads.RefundEventPayload> refundEvent = new EventEnvelope<>(
                "evt-ref-1", EventPayloads.REFUND_PROCESSED, 1,
                OffsetDateTime.parse("2026-12-20T08:45:00+07:00"), "tr", "payment-service",
                new EventPayloads.RefundEventPayload(901L, 1L, "MC-01", 20_000L, "CASH", "COMPLETED", false, 1001L,
                        OffsetDateTime.parse("2026-12-20T08:45:00+07:00"))
        );
        ingestionService.handlePaymentEventMessage(objectMapper.writeValueAsString(refundEvent));

        // Order 2: 50,000 total, 0 refunded -> net 50,000 at hour 14
        ingestCompletedOrder(2L, "MC-02", "QR_TABLE", "VIETQR", null,
                55_000L, 0L, 5_000L, 50_000L,
                OffsetDateTime.parse("2026-12-20T14:05:00+07:00"),
                List.of(Map.of("productId", 2L, "productName", "Matcha, đá", "quantity", 1, "lineTotal", 55_000L)));

        // Inventory COGS for order 1 & 2 (total cost = 50,000)
        EventEnvelope<EventPayloads.InventoryConsumedPayload> cogsEvent = new EventEnvelope<>(
                "evt-inv-1", EventPayloads.CONSUMED, 1,
                OffsetDateTime.parse("2026-12-20T08:31:00+07:00"), "tr", "inventory-service",
                new EventPayloads.InventoryConsumedPayload(1L, 35_000L, List.of(new EventPayloads.ItemCost(1L, 35_000L)))
        );
        EventEnvelope<EventPayloads.InventoryConsumedPayload> cogsEvent2 = new EventEnvelope<>(
                "evt-inv-2", EventPayloads.CONSUMED, 1,
                OffsetDateTime.parse("2026-12-20T14:06:00+07:00"), "tr", "inventory-service",
                new EventPayloads.InventoryConsumedPayload(2L, 15_000L, List.of(new EventPayloads.ItemCost(2L, 15_000L)))
        );
        ingestionService.handleInventoryEventMessage(objectMapper.writeValueAsString(cogsEvent));
        ingestionService.handleInventoryEventMessage(objectMapper.writeValueAsString(cogsEvent2));

        // 1. Without REPORT_FINANCE -> cogs/grossProfit/grossMarginPct must be null (no 403!)
        OverviewReport withoutFinance = tier1QueryService.getOverview(day, day, false);
        assertThat(withoutFinance.revenue()).isEqualTo(130_000L); // (100k - 20k) + 50k
        assertThat(withoutFinance.orderCount()).isEqualTo(2L);
        assertThat(withoutFinance.avgOrderValue()).isEqualTo(65_000L);
        assertThat(withoutFinance.discountTotal()).isEqualTo(15_000L);
        assertThat(withoutFinance.refundTotal()).isEqualTo(20_000L);
        assertThat(withoutFinance.byChannel()).containsEntry("POS", 80_000L).containsEntry("QR_TABLE", 50_000L);
        assertThat(withoutFinance.byPaymentMethod()).containsEntry("CASH", 80_000L).containsEntry("VIETQR", 50_000L);
        assertThat(withoutFinance.cogs()).isNull();
        assertThat(withoutFinance.grossProfit()).isNull();
        assertThat(withoutFinance.grossMarginPct()).isNull();

        // 2. With REPORT_FINANCE -> cogs/grossProfit/grossMarginPct populated
        OverviewReport withFinance = tier2QueryService.getOverview(day, day, true);
        assertThat(withFinance.cogs()).isEqualTo(50_000L);
        assertThat(withFinance.grossProfit()).isEqualTo(80_000L);
        assertThat(withFinance.grossMarginPct()).isEqualTo(61.54);

        // 3. Hourly revenue ALWAYS has 24 buckets (0..23)
        List<HourlyPoint> hourly = tier1QueryService.getHourlyRevenue(day, day);
        assertThat(hourly).hasSize(24);
        assertThat(hourly.get(0)).isEqualTo(new HourlyPoint(0, 0L, 0L));
        assertThat(hourly.get(8)).isEqualTo(new HourlyPoint(8, 80_000L, 1L));
        assertThat(hourly.get(14)).isEqualTo(new HourlyPoint(14, 50_000L, 1L));
        assertThat(hourly.get(23)).isEqualTo(new HourlyPoint(23, 0L, 0L));

        // 4. Daily revenue fills date range
        List<DailyPoint> daily = tier1QueryService.getDailyRevenue(day.minusDays(1), day);
        assertThat(daily).hasSize(2);
        assertThat(daily.get(0)).isEqualTo(new DailyPoint(day.minusDays(1), 0L, 0L));
        assertThat(daily.get(1)).isEqualTo(new DailyPoint(day, 130_000L, 2L));

        // 5. Products top & slow
        List<ProductStat> top = tier1QueryService.getProductStats(day, day, "top", 10);
        assertThat(top).extracting(ProductStat::productId).containsExactly(1L, 2L);
        List<ProductStat> slow = tier1QueryService.getProductStats(day, day, "slow", 10);
        assertThat(slow).extracting(ProductStat::productId).containsExactly(2L, 1L);

        // 6. CSV export starts with UTF-8 BOM (EF BB BF) and escapes commas
        byte[] csvBytes = tier1QueryService.exportCsv("products", day, day);
        assertThat(csvBytes.length).isGreaterThan(3);
        assertThat(csvBytes[0]).isEqualTo((byte) 0xEF);
        assertThat(csvBytes[1]).isEqualTo((byte) 0xBB);
        assertThat(csvBytes[2]).isEqualTo((byte) 0xBF);
        String csvText = new String(csvBytes, StandardCharsets.UTF_8);
        assertThat(csvText).startsWith("\uFEFFproductId,productName,quantity,revenue\n");
        assertThat(csvText).contains("\"Matcha, đá\"");
    }

    @Test
    void retentionAndAuditGatedByTier2_andRebuildPreservesAuditLog() throws Exception {
        LocalDate d1 = LocalDate.of(2026, 12, 10);
        LocalDate d2 = LocalDate.of(2026, 12, 20);

        // Customer 1001 ordered on d1 and d2 (returning in [d2, d2])
        // Customer 1002 ordered only on d2 (new in [d2, d2])
        // Guest order (customerId = null) on d2 must be excluded from retention
        ingestCompletedOrder(10L, "MC-10", "POS", "CASH", 1001L, 40_000L, 0L, 0L, 40_000L,
                OffsetDateTime.parse("2026-12-10T10:00:00+07:00"), List.of());
        ingestCompletedOrder(11L, "MC-11", "POS", "CASH", 1001L, 45_000L, 0L, 0L, 45_000L,
                OffsetDateTime.parse("2026-12-20T10:00:00+07:00"), List.of());
        ingestCompletedOrder(12L, "MC-12", "POS", "CASH", 1002L, 50_000L, 0L, 0L, 50_000L,
                OffsetDateTime.parse("2026-12-20T11:00:00+07:00"), List.of());
        ingestCompletedOrder(13L, "MC-13", "QR_TABLE", "VIETQR", null, 30_000L, 0L, 0L, 30_000L,
                OffsetDateTime.parse("2026-12-20T12:00:00+07:00"), List.of());

        // Tier 1 -> 503 FEATURE_UNAVAILABLE
        assertThatThrownBy(() -> tier1QueryService.getRetention(d2, d2))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo(ErrorCode.FEATURE_UNAVAILABLE);

        // Tier 2 -> 1 new, 1 returning, 50.0%
        RetentionReport retention = tier2QueryService.getRetention(d2, d2);
        assertThat(retention.newCustomers()).isEqualTo(1L);
        assertThat(retention.returningCustomers()).isEqualTo(1L);
        assertThat(retention.returningRate()).isEqualTo(50.0);

        // Audit log ingestion + tier gating
        EventEnvelope<EventPayloads.AuditEventPayload> auditEvent = new EventEnvelope<>(
                "evt-aud-1", EventPayloads.AUDIT_RECORDED, 1,
                OffsetDateTime.parse("2026-12-20T12:05:00+07:00"), "trace-aud", "product-service",
                new EventPayloads.AuditEventPayload(
                        1L, "Chủ quán", "OWNER", "PRICE_CHANGE", "PRODUCT", "11",
                        Map.of("basePrice", 29000), Map.of("basePrice", 32000),
                        "Điều chỉnh giá", "trace-aud", OffsetDateTime.parse("2026-12-20T12:05:00+07:00")
                )
        );
        ingestionService.handleAuditEventMessage(objectMapper.writeValueAsString(auditEvent));

        assertThatThrownBy(() -> tier1AuditService.search(null, null, null, null, null, 0, 20))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo(ErrorCode.FEATURE_UNAVAILABLE);

        var page = tier2AuditService.search("PRICE_CHANGE", 1L, "PRODUCT", null, null, 0, 20);
        assertThat(page.totalElements()).isEqualTo(1L);
        assertThat(page.content().get(0).after().get("basePrice").asInt()).isEqualTo(32000);

        // Rebuild clears fact_* and processed_event, but preserves audit_log!
        ingestionService.rebuildFacts();
        assertThat(factOrderRepo.count()).isZero();
        assertThat(processedEventRepo.count()).isZero();
        assertThat(auditLogRepo.count()).isEqualTo(1L);

        // Eureka metadata features by tier
        assertThat(EurekaMetadataConfig.featuresForTier(1)).isEqualTo("reports");
        assertThat(EurekaMetadataConfig.featuresForTier(2)).isEqualTo("reports,finance,audit");
    }

    private void ingestCompletedOrder(long orderId, String code, String channel, String paymentMethod,
                                      Long customerId, long subtotal, long voucherDiscount, long pointsDiscount,
                                      long total, OffsetDateTime completedAt, List<Map<String, Object>> items) throws Exception {
        Map<String, Object> payload = new java.util.HashMap<>();
        payload.put("id", orderId);
        payload.put("code", code);
        payload.put("branchId", 1L);
        payload.put("channel", channel);
        payload.put("paymentMethod", paymentMethod);
        payload.put("status", "COMPLETED");
        payload.put("paymentStatus", "PAID");
        payload.put("customerId", customerId);
        payload.put("subtotal", subtotal);
        payload.put("voucherDiscount", voucherDiscount);
        payload.put("pointsDiscount", pointsDiscount);
        payload.put("deliveryFee", 0L);
        payload.put("total", total);
        payload.put("refundedTotal", 0L);
        payload.put("completedAt", completedAt.toString());
        payload.put("updatedAt", completedAt.toString());
        payload.put("items", items);

        EventEnvelope<Map<String, Object>> env = new EventEnvelope<>(
                "evt-ord-" + orderId, EventPayloads.ORDER_CREATED, 1, completedAt, "tr-" + orderId, "order-service", payload
        );
        ingestionService.handleOrderEventMessage(objectMapper.writeValueAsString(env));
    }
}
