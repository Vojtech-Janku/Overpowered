package io.github.vojtechjanku.overpowered.activity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "activity")
public class Activity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column 
    private Long userId;

    @Column 
    private String activityTypeCode;

    @Column 
    private BigDecimal amount; 

    @Column 
    private UUID clientRequestId;

    @Column 
    private Instant createdAt;

    @Column 
    private Long habitInstanceId;

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getActivityTypeCode() {
        return activityTypeCode;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public UUID getClientRequestId() {
        return clientRequestId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Long getHabitInstanceId() {
        return habitInstanceId;
    }

    public Activity(Long userId, String activityTypeCode, BigDecimal amount, UUID clientRequestId,
            Instant createdAt, Long habitInstanceId) {
        this.userId = userId;
        this.activityTypeCode = activityTypeCode;
        this.amount = amount;
        this.clientRequestId = clientRequestId;
        this.createdAt = createdAt;
        this.habitInstanceId = habitInstanceId;
    }

    protected Activity() {}
}
