package io.github.vojtechjanku.overpowered.habit;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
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
 * A habit: a title, a difficulty, the stats it trains and either the days of the week it is due
 * or a goal of so many times a week or month. The old description and frequency columns are left
 * to their database defaults: nothing reads them any more.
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

    /** The days it is due, rows of habit_day. Eager, like the stats. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "habit_day", joinColumns = @JoinColumn(name = "habit_id"))
    @Column(name = "day")
    @Enumerated(EnumType.STRING)
    private Set<DayOfWeek> days = new HashSet<>();

    /** Set for a habit with a goal instead of days: how many times, over which period. */
    @Column(name = "goal_times")
    private Short goalTimes;

    @Enumerated(EnumType.STRING)
    @Column(name = "goal_per")
    private GoalPeriod goalPer;

    @Column 
    private boolean active;

    /** The questline it lasts as long as; null for a habit that just goes on. */
    @Column(name = "questline_id")
    private Long questlineId;

    /** Where it stands among the player's habits; a deleted one's means nothing. */
    @Column(nullable = false)
    private int position;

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

    /** In week order, Monday first. */
    public List<DayOfWeek> getDays() {
        return days.stream().sorted().toList();
    }

    /** Null for a habit on days. */
    public Goal getGoal() {
        return goalPer == null ? null : new Goal(goalTimes, goalPer);
    }

    /** A goal habit is on the list every day: the player picks the days it gets done on. */
    public boolean isDueOn(LocalDate day) {
        return goalPer != null || days.contains(day.getDayOfWeek());
    }

    public boolean getActive() {
        return active;
    }

    public Long getQuestlineId() {
        return questlineId;
    }

    /** From now on it lasts as long as the questline. One that was off is on again. */
    void joinQuestline(long questlineId) {
        this.questlineId = questlineId;
        this.active = true;
    }

    void leaveQuestline() {
        this.questlineId = null;
    }

    void setPosition(int position) {
        this.position = position;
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
    public void edit(String title, Difficulty difficulty, Set<Stat> stats, Set<DayOfWeek> days,
                     Goal goal) {
        this.title = title;
        this.difficulty = difficulty;
        this.stats.clear();
        this.stats.addAll(stats);
        this.days.clear();
        this.days.addAll(days);
        this.goalTimes = goal == null ? null : (short) goal.times();
        this.goalPer = goal == null ? null : goal.per();
    }

    /** Deleted: switched off for good and out of every list. */
    public void markDeleted(Instant at) {
        this.active = false;
        this.questlineId = null;
        this.deletedAt = at;
    }

    public Habit(Long userId, String title, Difficulty difficulty, Set<Stat> stats, Set<DayOfWeek> days,
                 Goal goal, boolean active, int position, Instant createdAt) {
        this.userId = userId;
        this.title = title;
        this.difficulty = difficulty;
        this.stats = new HashSet<>(stats);
        this.days = new HashSet<>(days);
        this.goalTimes = goal == null ? null : (short) goal.times();
        this.goalPer = goal == null ? null : goal.per();
        this.active = active;
        this.position = position;
        this.createdAt = createdAt;
    }

    protected Habit() { }
}
