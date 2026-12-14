package io.github.vojtechjanku.overpowered.habit;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.github.vojtechjanku.overpowered.progression.Difficulty;
import io.github.vojtechjanku.overpowered.progression.Stat;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

/**
 * A habit: a title, a difficulty and the stats it trains. The old description and frequency
 * columns are left to their database defaults: nothing reads them any more.
 */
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

    @Enumerated(EnumType.STRING)
    @Column
    private Difficulty difficulty;

    /** The ticked stats, rows of habit_stat. Eager: a habit is never shown without them. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "habit_stat", joinColumns = @JoinColumn(name = "habit_id"))
    @Column(name = "stat_code")
    @Enumerated(EnumType.STRING)
    private Set<Stat> stats = new HashSet<>();

    @Column 
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Set when the player deletes the habit; the row stays for the days it was done. */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getTitle() {
        return title;
    }

    public Difficulty getDifficulty() {
        return difficulty;
    }

    /** In stat order, STR first. */
    public List<Stat> getStats() {
        return stats.stream().sorted().toList();
    }

    public boolean getActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public void setActive(boolean isActive) {
        this.active = isActive;
    }

    /** An edit changes what the habit is from now on; what past completions paid stays as it was. */
    public void edit(String title, Difficulty difficulty, Set<Stat> stats) {
        this.title = title;
        this.difficulty = difficulty;
        this.stats.clear();
        this.stats.addAll(stats);
    }

    /** Deleted: switched off for good and out of every list. */
    public void markDeleted(Instant at) {
        this.active = false;
        this.deletedAt = at;
    }

    public Habit(Long userId, String title, Difficulty difficulty, Set<Stat> stats, boolean active,
                 Instant createdAt) {
        this.userId = userId;
        this.title = title;
        this.difficulty = difficulty;
        this.stats = new HashSet<>(stats);
        this.active = active;
        this.createdAt = createdAt;
    }

    protected Habit() { }
}
