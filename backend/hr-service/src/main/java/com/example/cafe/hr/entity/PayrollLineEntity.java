package com.example.cafe.hr.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

@Entity
@Table(
        name = "payroll_line",
        uniqueConstraints = @UniqueConstraint(name = "uk_payroll_user_month", columnNames = {"user_id", "month"})
)
public class PayrollLineEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = 7)
    private String month;

    @Column(name = "regular_minutes", nullable = false)
    private int regularMinutes;

    @Column(name = "overtime_minutes", nullable = false)
    private int overtimeMinutes;

    @Column(name = "hourly_rate", nullable = false)
    private long hourlyRate;

    @Column(nullable = false)
    private long gross;

    @Column(nullable = false)
    private long net;

    @Column(nullable = false)
    private boolean finalized;

    @Column(name = "finalized_at")
    private Instant finalizedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public String getMonth() { return month; }
    public void setMonth(String month) { this.month = month; }

    public int getRegularMinutes() { return regularMinutes; }
    public void setRegularMinutes(int regularMinutes) { this.regularMinutes = regularMinutes; }

    public int getOvertimeMinutes() { return overtimeMinutes; }
    public void setOvertimeMinutes(int overtimeMinutes) { this.overtimeMinutes = overtimeMinutes; }

    public long getHourlyRate() { return hourlyRate; }
    public void setHourlyRate(long hourlyRate) { this.hourlyRate = hourlyRate; }

    public long getGross() { return gross; }
    public void setGross(long gross) { this.gross = gross; }

    public long getNet() { return net; }
    public void setNet(long net) { this.net = net; }

    public boolean isFinalized() { return finalized; }
    public void setFinalized(boolean finalized) { this.finalized = finalized; }

    public Instant getFinalizedAt() { return finalizedAt; }
    public void setFinalizedAt(Instant finalizedAt) { this.finalizedAt = finalizedAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
