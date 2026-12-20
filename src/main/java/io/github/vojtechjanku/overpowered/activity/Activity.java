package io.github.vojtechjanku.overpowered.activity;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.github.vojtechjanku.overpowered.progression.Difficulty;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** The record of one thing a player did: a habit, a quest, today's mission or a practice. */
@Entity
@Table(name = "activity")
public class Activity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column 
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column
    private ActivityKind kind;

    @Column
    private String title;

    /** Null for a mission or a practice, which have no difficulty. */
    @Enumerated(EnumType.STRING)
    @Column
    private Difficulty difficulty;

    /** The player's local date it was done on; the daily limits count by it. */
    @Column
    private LocalDate day;

    @Column 
    private UUID clientRequestId;

    @Column 
    private Instant createdAt;

    @Column 
    private Long habitInstanceId;

    @Column
    private Long questId;

    /** One tap of a goal habit: a day's item may have many of these, but only one other activity. */
    @Column
    private boolean goalTap;

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public ActivityKind getKind() {
        return kind;
    }

    public String getTitle() {
        return title;
    }

    public Difficulty getDifficulty() {
        return difficulty;
    }

    public LocalDate getDay() {
        return day;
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

    public Long getQuestId() {
        return questId;
    }

    public Activity(Long userId, ActivityKind kind, String title, Difficulty difficulty, LocalDate day,
            UUID clientRequestId, Instant createdAt, Long habitInstanceId, Long questId, boolean goalTap) {
        this.userId = userId;
        this.kind = kind;
        this.title = title;
        this.difficulty = difficulty;
        this.day = day;
        this.clientRequestId = clientRequestId;
        this.createdAt = createdAt;
        this.habitInstanceId = habitInstanceId;
        this.questId = questId;
        this.goalTap = goalTap;
    }

    protected Activity() {}
}
