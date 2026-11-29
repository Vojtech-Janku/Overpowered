package io.github.vojtechjanku.overpowered.habit;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity 
@Table(name = "habit")
public class Habit {

    @Id 
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column 
    private Long userId;

    @Column 
    private String title;

    @Column 
    private String description;

    @Column 
    private String activityTypeCode;

    @Column 
    private BigDecimal threshold;

    @Column 
    private String frequency;

    @Column 
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getActivityTypeCode() {
        return activityTypeCode;
    }

    public BigDecimal getThreshold() {
        return threshold;
    }

    public String getFrequency() {
        return frequency;
    }

    public boolean getActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setActive(boolean isActive) {
        this.active = isActive;
    }

    public Habit(Long userId, String title, String description, String activityTypeCode, BigDecimal threshold,
            String frequency, boolean active, Instant createdAt) {
        this.userId = userId;
        this.title = title;
        this.description = description;
        this.activityTypeCode = activityTypeCode;
        this.threshold = threshold;
        this.frequency = frequency;
        this.active = active;
        this.createdAt = createdAt;
    }

    protected Habit() { }
}
