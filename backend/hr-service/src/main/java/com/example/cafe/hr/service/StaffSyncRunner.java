package com.example.cafe.hr.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.staff-sync.on-startup", havingValue = "true", matchIfMissing = true)
public class StaffSyncRunner implements ApplicationRunner {

    private final StaffSyncService staffSyncService;

    public StaffSyncRunner(StaffSyncService staffSyncService) {
        this.staffSyncService = staffSyncService;
    }

    @Override
    public void run(ApplicationArguments args) {
        staffSyncService.syncAllFromUserService();
    }
}
