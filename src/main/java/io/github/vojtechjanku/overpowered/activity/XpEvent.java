package io.github.vojtechjanku.overpowered.activity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity 
@Table(name = "xp_event")
public class XpEvent {

    @Id 
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column 
    private Long userId;

    @Column 
    private String stat;

    @Column 
    private Integer amount;
    
    @Column 
    private String source;

    @Column 
    private Long activityId;

    @Column 
    private Instant createdAt;

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getStat() {
        return stat;
    }

    public Integer getAmount() {
        return amount;
    }

    public String getSource() {
        return source;
    }

    public Long getActivityId() {
        return activityId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public XpEvent(Long userId, String stat, Integer amount, String source, Long activityId,
            Instant createdAt) {
        this.userId = userId;
        this.stat = stat;
        this.amount = amount;
        this.source = source;
        this.activityId = activityId;
        this.createdAt = createdAt;
    }

    protected XpEvent() {}
}