package io.github.vojtechjanku.overpowered.user;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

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

    /**
     * Which of the class's five silhouettes the avatar uses, 1 to 5 (V29). Null until the player
     * picks one on the first visit to the Aura Farm (V14), and again after V25 and V29 replaced the old ones.
     */
    @Column
    private Short silhouette;

    /** A confirmed address, unique whatever its case (V41): a second login and the way to a forgotten password. */
    @Column
    private String email;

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

    void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getEmail() {
        return email;
    }

    void setEmail(String email) {
        this.email = email;
    }

    public String getDisplayName() {
        return displayName;
    }

    /** The name the player logs in with and the one others see: the same but for its capitals. */
    void rename(String nickname) {
        this.username = nickname.toLowerCase(Locale.ROOT);
        this.displayName = nickname;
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

    /** Null while the player has not picked one yet. */
    public Integer getSilhouette() {
        return silhouette == null ? null : silhouette.intValue();
    }

    public void setSilhouette(int silhouette) {
        this.silhouette = (short) silhouette;
    }

    /**
     * Becomes {@code classCode}. The old class's silhouettes don't fit the new class, so the
     * player picks one again. Nothing earned belongs to a class, so nothing else changes.
     */
    public void changeClass(String classCode) {
        this.classCode = classCode;
        this.silhouette = null;
    }

    /** The player's local date at this moment: their "today" for habits, limits and the Market. */
    public LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(getTimezone()));
    }

    /** Which day of the game {@code today} is for the player: 1 on the day they registered. */
    public int dayNumber(LocalDate today) {
        LocalDate registered = createdAt.atZone(getTimezone()).toLocalDate();
        return (int) ChronoUnit.DAYS.between(registered, today) + 1;
    }
}
