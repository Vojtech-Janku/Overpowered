package io.github.vojtechjanku.overpowered.habit;

import java.sql.Date;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity 
@Table(name = "habit_instance")
public class HabitInstance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column 
    private Long habitId;

    @Column 
    private Long userId;

    @Column 
    private Date periodStart;

    @Column 
    private String status;

    @Column 
    private Instant completedAt;

    public Long getHabitId() {
        return habitId;
    }

    public Long getUserId() {
        return userId;
    }

    public Date getPeriodStart() {
        return periodStart;
    }

    public String getStatus() {
        return status;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public HabitInstance(Long habitId, Long userId, Date periodStart, String status, Instant completedAt) {
        this.habitId = habitId;
        this.userId = userId;
        this.periodStart = periodStart;
        this.status = status;
        this.completedAt = completedAt;
    }

    protected HabitInstance() { }
}