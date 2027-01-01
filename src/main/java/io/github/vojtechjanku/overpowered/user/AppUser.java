package io.github.vojtechjanku.overpowered.user;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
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

    /** Null for a player who registered through Google and hasn't set a password. */
    @Column(name = "password_hash")
    private String passwordHash;

    /** Google's id of the account that logs the player in (V51), or null. */
    @Column(unique = true)
    private String googleId;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    /** IANA zone id such as Europe/Prague. The player's day is local to it. */
    @Column(nullable = false)
    private String timezone;

    /** The hour the player's day ends at: 0 is midnight, 3 is three in the morning, -2 is ten in the evening (V48). */
    @Column(nullable = false)
    private short dayEndsAt;

    /** The day the two above were last changed on, and when that day ends: the change starts then. Null without one. */
    @Column
    private LocalDate dayChangedOn;

    @Column
    private Instant dayChangedUntil;

    /** Day 1 of the game for the player. */
    @Column(nullable = false, updatable = false)
    private LocalDate firstDay;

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

    /** Whether a bell rings at the end of staring into a wall (V44). */
    @Column(nullable = false)
    private boolean wallBell;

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
        this.firstDay = dayOf(createdAt);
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

    public boolean hasPassword() {
        return passwordHash != null;
    }

    String getGoogleId() {
        return googleId;
    }

    void setGoogleId(String googleId) {
        this.googleId = googleId;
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

    /** The hour the player's day ends at, counted from midnight: from -2, ten in the evening, to 4. */
    public int getDayEndsAt() {
        return dayEndsAt;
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

    public boolean isWallBell() {
        return wallBell;
    }

    void setWallBell(boolean wallBell) {
        this.wallBell = wallBell;
    }

    /**
     * Becomes {@code classCode}. The old class's silhouettes don't fit the new class, so the
     * player picks one again. Nothing earned belongs to a class, so nothing else changes.
     */
    public void changeClass(String classCode) {
        this.classCode = classCode;
        this.silhouette = null;
    }

    /**
     * The player's day at this moment: their "today" for habits, limits and the Market. The only
     * place that decides it. It never goes back, whatever the player changes.
     */
    public LocalDate today(Clock clock) {
        Instant now = clock.instant();
        LocalDate day = dayOf(now);
        if (dayChangedOn == null) {
            return day;
        }
        if (now.isBefore(dayChangedUntil)) {
            return dayChangedOn;
        }
        // The day after the change can start before it would by the new settings. It then lasts
        // until it ends by them.
        LocalDate next = dayChangedOn.plusDays(1);
        return day.isBefore(next) ? next : day;
    }

    /** The day {@code moment} falls on by the present settings. */
    private LocalDate dayOf(Instant moment) {
        return LocalDateTime.ofInstant(moment, getTimezone()).minusHours(dayEndsAt).toLocalDate();
    }

    /**
     * Changes when the player's day ends, from their next day on: today ends as it was going to.
     * At once, a later end would bring back a day that is over, and an earlier one would cut today short.
     */
    void changeDay(ZoneId timezone, int endsAt, Clock clock) {
        LocalDate today = today(clock);
        boolean changedToday = dayChangedOn != null && clock.instant().isBefore(dayChangedUntil);
        if (!changedToday) {
            dayChangedUntil = today.plusDays(1).atStartOfDay().plusHours(dayEndsAt).atZone(getTimezone()).toInstant();
        }
        this.dayChangedOn = today;
        this.timezone = timezone.getId();
        this.dayEndsAt = (short) endsAt;
    }

    /** Which day of the game {@code today} is for the player: 1 on the day they registered. */
    public int dayNumber(LocalDate today) {
        return (int) ChronoUnit.DAYS.between(firstDay, today) + 1;
    }
}
