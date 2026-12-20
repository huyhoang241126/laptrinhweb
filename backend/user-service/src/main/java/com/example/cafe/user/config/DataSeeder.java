package com.example.cafe.user.config;

import com.example.cafe.user.entity.UserEntity;
import com.example.cafe.user.repository.UserRepository;
import com.example.cafe.user.security.Permissions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Set;

@Component
@ConditionalOnProperty(name = "app.seed", havingValue = "true", matchIfMissing = true)
public class DataSeeder implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final String seedPassword;

    public DataSeeder(JdbcTemplate jdbc, UserRepository users, PasswordEncoder encoder,
                      @Value("${seed.password:Demo@1234}") String seedPassword) {
        this.jdbc = jdbc;
        this.users = users;
        this.encoder = encoder;
        this.seedPassword = seedPassword;
    }

    @Override
    @Transactional
    public void run(String... args) {
        seedPermissions();
        seedRolePermissions();
        seedUsers();
    }

    private void seedPermissions() {
        for (Map.Entry<String, String> e : Permissions.DESCRIPTIONS.entrySet()) {
            jdbc.update("INSERT INTO permissions (code, description) VALUES (?, ?) " +
                    "ON DUPLICATE KEY UPDATE description = VALUES(description)", e.getKey(), e.getValue());
        }
    }

    private void seedRolePermissions() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM role_permissions", Integer.class);
        Map<String, Set<String>> defaults = Permissions.defaults();
        if (count == null || count == 0) {
            for (Map.Entry<String, Set<String>> e : defaults.entrySet()) {
                for (String perm : e.getValue()) {
                    jdbc.update("INSERT IGNORE INTO role_permissions (role, permission) VALUES (?, ?)", e.getKey(), perm);
                }
            }
            log.info("Seeded default role_permissions for {} roles", defaults.size());
        } else {
            // Ensure OWNER always has every permission even after upgrades
            for (String perm : defaults.getOrDefault("OWNER", Set.of())) {
                jdbc.update("INSERT IGNORE INTO role_permissions (role, permission) VALUES ('OWNER', ?)", perm);
            }
        }
    }

    private void seedUsers() {
        String hash = encoder.encode(seedPassword);
        ensureUser("Chủ quán Mộc", "admin@cafe.local", "0900000001", "OWNER", null, null, null, hash);
        ensureUser("Nguyễn Minh Phục Vụ", "waiter@cafe.local", "0900000002", "WAITER", 30000L, null, null, hash);
        ensureUser("Trần Thảo Pha Chế", "barista@cafe.local", "0900000003", "BARISTA", 35000L, null, null, hash);
        ensureUser("Lê Huy Thu Ngân", "cashier@cafe.local", "0900000004", "CASHIER", 32000L, null, null, hash);
        ensureUser("Phạm Lan Quản Lý Ca", "manager@cafe.local", "0900000005", "SHIFT_MANAGER", 50000L, null, null, hash);
        ensureUser("Khách Hàng Mẫu", "customer@cafe.local", "0900000006", "CUSTOMER", null, "MEMBER", 100, hash);
    }

    private void ensureUser(String fullName, String email, String phone, String role,
                            Long hourlyRate, String tier, Integer points, String passwordHash) {
        if (users.existsByEmailIgnoreCase(email)) return;
        UserEntity u = new UserEntity();
        u.setFullName(fullName);
        u.setEmail(email);
        u.setPhone(users.existsByPhone(phone) ? null : phone);
        u.setPasswordHash(passwordHash);
        u.setRole(role);
        u.setStatus("ACTIVE");
        u.setHourlyRate(hourlyRate);
        u.setTier(tier);
        u.setPoints(points);
        u.setBranchId(1L);
        users.save(u);
        log.info("Seeded user {} ({})", email, role);
    }
}
