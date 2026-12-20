package com.example.cafe.order.service;

import com.cafe.common.util.TimeUtil;
import com.example.cafe.order.config.EurekaMetadataConfig;
import com.example.cafe.order.dto.OrderDtos.*;
import com.example.cafe.order.entity.OrderCodeSeqEntity;
import com.example.cafe.order.entity.OrderEntity;
import com.example.cafe.order.repository.OrderCodeSeqRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * U7: Kiểm thử mã đơn MC-yyMMdd-NNNN đặt lại theo ngày múi giờ +07:00 (không theo UTC)
 * và đầu ra JSON OffsetDateTime có +07:00.
 */
class OrderTimeAndCodeTest {

    @Test
    void orderCodeResetsAtVietnamMidnightNotUtc() {
        Map<LocalDate, OrderCodeSeqEntity> store = new HashMap<>();
        OrderCodeSeqRepository repo = Mockito.mock(OrderCodeSeqRepository.class);
        when(repo.findByDateForUpdate(any(LocalDate.class))).thenAnswer(inv -> {
            LocalDate d = inv.getArgument(0);
            return Optional.ofNullable(store.get(d));
        });
        when(repo.save(any(OrderCodeSeqEntity.class))).thenAnswer(inv -> {
            OrderCodeSeqEntity e = inv.getArgument(0);
            store.put(e.getSeqDate(), e);
            return e;
        });

        // 2026-05-01T16:59:59Z = 2026-05-01T23:59:59+07:00 (ngày 01/05 giờ VN)
        Clock beforeVnMidnight = Clock.fixed(Instant.parse("2026-05-01T16:59:59Z"), TimeUtil.VN_ZONE);
        OrderCodeGenerator gen1 = new OrderCodeGenerator(repo, beforeVnMidnight);
        assertEquals("MC-260501-0001", gen1.nextCode());
        assertEquals("MC-260501-0002", gen1.nextCode());

        // 2026-05-01T17:00:01Z = 2026-05-02T00:00:01+07:00 (VẪN là ngày 01/05 theo UTC nhưng đã là 02/05 theo VN!)
        Clock afterVnMidnight = Clock.fixed(Instant.parse("2026-05-01T17:00:01Z"), TimeUtil.VN_ZONE);
        OrderCodeGenerator gen2 = new OrderCodeGenerator(repo, afterVnMidnight);
        assertEquals("MC-260502-0001", gen2.nextCode());
        assertEquals("MC-260502-0002", gen2.nextCode());
    }

    @Test
    void orderDtoJsonSerializesOffsetDateTimeWithPlus0700() throws Exception {
        ObjectMapper om = new ObjectMapper();
        om.registerModule(new JavaTimeModule());
        om.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        Instant utcInstant = Instant.parse("2026-05-01T17:05:00Z"); // 2026-05-02T00:05:00+07:00
        Clock clock = Clock.fixed(utcInstant, TimeUtil.VN_ZONE);
        OrderMapper mapper = new OrderMapper(om, clock, 8);

        OrderEntity order = new OrderEntity();
        order.setId(10L);
        order.setCode("MC-260502-0001");
        order.setBranchId(1L);
        order.setChannel(OrderChannel.PICKUP);
        order.setServiceType(ServiceType.TAKE_AWAY);
        order.setStatus(OrderStatus.PENDING);
        order.setPaymentStatus(PaymentStatus.UNPAID);
        order.setCustomerName("An");
        order.setPickupAt(utcInstant.plusSeconds(1800));
        order.setCreatedAt(utcInstant);
        order.setUpdatedAt(utcInstant);

        OrderDto dto = mapper.toDto(order);
        String json = om.writeValueAsString(dto);

        assertTrue(json.contains("\"createdAt\":\"2026-05-02T00:05:00+07:00\""),
                "Expected +07:00 offset in JSON but got: " + json);
        assertTrue(json.contains("\"pickupAt\":\"2026-05-02T00:35:00+07:00\""),
                "Expected +07:00 offset for pickupAt in JSON but got: " + json);
    }

    @Test
    void eurekaFeaturesMatchAppTier() {
        assertEquals("kds", EurekaMetadataConfig.featuresForTier(1));
        assertEquals("kds,delivery", EurekaMetadataConfig.featuresForTier(2));
        assertEquals("kds,delivery,groupOrder", EurekaMetadataConfig.featuresForTier(3));
    }
}
