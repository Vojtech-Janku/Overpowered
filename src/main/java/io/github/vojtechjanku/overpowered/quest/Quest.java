package io.github.vojtechjanku.overpowered.quest;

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
 * A quest: something done once. Open until done; a done quest stays as a record. It may sit
 * under a questline (a goal); without one it is on the loose list.
 */
@Entity
@Table(name = "quest")
public class Quest {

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

    /**
     * OPEN, DONE, DORMANT while the player has put it off, or WAGERED while it stands as a wager
     * before the guild and once it is won there.
     */
    @Column
    private String status;

    /** The ticked stats, rows of quest_stat. Eager: a quest is never shown without them. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "quest_stat", joinColumns = @JoinColumn(name = "quest_id"))
    @Column(name = "stat_code")
    @Enumerated(EnumType.STRING)
    private Set<Stat> stats = new HashSet<>();

    /** The questline it belongs to, or null for the loose list. */
    @Column
    private Long questlineId;

    /** Where it sits in its list, lowest first: the order the player dragged the cards into. */
    @Column
    private int position;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column
    private Instant completedAt;

    public Quest(Long userId, String title, Difficulty difficulty, Set<Stat> stats, Long questlineId,
                 int position, Instant createdAt) {
        this.userId = userId;
        this.title = title;
        this.difficulty = difficulty;
        this.stats = new HashSet<>(stats);
        this.questlineId = questlineId;
        this.position = position;
        this.status = "OPEN";
        this.createdAt = createdAt;
    }

    protected Quest() { }

    public void complete(Instant at) {
        this.status = "DONE";
        this.completedAt = at;
    }

    /** Off the player's lists: it is a wager now. */
    void giveAway() {
        this.status = "WAGERED";
        this.questlineId = null;
    }

    /** Nobody won the wager: open again on the loose list, at this position. */
    void handBack(int position) {
        this.status = "OPEN";
        this.position = position;
    }

    /** Into a questline, or to the loose list with null, at this position. A dormant one wakes up. */
    public void moveTo(Long questlineId, int position) {
        this.status = "OPEN";
        this.questlineId = questlineId;
        this.position = position;
    }

    /** Put off for some other day: off the lists and out of its questline, at this position among the dormant. */
    void sleep(int position) {
        this.status = "DORMANT";
        this.questlineId = null;
        this.position = position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public int getPosition() {
        return position;
    }

    public boolean isOpen() {
        return status.equals("OPEN");
    }

    boolean isDormant() {
        return status.equals("DORMANT");
    }

    boolean isWagered() {
        return status.equals("WAGERED");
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

    public Difficulty getDifficulty() {
        return difficulty;
    }

    public String getStatus() {
        return status;
    }

    /** In stat order, STR first. */
    public List<Stat> getStats() {
        return stats.stream().sorted().toList();
    }

    public Long getQuestlineId() {
        return questlineId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
