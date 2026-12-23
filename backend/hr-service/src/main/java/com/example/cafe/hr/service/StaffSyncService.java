package com.example.cafe.hr.service;

import com.cafe.events.EventEnvelope;
import com.cafe.events.EventPayloads;
import com.example.cafe.hr.client.UserClient;
import com.example.cafe.hr.entity.ProcessedEventEntity;
import com.example.cafe.hr.entity.ProcessedEventId;
import com.example.cafe.hr.entity.StaffProfileEntity;
import com.example.cafe.hr.repository.ProcessedEventRepository;
import com.example.cafe.hr.repository.StaffProfileRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
public class StaffSyncService {
    private static final Logger log = LoggerFactory.getLogger(StaffSyncService.class);
    public static final String USER_EVENTS_CONSUMER = "hr-service:user.events";

    private final UserClient userClient;
    private final StaffProfileRepository staffRepo;
    private final ProcessedEventRepository processedRepo;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public StaffSyncService(UserClient userClient,
                            StaffProfileRepository staffRepo,
                            ProcessedEventRepository processedRepo,
                            ObjectMapper objectMapper,
                            Clock clock) {
        this.userClient = userClient;
        this.staffRepo = staffRepo;
        this.processedRepo = processedRepo;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public void syncAllFromUserService() {
        List<UserClient.UserStaffDto> staffList;
        try {
            staffList = userClient.listStaff();
        } catch (Exception e) {
            log.warn("Could not sync staff profiles from user-service on startup: {}", e.getMessage());
            return;
        }
        if (staffList == null || staffList.isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        for (UserClient.UserStaffDto dto : staffList) {
            upsertProfile(dto.id(), dto.fullName(), dto.role(), dto.phone(), dto.hourlyRate(), dto.active(), now);
        }
        log.info("Synced {} staff profiles from user-service", staffList.size());
    }

    @Transactional
    public void handleUserEventMessage(String message) throws Exception {
        if (message == null || message.isBlank()) {
            return;
        }
        JsonNode root = objectMapper.readTree(message);
        String eventId = root.path("eventId").asText("");
        String eventType = root.path("eventType").asText("");

        if (!EventPayloads.STAFF_CHANGED.equals(eventType)) {
            return;
        }
        if (eventId.isBlank()) {
            log.warn("Ignoring STAFF_CHANGED event without eventId");
            return;
        }
        ProcessedEventId pid = new ProcessedEventId(eventId, USER_EVENTS_CONSUMER);
        if (processedRepo.existsById(pid)) {
            return;
        }

        EventEnvelope<EventPayloads.UserEventPayload> envelope = objectMapper.readValue(
                message, new TypeReference<>() {});
        EventPayloads.UserEventPayload payload = envelope.payload();
        if (payload != null) {
            upsertProfile(
                    payload.userId(),
                    payload.fullName(),
                    payload.role(),
                    payload.phone(),
                    payload.hourlyRate(),
                    payload.active(),
                    clock.instant()
            );
        }
        processedRepo.save(new ProcessedEventEntity(eventId, USER_EVENTS_CONSUMER, clock.instant()));
    }

    private void upsertProfile(long userId,
                               String fullName,
                               String role,
                               String phone,
                               Long hourlyRate,
                               boolean active,
                               Instant now) {
        StaffProfileEntity entity = staffRepo.findById(userId).orElseGet(() -> {
            StaffProfileEntity fresh = new StaffProfileEntity();
            fresh.setUserId(userId);
            fresh.setHourlyRate(0L);
            return fresh;
        });
        entity.setFullName(fullName != null ? fullName : "Staff #" + userId);
        entity.setRole(role != null ? role : "BARISTA");
        entity.setPhone(phone);
        if (hourlyRate != null) {
            entity.setHourlyRate(Math.max(0L, hourlyRate));
        }
        entity.setActive(active);
        entity.setUpdatedAt(now);
        staffRepo.save(entity);
    }
}
