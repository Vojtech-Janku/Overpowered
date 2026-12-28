package io.github.vojtechjanku.overpowered.monastery;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.activity.ActivityService;
import io.github.vojtechjanku.overpowered.activity.ActivityService.Completion;
import io.github.vojtechjanku.overpowered.progression.Reward;
import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.user.AppUser;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;
import io.github.vojtechjanku.overpowered.user.PlayerLock;

/**
 * The quiet place after a fall. A fall is a MISSED_DAY Aura event; a reflection on it within the
 * window wins some Aura back as an ATONEMENT event with the same day, once per fall. The player
 * may skip the reflection instead, which wins nothing back. Without a fall to reflect on, the
 * Monastery offers breathing and staring into a wall.
 */
@Service
public class MonasteryService {

    private static final int REFLECTIONS_SHOWN = 5;

    private final ActivityService activityService;
    private final AppUserRepository users;
    private final PlayerLock playerLock;
    private final JdbcClient jdbc;
    private final Clock clock;

    public MonasteryService(ActivityService activityService, AppUserRepository users, PlayerLock playerLock,
                            JdbcClient jdbc, Clock clock) {
        this.activityService = activityService;
        this.users = users;
        this.playerLock = playerLock;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /**
     * BREATHING: a minute of guided breathing. WALL: staring into a wall, which means stopping
     * and letting yourself be bored, so there is room for new thoughts.
     */
    public enum PracticeKind {
        BREATHING("Breathing"), WALL("Stare into a wall");

        private final String title;

        PracticeKind(String title) {
            this.title = title;
        }
    }

    /**
     * {@code fallenDay} is the fall to reflect on, {@code auraLost} what it took and {@code auraBack}
     * what the reflection returns; all three are null without one. {@code wallBell}: the player wants
     * to hear when the time at the wall is up.
     */
    public record MonasteryView(LocalDate fallenDay, Integer auraLost, Integer auraBack,
                                boolean practiceDoneToday, int practiceAura, boolean wallBell, List<ReflectionView> reflections) { }

    /** {@code lesson} answers what happened and what the player takes from it; {@code reminder}, why they started. */
    public record ReflectionView(LocalDate fallDay, String lesson, String reminder, OffsetDateTime createdAt) { }

    public record ReflectionResult(ReflectionView reflection, Reward reward) { }

    /** {@code paid} is false for every practice after the first of the player's day. */
    public record PracticeResult(boolean paid, Reward reward) { }

    @Transactional(readOnly = true)
    public MonasteryView monastery(long userId) {
        AppUser player = users.findById(userId).orElseThrow();
        LocalDate today = player.today(clock);
        List<ReflectionView> reflections = jdbc.sql("""
                SELECT fall_day, lesson, reminder, created_at
                FROM reflection
                WHERE user_id = :userId
                ORDER BY created_at DESC, id DESC
                LIMIT :limit
                """)
                .param("userId", userId)
                .param("limit", REFLECTIONS_SHOWN)
                .query(ReflectionView.class)
                .list();
        Optional<Fall> fall = openFall(userId, today);
        return new MonasteryView(fall.map(Fall::day).orElse(null), fall.map(Fall::auraLost).orElse(null),
                fall.map(Fall::auraBack).orElse(null),
                practiceDoneOn(userId, today), Rewards.PRACTICE_AURA, player.isWallBell(), reflections);
    }

    /**
     * The falls the player can still atone for: neither atoned for nor skipped, and the player got
     * up from it (did a habit again) less than a week ago, or hasn't yet. Missed days in a row are
     * one fall.
     */
    private static final String OPEN_FALLS = """
            SELECT fall.period_start AS day, -fall.amount AS aura_lost
            FROM xp_event fall
            WHERE fall.user_id = :userId AND fall.source = 'MISSED_DAY'
              AND NOT EXISTS (SELECT 1 FROM habit_instance up
                              WHERE up.user_id = fall.user_id AND up.status = 'DONE'
                                AND up.period_start > fall.period_start AND up.period_start <= :windowStart)
              AND NOT EXISTS (SELECT 1 FROM xp_event atonement
                              WHERE atonement.user_id = fall.user_id AND atonement.source = 'ATONEMENT'
                                AND atonement.period_start = fall.period_start)
              AND NOT EXISTS (SELECT 1 FROM skipped_fall skipped
                              WHERE skipped.user_id = fall.user_id AND skipped.fall_day = fall.period_start)
            """;

    private record Fall(LocalDate day, int auraLost) {

        int auraBack() {
            return Rewards.auraBackAfterAFall(auraLost);
        }
    }

    /** The day of the latest fall the player can still atone for. Empty when there is none. */
    @Transactional(readOnly = true)
    public Optional<LocalDate> fallenDay(long userId, LocalDate today) {
        return openFall(userId, today).map(Fall::day);
    }

    private Optional<Fall> openFall(long userId, LocalDate today) {
        return jdbc.sql(OPEN_FALLS + "ORDER BY fall.period_start DESC LIMIT 1")
                .param("userId", userId)
                .param("windowStart", today.minusDays(Rewards.ATONEMENT_WINDOW_DAYS))
                .query(Fall.class)
                .optional();
    }

    /**
     * Writes the reflection on a fall and pays the Aura back. Under the player's lock, so the
     * check and the payment cannot interleave with a second reflection on the same fall;
     * UNIQUE (user_id, fall_day) and the unique period index on xp_event are the backstop.
     */
    @Transactional
    public ReflectionResult reflect(long userId, LocalDate fallDay, String lesson, String reminder) {
        playerLock.lock(userId);
        int auraBack = requireOpenFall(userId, fallDay).auraBack();
        OffsetDateTime now = clock.instant().atOffset(ZoneOffset.UTC);
        ReflectionView reflection = jdbc.sql("""
                INSERT INTO reflection (user_id, fall_day, lesson, reminder, created_at)
                VALUES (:userId, :fallDay, :lesson, :reminder, :now)
                RETURNING fall_day, lesson, reminder, created_at
                """)
                .param("userId", userId)
                .param("fallDay", fallDay)
                .param("lesson", lesson.strip())
                .param("reminder", reminder.strip())
                .param("now", now)
                .query(ReflectionView.class)
                .single();
        jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
                VALUES (:userId, 'AURA', :amount, 'ATONEMENT', :fallDay, :now)
                """)
                .param("userId", userId)
                .param("amount", auraBack)
                .param("fallDay", fallDay)
                .param("now", now)
                .update();
        return new ReflectionResult(reflection, Reward.aura(auraBack));
    }

    /**
     * Skips the reflection on a fall: no Aura back, and the Monastery stops
     * asking about it. Under the player's lock for the same reason as {@link #reflect}; the
     * primary key on skipped_fall is the backstop.
     */
    @Transactional
    public void skip(long userId, LocalDate fallDay) {
        playerLock.lock(userId);
        requireOpenFall(userId, fallDay);
        jdbc.sql("INSERT INTO skipped_fall (user_id, fall_day, created_at) VALUES (:userId, :fallDay, :now)")
                .param("userId", userId)
                .param("fallDay", fallDay)
                .param("now", clock.instant().atOffset(ZoneOffset.UTC))
                .update();
    }

    /**
     * A practice: breathing, or staring into a wall. Only the first of the player's day is recorded,
     * pays a little Aura and charges the class skill; the activity service recognises every later one as a repeat
     * of it.
     */
    @Transactional
    public PracticeResult practice(long userId, PracticeKind kind, int minutes) {
        LocalDate today = users.findById(userId).orElseThrow().today(clock);
        String title = "%s, %d min".formatted(kind.title, minutes);
        var result = activityService.complete(userId, Completion.practice(title, today));
        if (!result.created()) {
            return new PracticeResult(false, Reward.NOTHING);
        }
        // The paid practice charges the class skill (SkillService). Same transaction, still under
        // the player lock the activity service took.
        jdbc.sql("INSERT INTO skill_charge (activity_id, user_id, created_at) VALUES (:activityId, :userId, :now)")
                .param("activityId", result.activity().getId())
                .param("userId", userId)
                .param("now", clock.instant().atOffset(ZoneOffset.UTC))
                .update();
        return new PracticeResult(true, result.reward());
    }

    /** The fall of {@code fallDay}; 409 unless it is within the window, neither atoned for nor skipped. */
    private Fall requireOpenFall(long userId, LocalDate fallDay) {
        LocalDate today = users.findById(userId).orElseThrow().today(clock);
        return jdbc.sql(OPEN_FALLS + "AND fall.period_start = :fallDay")
                .param("userId", userId)
                .param("windowStart", today.minusDays(Rewards.ATONEMENT_WINDOW_DAYS))
                .param("fallDay", fallDay)
                .query(Fall.class)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "%s is not a fall you can still reflect on".formatted(fallDay)));
    }

    private boolean practiceDoneOn(long userId, LocalDate day) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM activity WHERE user_id = :userId AND kind = 'PRACTICE' AND day = :day)")
                .param("userId", userId)
                .param("day", day)
                .query(Boolean.class)
                .single();
    }
}
