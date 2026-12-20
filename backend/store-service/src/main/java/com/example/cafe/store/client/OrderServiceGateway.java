package com.example.cafe.store.client;

import com.cafe.common.error.ApiException;
import com.example.cafe.store.dto.StoreDtos.PickupSlotLoad;
import com.example.cafe.store.dto.StoreDtos.ReassignTableRequest;
import com.example.cafe.store.dto.StoreDtos.TableOrderSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Lớp bọc gọi order-service qua Feign với fallback theo B11.3:
 * - reassignTable: không fallback, lỗi -> 503 SERVICE_UNAVAILABLE (rollback).
 * - getTableSummariesStrict (dùng cho release): không fallback, lỗi -> 503 SERVICE_UNAVAILABLE.
 * - getTableSummariesWithFallback (dùng cho GET sơ đồ bàn): fallback cache bộ nhớ 5 phút hoặc amountDue=0 + WARN.
 * - getPickupLoadWithFallback: fallback danh sách rỗng + WARN.
 */
@Component
public class OrderServiceGateway {
    private static final Logger log = LoggerFactory.getLogger(OrderServiceGateway.class);
    private static final Duration SUMMARY_CACHE_TTL = Duration.ofMinutes(5);

    private record CachedSummary(TableOrderSummary value, Instant expiresAt) {}

    private final OrderClient orderClient;
    private final Clock clock;
    private final ConcurrentHashMap<Long, CachedSummary> summaryCache = new ConcurrentHashMap<>();

    public OrderServiceGateway(OrderClient orderClient, Clock clock) {
        this.orderClient = orderClient;
        this.clock = clock;
    }

    public void reassignTable(Long fromTableId, Long toTableId, String toTableName) {
        try {
            orderClient.reassignTable(new ReassignTableRequest(fromTableId, toTableId, toTableName));
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Failed to reassign table orders {} -> {}: {}", fromTableId, toTableId, ex.getMessage());
            throw ApiException.serviceUnavailable("Không thể kết nối order-service để chuyển đơn của bàn");
        }
    }

    public Map<Long, TableOrderSummary> getTableSummariesStrict(Collection<Long> tableIds) {
        if (tableIds == null || tableIds.isEmpty()) {
            return Map.of();
        }
        String csv = toCsv(tableIds);
        try {
            List<TableOrderSummary> list = orderClient.getTableSummaries(csv);
            return cacheAndIndex(list);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Failed to fetch table summaries (strict) for [{}]: {}", csv, ex.getMessage());
            throw ApiException.serviceUnavailable("Không thể kết nối order-service để kiểm tra đơn của bàn");
        }
    }

    public Map<Long, TableOrderSummary> getTableSummariesWithFallback(Collection<Long> tableIds) {
        if (tableIds == null || tableIds.isEmpty()) {
            return Map.of();
        }
        String csv = toCsv(tableIds);
        try {
            List<TableOrderSummary> list = orderClient.getTableSummaries(csv);
            return cacheAndIndex(list);
        } catch (Exception ex) {
            log.warn("order-service table-summaries unavailable for [{}], falling back to 5m cache/default: {}",
                    csv, ex.getMessage());
            Instant now = Instant.now(clock);
            Map<Long, TableOrderSummary> fallback = new HashMap<>();
            for (Long id : tableIds) {
                CachedSummary cached = summaryCache.get(id);
                if (cached != null && now.isBefore(cached.expiresAt())) {
                    fallback.put(id, cached.value());
                } else {
                    fallback.put(id, new TableOrderSummary(id, List.of(), 0, 0, 0L));
                }
            }
            return fallback;
        }
    }

    public List<PickupSlotLoad> getPickupLoadWithFallback(long branchId, String date) {
        try {
            List<PickupSlotLoad> res = orderClient.getPickupLoad(branchId, date);
            return res == null ? List.of() : res;
        } catch (Exception ex) {
            log.warn("order-service pickup-load unavailable for branch={} date={}, falling back to empty list: {}",
                    branchId, date, ex.getMessage());
            return List.of();
        }
    }

    private Map<Long, TableOrderSummary> cacheAndIndex(List<TableOrderSummary> list) {
        Instant expiresAt = Instant.now(clock).plus(SUMMARY_CACHE_TTL);
        Map<Long, TableOrderSummary> result = new HashMap<>();
        if (list != null) {
            for (TableOrderSummary s : list) {
                if (s != null && s.tableId() != null) {
                    result.put(s.tableId(), s);
                    summaryCache.put(s.tableId(), new CachedSummary(s, expiresAt));
                }
            }
        }
        return result;
    }

    private String toCsv(Collection<Long> ids) {
        return ids.stream().distinct().map(String::valueOf).collect(Collectors.joining(","));
    }
}
