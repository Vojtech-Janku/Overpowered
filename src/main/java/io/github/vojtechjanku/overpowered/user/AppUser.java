package io.github.vojtechjanku.overpowered.user;

import java.time.Instant;
import java.time.ZoneId;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A player. Mapped onto the app_user table created by Flyway (V1); Hibernate only validates it. */
@Entity
@Table(name = "app_user")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String username;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    /** IANA zone id such as Europe/Prague. A user's "day" (daily quests, streaks) is local to it. */
    @Column(nullable = false)
    private String timezone;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;


    @Column(nullable = false)
    private String classCode;

    /** For JPA only. */
    protected AppUser() {
    }

    public AppUser(String username, String passwordHash, String displayName, 
                   ZoneId timezone, Instant createdAt, String classCode) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.timezone = timezone.getId();
        this.createdAt = createdAt;
        this.classCode = classCode;
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getDisplayName() {
        return displayName;
    }

    public ZoneId getTimezone() {
        return ZoneId.of(timezone);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getClassCode() {
        return classCode;
    }
}
