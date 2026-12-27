package io.github.vojtechjanku.overpowered.quest;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A questline: a goal, with the quests that get there under it (each quest points to it by
 * {@code questline_id}), due by a deadline. Open until it is finished or fails; a closed one stays
 * as a record.
 */
@Entity
@Table(name = "questline")
public class Questline {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column
    private Long userId;

    @Column
    private String title;

    /** The last day to finish it, in the player's own time zone. Set once, at the start. */
    @Column(nullable = false, updatable = false)
    private LocalDate deadline;

    /** OPEN, FINISHED or FAILED. */
    @Column
    private String status;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** The player's day it was started on (V42). */
    @Column(nullable = false, updatable = false)
    private LocalDate startedOn;

    /** When it was finished or failed; null while open. */
    @Column
    private Instant closedAt;

    public Questline(Long userId, String title, LocalDate deadline, LocalDate startedOn, Instant createdAt) {
        this.userId = userId;
        this.title = title;
        this.deadline = deadline;
        this.status = "OPEN";
        this.startedOn = startedOn;
        this.createdAt = createdAt;
    }

    protected Questline() { }

    public void finish(Instant at) {
        this.status = "FINISHED";
        this.closedAt = at;
    }

    public void fail(Instant at) {
        this.status = "FAILED";
        this.closedAt = at;
    }

    public boolean isOpen() {
        return status.equals("OPEN");
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public LocalDate getStartedOn() {
        return startedOn;
    }

    public String getTitle() {
        return title;
    }

    public LocalDate getDeadline() {
        return deadline;
    }

    public String getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getClosedAt() {
        return closedAt;
    }
}
