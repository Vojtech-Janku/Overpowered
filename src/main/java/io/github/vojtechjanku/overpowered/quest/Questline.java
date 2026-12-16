package io.github.vojtechjanku.overpowered.quest;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A questline: a goal, with the quests that get there under it (each quest points to it by
 * {@code questline_id}). Open until the player marks it finished; a finished one stays as a record.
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

    /** OPEN or FINISHED. */
    @Column
    private String status;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column
    private Instant finishedAt;

    public Questline(Long userId, String title, Instant createdAt) {
        this.userId = userId;
        this.title = title;
        this.status = "OPEN";
        this.createdAt = createdAt;
    }

    protected Questline() { }

    public void finish(Instant at) {
        this.status = "FINISHED";
        this.finishedAt = at;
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

    public String getTitle() {
        return title;
    }

    public String getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }
}
