package io.github.vojtechjanku.overpowered.guild;

import java.time.Instant;

import org.springframework.data.domain.Persistable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

/**
 * One player's membership. The key is the player's id, assigned by us, not generated: that is
 * "one guild per player" in the schema.
 *
 * <p>Why {@link Persistable}: with an assigned id, {@code save} can't tell a new row from an
 * existing one, so Spring Data calls {@code merge}, which selects first and then <em>updates</em>
 * an existing row. A player already in a guild who "joins" another would silently move guilds
 * instead of breaking the primary key. {@code isNew()} returning true makes {@code save} call
 * {@code persist}, a plain {@code INSERT}, and the duplicate fails as it should.
 */
@Entity
@Table(name = "guild_member")
public class GuildMember implements Persistable<Long> {

    @Id
    private Long userId;

    @Column(nullable = false)
    private Long guildId;

    @Column(nullable = false, updatable = false)
    private Instant joinedAt;

    @Transient
    private boolean isNew = true;

    public GuildMember(Long userId, Long guildId, Instant joinedAt) {
        this.userId = userId;
        this.guildId = guildId;
        this.joinedAt = joinedAt;
    }

    protected GuildMember() { }

    /** Loaded from or written to the database: from now on it is an existing row. */
    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public Long getId() {
        return userId;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getGuildId() {
        return guildId;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }
}