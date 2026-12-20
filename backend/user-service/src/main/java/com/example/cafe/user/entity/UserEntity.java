package com.example.cafe.user.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "users")
public class UserEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "full_name", nullable = false) private String fullName;
    @Column(nullable = false) private String email;
    @Column(name = "password_hash", nullable = false) private String passwordHash;
    private String phone;
    @Column(nullable = false) private String role = "CUSTOMER";
    /** ACTIVE | LOCKED */
    @Column(nullable = false) private String status = "ACTIVE";
    private LocalDate birthday;
    @Column(name = "dietary_prefs", nullable = false) private String dietaryPrefs = "";
    @Column(name = "hourly_rate") private Long hourlyRate;
    private String tier;
    private Integer points;
    @Column(name = "branch_id", nullable = false) private Long branchId = 1L;
    @Column(name = "created_at", nullable = false, insertable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false) private Instant updatedAt;

    public Long getId() { return id; }
    public String getFullName() { return fullName; }
    public void setFullName(String v) { fullName = v; }
    public String getEmail() { return email; }
    public void setEmail(String v) { email = v; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String v) { passwordHash = v; }
    public String getPhone() { return phone; }
    public void setPhone(String v) { phone = v; }
    public String getRole() { return role; }
    public void setRole(String v) { role = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public boolean isActive() { return "ACTIVE".equals(status); }
    public LocalDate getBirthday() { return birthday; }
    public void setBirthday(LocalDate v) { birthday = v; }
    public String getDietaryPrefs() { return dietaryPrefs; }
    public void setDietaryPrefs(String v) { dietaryPrefs = v == null ? "" : v; }
    public Long getHourlyRate() { return hourlyRate; }
    public void setHourlyRate(Long v) { hourlyRate = v; }
    public String getTier() { return tier; }
    public void setTier(String v) { tier = v; }
    public Integer getPoints() { return points; }
    public void setPoints(Integer v) { points = v; }
    public Long getBranchId() { return branchId; }
    public void setBranchId(Long v) { branchId = v; }
    public Instant getCreatedAt() { return createdAt; }
}
