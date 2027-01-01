package io.github.vojtechjanku.overpowered.habit;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.activity.ActivityService;
import io.github.vojtechjanku.overpowered.activity.ActivityService.Completion;
import io.github.vojtechjanku.overpowered.habit.HabitController.HabitRequest;
import io.github.vojtechjanku.overpowered.petrification.PetrificationService;
import io.github.vojtechjanku.overpowered.progression.Difficulty;
import io.github.vojtechjanku.overpowered.progression.Reward;
import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.progression.Stat;
import io.github.vojtechjanku.overpowered.user.AppUser;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;
import io.github.vojtechjanku.overpowered.user.PlayerClassRepository;
import io.github.vojtechjanku.overpowered.user.PlayerLock;

@Service
public class HabitService {

    private final HabitRepository habits;
    private final HabitInstanceRepository habitInstances;
    private final AppUserRepository users;
    private final PlayerClassRepository classes;
    private final ActivityService activityService;
    private final HabitGoals habitGoals;
    private final PetrificationService petrification;
    private final PlayerLock playerLock;
    private final JdbcClient jdbc;
    private final Clock clock;

	public HabitService(HabitRepository habits, HabitInstanceRepository habitInstances, AppUserRepository users,
                        PlayerClassRepository classes, ActivityService activityService, HabitGoals habitGoals,
                        PetrificationService petrification, PlayerLock playerLock, JdbcClient jdbc, Clock clock) {
        this.habits = habits;
        this.habitInstances = habitInstances;
        this.users = users;
        this.classes = classes;
        this.activityService = activityService;
        this.habitGoals = habitGoals;
        this.petrification = petrification;
        this.playerLock = playerLock;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    record DayResult(int total, int done, int goalTicks) { }

    /**
     * A habit as its questline shows it. {@code timesDone} counts from the day the questline
     * started, every tap of a goal habit once.
     */
    public record QuestlineHabit(Long id, String title, List<DayOfWeek> days, Goal goal, boolean active,
                                 int timesDone) { }

    /** A completed habit as the client sees it: today's item and what it paid. */
    public record HabitCompletion(TodayHabit habit, Reward reward) { }

    /**
     * A player's own habit, on today's list at once if it is due today. Under the player's lock,
     * so two requests at the same moment cannot both be the tenth active habit.
     */
    @Transactional
    public Habit create(long userId, HabitRequest request) {
        playerLock.lock(userId);
        AppUser user = users.findById(userId).orElseThrow();
        requireRoomForAnotherActiveHabit(userId);

        requireEitherGoalOrDays(request);
        var habit = new Habit(userId, request.title().strip(), request.difficulty(),
                statsOrMainStat(request.stats(), user), daysFor(request), request.goal(), true,
                habits.maxPosition(userId) + 1, clock.instant());
        Habit saved;
        try {
            saved = habits.saveAndFlush(habit);
        } catch( DataIntegrityViolationException e ) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "You already have a habit called '%s'".formatted(habit.getTitle()));
        }

        generateFor(userId, user.today(clock));
        return saved;
    }

    /**
     * A new title, difficulty, stats, days or goal for one of the player's habits. Today's item
     * shows the change at once, and the next completion pays by it; completions already made keep
     * what they paid. The days or goal apply from today: a habit now due today joins today's list,
     * and one no longer due today leaves it, unless it is already done. Same title as another
     * habit: 409.
     */
    @Transactional
    public Habit update(long userId, long habitId, HabitRequest request) {
        playerLock.lock(userId);
        AppUser user = users.findById(userId).orElseThrow();
        Habit habit = ownHabit(userId, habitId);
        requireEitherGoalOrDays(request);
        habit.edit(request.title().strip(), request.difficulty(), statsOrMainStat(request.stats(), user),
                daysFor(request), request.goal());
        Habit saved;
        try {
            saved = habits.saveAndFlush(habit);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "You already have a habit called '%s'".formatted(habit.getTitle()));
        }

        LocalDate today = user.today(clock);
        // An edit applies from today: today's item takes the new mode, whatever its status, and
        // the days before it keep the mode they had.
        jdbc.sql("UPDATE habit_instance SET goal = :goal WHERE habit_id = :habitId AND period_start = :today")
                .param("goal", saved.getGoal() != null)
                .param("habitId", habitId)
                .param("today", today)
                .update();
        if (saved.isDueOn(today)) {
            generateFor(userId, today); // does nothing for a switched-off habit
        } else {
            deleteOpenItem(habitId, today);
        }
        return saved;
    }

    /**
     * Deletes one of the player's habits. It leaves the lists at once, today's unfinished day with
     * it, and is never on a day again. What it paid stays: the days it was done, and the
     * activities and XP behind them, point at its row, which is kept with deleted_at set.
     */
    @Transactional
    public void delete(long userId, long habitId) {
        playerLock.lock(userId);
        Habit habit = ownHabit(userId, habitId);
        habit.markDeleted(clock.instant());
        // An open day has no activity yet, so nothing points at it.
        jdbc.sql("DELETE FROM habit_instance WHERE habit_id = :habitId AND status = 'OPEN'")
                .param("habitId", habitId)
                .update();
    }

    /**
     * Puts a habit just before {@code beforeHabitId} in the player's order; with null, or a habit
     * that isn't the player's or was deleted meanwhile, it goes last. Today's list and the list of
     * all habits are in this one order, so one that isn't due today keeps its place for when it is.
     */
    @Transactional
    public void place(long userId, long habitId, Long beforeHabitId) {
        playerLock.lock(userId);
        Habit habit = ownHabit(userId, habitId);
        List<Habit> order = new ArrayList<>(habits.findByUserIdAndDeletedAtIsNullOrderByPosition(userId));
        order.removeIf(other -> other.getId().equals(habitId));
        int at = order.size();
        for (int i = 0; i < order.size(); i++) {
            if (order.get(i).getId().equals(beforeHabitId)) {
                at = i;
            }
        }
        order.add(at, habit);
        for (int i = 0; i < order.size(); i++) {
            order.get(i).setPosition(i + 1);
        }
    }

    /** Someone else's habit, or a deleted one, is 404, the same as one that doesn't exist. */
    private Habit ownHabit(long userId, long habitId) {
        return habits.findById(habitId).filter(h -> h.getUserId().equals(userId) && !h.isDeleted())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such habit"));
    }

    /** A habit is due on days or has a goal, never both. */
    private static void requireEitherGoalOrDays(HabitRequest request) {
        if (request.goal() != null && request.days() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A habit has days or a goal, not both");
        }
    }

    /** A goal habit has no days; a habit on days with none given is due every day. */
    private static Set<DayOfWeek> daysFor(HabitRequest request) {
        if (request.goal() != null) {
            return EnumSet.noneOf(DayOfWeek.class);
        }
        return request.days() == null ? EnumSet.allOf(DayOfWeek.class) : request.days();
    }

    /** No stat ticked means the stat of the player's class: a habit always trains something. */
    private Set<Stat> statsOrMainStat(Set<Stat> stats, AppUser user) {
        if (stats != null && !stats.isEmpty()) {
            return stats;
        }
        return Set.of(classes.findById(user.getClassCode()).orElseThrow().getMainStat());
    }

    private void requireRoomForAnotherActiveHabit(long userId) {
        if (habits.countByUserIdAndActiveTrue(userId) >= Rewards.MAX_ACTIVE_HABITS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "At most %d habits can be active".formatted(Rewards.MAX_ACTIVE_HABITS));
        }
    }

    /**
     * Puts the player's switched-on habits that are due on {@code today} on that day's list.
     * Running it again changes nothing (ON CONFLICT). A habit whose questline's deadline has
     * passed is switched off first: it had its last day.
     */
    public void generateFor(Long userId, LocalDate today) {
        jdbc.sql("""
                UPDATE habit h SET active = false
                FROM questline q
                WHERE q.id = h.questline_id AND h.user_id = :userId AND h.active AND q.deadline < :today
                """)
                .param("userId", userId)
                .param("today", today)
                .update();
        jdbc.sql("""
                INSERT INTO habit_instance (habit_id, user_id, period_start, status, goal)
                SELECT h.id, h.user_id, :today, 'OPEN', h.goal_per IS NOT NULL
                FROM habit h
                WHERE h.user_id = :userId AND h.active
                  AND (h.goal_per IS NOT NULL
                       OR EXISTS (SELECT 1 FROM habit_day d WHERE d.habit_id = h.id AND d.day = :day))
                ON CONFLICT DO NOTHING
                """)
                .param("userId", userId)
                .param("today", today)
                .param("day", today.getDayOfWeek().name())
                .update();
    }

    /**
     * Copies the class's starter habits to a new player, with the stats each one trains, due every
     * day, and puts them on today's list. A starter habit without stats gets the class's main stat
     * (LEFT JOIN and COALESCE), so no habit trains nothing. ON CONFLICT: running it twice changes
     * nothing.
     */
    @Transactional
    public void addStarterHabits(AppUser user) {
        jdbc.sql("""
            INSERT INTO habit (user_id, title, description, difficulty, position, created_at)
            SELECT :userId, sh.title, sh.description, sh.difficulty, row_number() OVER (ORDER BY sh.title), :now
            FROM starter_habit sh
            WHERE sh.class_code = :classCode
            ON CONFLICT DO NOTHING
            """)
            .param("userId", user.getId())
            .param("classCode", user.getClassCode())
            .param("now", clock.instant().atOffset(ZoneOffset.UTC))
            .update();
        jdbc.sql("""
            INSERT INTO habit_stat (habit_id, stat_code)
            SELECT h.id, COALESCE(shs.stat_code, c.main_stat)
            FROM habit h
            JOIN starter_habit sh ON sh.class_code = :classCode AND sh.title = h.title
            JOIN player_class c ON c.code = sh.class_code
            LEFT JOIN starter_habit_stat shs ON shs.class_code = sh.class_code AND shs.title = sh.title
            WHERE h.user_id = :userId AND h.deleted_at IS NULL
            ON CONFLICT DO NOTHING
            """)
            .param("userId", user.getId())
            .param("classCode", user.getClassCode())
            .update();
        jdbc.sql("""
            INSERT INTO habit_day (habit_id, day)
            SELECT h.id, d.day
            FROM habit h
            JOIN starter_habit sh ON sh.class_code = :classCode AND sh.title = h.title
            CROSS JOIN (VALUES ('MONDAY'), ('TUESDAY'), ('WEDNESDAY'), ('THURSDAY'), ('FRIDAY'),
                               ('SATURDAY'), ('SUNDAY')) AS d (day)
            WHERE h.user_id = :userId AND h.deleted_at IS NULL
            ON CONFLICT DO NOTHING
            """)
            .param("userId", user.getId())
            .param("classCode", user.getClassCode())
            .update();
        generateFor(user.getId(), user.today(clock));
    }

    /**
     * Switching off keeps today's instance; the generator skips the habit from tomorrow.
     * Switching on puts the habit on today's list at once if it is due today, without waiting for
     * the daily reset, and counts against the limit of active habits like a new one. One that its
     * questline's deadline had switched off leaves the questline, and goes on without it.
     */
    @Transactional
    public Habit setActive(Long userId, Long habitId, boolean active) {
        playerLock.lock(userId);
        Habit habit = ownHabit(userId, habitId);
        if (active && !habit.getActive()) {
            requireRoomForAnotherActiveHabit(userId);
        }
        habit.setActive(active);
        if (active) {
            LocalDate today = users.findById(userId).orElseThrow().today(clock);
            if (hadItsLastDay(habit, today)) {
                habit.leaveQuestline();
            }
            putOnTodaysList(userId, today);
        }
        return habit;
    }

    /** Whether its questline's deadline has passed. */
    private boolean hadItsLastDay(Habit habit, LocalDate today) {
        return habit.getQuestlineId() != null
                && jdbc.sql("SELECT deadline < :today FROM questline WHERE id = :id")
                        .param("today", today)
                        .param("id", habit.getQuestlineId())
                        .query(Boolean.class)
                        .single();
    }

    /**
     * Dirty checking would write a habit's change only on commit, and the generator's SQL runs
     * before that: without the flush it would still see the habit as it was.
     */
    private void putOnTodaysList(long userId, LocalDate today) {
        habits.flush();
        generateFor(userId, today);
    }

    /**
     * Puts a habit into a questline, or takes it out with null. In one, it lasts as long as the
     * questline; it is switched on if it was off (no place for one more: 400). Taken out, it stays
     * as it is, on or off. The caller holds the player's lock and has checked the questline.
     */
    @Transactional
    public void setQuestline(long userId, long habitId, Long questlineId) {
        Habit habit = ownHabit(userId, habitId);
        if (questlineId == null) {
            habit.leaveQuestline();
            return;
        }
        if (!habit.getActive()) {
            requireRoomForAnotherActiveHabit(userId);
        }
        habit.joinQuestline(questlineId);
        putOnTodaysList(userId, users.findById(userId).orElseThrow().today(clock));
    }

    /** The habits in these questlines, by questline. */
    @Transactional(readOnly = true)
    public Map<Long, List<QuestlineHabit>> inQuestlines(List<Long> questlineIds) {
        if (questlineIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Integer> timesDone = new HashMap<>();
        jdbc.sql("""
                SELECT h.id, COUNT(*) AS times
                FROM habit h
                JOIN questline q ON q.id = h.questline_id
                JOIN habit_instance i ON i.habit_id = h.id AND i.period_start >= q.started_on
                JOIN activity a ON a.habit_instance_id = i.id
                WHERE h.questline_id IN (:ids)
                GROUP BY h.id
                """)
                .param("ids", questlineIds)
                .query(rs -> {
                    timesDone.put(rs.getLong("id"), rs.getInt("times"));
                });
        return habits.findByQuestlineIdInOrderByPosition(questlineIds).stream()
                .collect(Collectors.groupingBy(Habit::getQuestlineId, Collectors.mapping(
                        habit -> new QuestlineHabit(habit.getId(), habit.getTitle(), habit.getDays(), habit.getGoal(),
                                habit.getActive(), timesDone.getOrDefault(habit.getId(), 0)),
                        Collectors.toList())));
    }

    /**
     * The questline is finished or has failed, and its habits end with it: switched off and out of
     * it. Today's item goes too unless it is done, so it can't be missed once the goal is reached.
     * The player can switch one back on and go on with it.
     */
    @Transactional
    public void endWithQuestline(long questlineId, LocalDate today) {
        for (Habit habit : habits.findByQuestlineIdInOrderByPosition(List.of(questlineId))) {
            habit.setActive(false);
            habit.leaveQuestline();
            deleteOpenItem(habit.getId(), today);
        }
    }

    private void deleteOpenItem(long habitId, LocalDate day) {
        jdbc.sql("DELETE FROM habit_instance WHERE habit_id = :habitId AND period_start = :day AND status = 'OPEN'")
                .param("habitId", habitId)
                .param("day", day)
                .update();
    }

    /**
     * Checks off one of today's habits and pays for it. Done already: the same answer again,
     * with the reward rebuilt from what was paid the first time.
     *
     * <p>A goal habit's item is tapped instead, when the client names the tap with a
     * {@code tapId}: every new tapId counts once more and pays like a tick, and a tapId seen
     * before gets its first answer again. A habit on days ignores the tapId.
     *
     * <p>The lock comes first, so the instance is read after any other completion of it has
     * finished: a second tap sees DONE, never a stale OPEN.
     */
    @Transactional
    public HabitCompletion complete(Long userId, Long instanceId, UUID tapId) {
        playerLock.lock(userId);
        HabitInstance instance = habitInstances.findById(instanceId).filter(i -> i.getUserId().equals(userId))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such habit today"));
		Habit habit = habits.findById(instance.getHabitId()).orElseThrow();
        LocalDate today = users.findById(userId).orElseThrow().today(clock);

        if (tapId != null && habit.getGoal() != null) {
            return tap(userId, instance, habit, tapId, today);
        }

        if (instance.getStatus().equals("FAILED")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Habit instance is already marked as FAILED");
        } else if (instance.getStatus().equals("SKIPPED")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Habit instance was skipped");
        } else if (instance.getStatus().equals("OPEN") && !instance.getPeriodStart().equals(today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Habit instance is not for today");
        }

        // DONE falls through: the activity service finds the activity it recorded then.
        var result = activityService.complete(userId, Completion.habit(instanceId, habit.getTitle(),
                habit.getDifficulty(), habit.getStats(), instance.getPeriodStart(), timesInARow(userId, instanceId, today)));
        if (result.created()) {
            int opened = jdbc.sql("""
                    UPDATE habit_instance SET status = 'DONE', completed_at = :at
                    WHERE id = :id AND status = 'OPEN'
                    """)
                    .param("at", result.activity().getCreatedAt().atOffset(ZoneOffset.UTC))
                    .param("id", instanceId)
                    .update();
            // DONE without an activity of its own: before V8, a logged activity could complete a
            // habit by matching it. That habit was paid then; the exception rolls this payment back.
            if (opened == 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Habit instance is already done");
            }
            if (habit.getGoal() != null) {
                // Whether or not the tick itself paid XP: the daily pay limit does not cover the goal.
                habitGoals.payIfMet(userId, habit, instance.getPeriodStart(), result.activity().getId(),
                        result.activity().getCreatedAt());
                // The reward read again, so the goal's Aura is in it.
                return new HabitCompletion(view(userId, instanceId, today),
                        activityService.rewardOf(result.activity().getId()));
            }
        }
        return new HabitCompletion(view(userId, instanceId, today), result.reward());
	}

    /**
     * The habit's streak as it stands, in times done: a goal's weeks or months count as many times
     * as the goal asks for in each.
     */
    private int timesInARow(Long userId, Long instanceId, LocalDate today) {
        TodayHabit habit = view(userId, instanceId, today);
        return habit.goal() == null ? habit.streak() : habit.streak() * habit.goal().times();
    }

    /** One tap of a goal habit's item of today; see {@link #complete}. Under the player's lock. */
    private HabitCompletion tap(Long userId, HabitInstance instance, Habit habit, UUID tapId, LocalDate today) {
        if (instance.getStatus().equals("FAILED")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Habit instance is already marked as FAILED");
        } else if (instance.getStatus().equals("SKIPPED")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Habit instance was skipped");
        } else if (!instance.getPeriodStart().equals(today)) {
            // Done or not: a tap counts for today only.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Habit instance is not for today");
        }

        long instanceId = instance.getId();
        var result = activityService.complete(userId, Completion.goalHabitTap(instanceId, tapId, habit.getTitle(),
                habit.getDifficulty(), habit.getStats(), today, timesInARow(userId, instanceId, today)));
        if (!result.created()) {
            return new HabitCompletion(view(userId, instanceId, today), result.reward());
        }
        // The first tap marks the day DONE; the later ones find it DONE already, which is fine.
        jdbc.sql("""
                UPDATE habit_instance SET status = 'DONE', completed_at = :at
                WHERE id = :id AND status = 'OPEN'
                """)
                .param("at", result.activity().getCreatedAt().atOffset(ZoneOffset.UTC))
                .param("id", instanceId)
                .update();
        habitGoals.payIfMet(userId, habit, today, result.activity().getId(), result.activity().getCreatedAt());
        // The reward read again, so the goal's Aura is in it.
        return new HabitCompletion(view(userId, instanceId, today),
                activityService.rewardOf(result.activity().getId()));
    }

    /**
     * Each habit's current streak, counted the way its kind of habit counts; the view picks by
     * whether the habit has a goal.
     * <p>
     * A habit on days: its DONE days since the last day it was missed (all of them if it never
     * was). A habit is on a day's list only when it is due, so its instances are exactly the days
     * it was due: a day it wasn't due, or a day after it was switched off, neither counts nor
     * breaks the streak. (Switching off keeps today's item, so today can still be missed.) Only the
     * daily reset marks a day FAILED, so an unfinished today doesn't break it.
     * <p>
     * A goal habit: its weeks or months in a row that met the goal. The periods are the distinct
     * periods of its current span that have an instance, and a period is met when
     * {@code habit_goal_met} has it. The streak is the met periods after the last unmet period
     * before the current one. The current period never breaks the streak, and counts once met; a
     * period with no instance (switched off) is not in the list, so it neither counts nor breaks;
     * nor does an unmet one with a day in stone in it (V46).
     * The dates are cast to a timestamp so the session time zone plays no part.
     */
    private static final String STREAKS = """
            WITH last_missed AS (
                SELECT habit_id, MAX(period_start) AS day
                FROM habit_instance
                WHERE user_id = :userId AND status = 'FAILED'
                GROUP BY habit_id
            ), day_streaks AS (
                SELECT i.habit_id, COUNT(*) AS length
                FROM habit_instance i
                LEFT JOIN last_missed m ON m.habit_id = i.habit_id
                WHERE i.user_id = :userId AND i.status = 'DONE' AND (m.day IS NULL OR i.period_start > m.day)
                GROUP BY i.habit_id
            ), goal_periods AS (
                SELECT DISTINCT i.habit_id,
                       date_trunc(lower(h.goal_per), CAST(i.period_start AS timestamp))::date AS start,
                       date_trunc(lower(h.goal_per), CAST(:today AS timestamp))::date AS current_start,
                       EXISTS (SELECT 1 FROM habit_goal_met g
                               WHERE g.habit_id = i.habit_id AND g.per = h.goal_per
                                 AND g.period_start = date_trunc(lower(h.goal_per),
                                                                 CAST(i.period_start AS timestamp))::date) AS met,
                       EXISTS (SELECT 1 FROM petrification p
                               WHERE p.user_id = i.user_id
                                 AND date_trunc(lower(h.goal_per), CAST(i.period_start AS timestamp))
                                     BETWEEN date_trunc(lower(h.goal_per), CAST(p.from_day AS timestamp))
                                         AND date_trunc(lower(h.goal_per),
                                                        CAST(COALESCE(p.woken_on, p.until_day) AS timestamp))) AS in_stone
                FROM habit_instance i
                JOIN habit h ON h.id = i.habit_id
                WHERE i.user_id = :userId AND h.goal_per IS NOT NULL
            ), goal_last_miss AS (
                SELECT habit_id, MAX(start) AS start
                FROM goal_periods
                WHERE NOT met AND start < current_start AND NOT in_stone
                GROUP BY habit_id
            ), goal_streaks AS (
                SELECT p.habit_id, COUNT(*) AS length
                FROM goal_periods p
                LEFT JOIN goal_last_miss m ON m.habit_id = p.habit_id
                WHERE p.met AND (m.start IS NULL OR p.start > m.start)
                GROUP BY p.habit_id
            )
            """;

    /** One instance as the client sees it: the habit's fields, its stats in order, the status and the streak. */
    private static final String VIEW = STREAKS + """
            SELECT i.id AS instance_id, h.id AS habit_id, h.title, h.difficulty, i.status,
                   COALESCE(CASE WHEN h.goal_per IS NULL THEN ds.length ELSE gs.length END, 0) AS streak,
                   h.goal_times, h.goal_per,
                   CASE WHEN h.goal_per IS NULL THEN 0 ELSE
                       (SELECT COUNT(*) FROM activity a JOIN habit_instance d ON d.id = a.habit_instance_id
                        WHERE d.habit_id = h.id AND d.status = 'DONE' AND d.period_start <= :today
                          AND d.period_start >= date_trunc(lower(h.goal_per), CAST(:today AS timestamp))::date)
                   END AS progress,
                   (SELECT COUNT(*) FROM activity a WHERE a.habit_instance_id = i.id) AS taps_today,
                   EXISTS (SELECT 1 FROM habit_goal_met g
                           WHERE g.habit_id = h.id AND g.per = h.goal_per
                             AND g.period_start = date_trunc(lower(h.goal_per), CAST(:today AS timestamp))::date)
                       AS goal_met,
                   ARRAY(SELECT hs.stat_code FROM habit_stat hs JOIN stat st ON st.code = hs.stat_code
                         WHERE hs.habit_id = h.id ORDER BY st.position) AS stats
            FROM habit_instance i
            JOIN habit h ON h.id = i.habit_id
            LEFT JOIN day_streaks ds ON ds.habit_id = i.habit_id
            LEFT JOIN goal_streaks gs ON gs.habit_id = i.habit_id
            """;

    /** By hand, not a record mapper: the stats come as a SQL array. */
    private static TodayHabit toTodayHabit(ResultSet rs, int rowNum) throws SQLException {
        return new TodayHabit(rs.getLong("instance_id"), rs.getLong("habit_id"), rs.getString("title"),
                Difficulty.valueOf(rs.getString("difficulty")), stats(rs.getArray("stats")),
                rs.getString("status"), rs.getInt("streak"), goal(rs), rs.getInt("progress"),
                rs.getBoolean("goal_met"), rs.getInt("taps_today"));
    }

    private static Goal goal(ResultSet rs) throws SQLException {
        String per = rs.getString("goal_per");
        return per == null ? null : new Goal(rs.getInt("goal_times"), GoalPeriod.valueOf(per));
    }

    private static List<Stat> stats(Array array) throws SQLException {
        return Arrays.stream((String[]) array.getArray()).map(Stat::valueOf).toList();
    }

    @Transactional(readOnly = true)
    public List<TodayHabit> todayInstances(Long userId) {
        LocalDate today = users.findById(userId).orElseThrow().today(clock);
        // A deleted habit's day that was done stays in the records, but not on the list.
        return jdbc.sql(VIEW + "WHERE i.user_id = :userId AND i.period_start = :today AND h.deleted_at IS NULL "
                        + "ORDER BY h.position")
                .param("userId", userId)
                .param("today", today)
                .query(HabitService::toTodayHabit)
                .list();
    }

    private TodayHabit view(Long userId, Long instanceId, LocalDate today) {
        return jdbc.sql(VIEW + "WHERE i.user_id = :userId AND i.id = :instanceId")
                .param("userId", userId)
                .param("today", today)
                .param("instanceId", instanceId)
                .query(HabitService::toTodayHabit)
                .single();
    }

    private void awardAura(Long userId, Integer amount, String source,
                    LocalDate yesterday, OffsetDateTime now) {
        jdbc.sql("""
            INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
            VALUES (:userId, 'AURA', :amount, :source, :yesterday, :now)
            ON CONFLICT DO NOTHING
        """)
        .param("userId", userId)
        .param("amount", amount)
        .param("source", source)
        .param("yesterday", yesterday)
        .param("now", now)
        .update();
    }

    @Transactional
    public void rollOver(Long userId) {
        // The same lock a completion takes: one still running from before midnight finishes
        // first, so the day is judged with it, not against it.
        playerLock.lock(userId);
        LocalDate today = users.findById(userId).orElseThrow().today(clock);
        LocalDate yesterday = today.minusDays(1);
        OffsetDateTime now = clock.instant().atOffset(ZoneOffset.UTC);

        // A goal habit has no fixed days, so an unticked day of it is skipped, not failed. The
        // item's own mode counts, not the habit's now: a day keeps the mode it had. Nor does a day
        // in stone fail: it neither counts in a streak nor breaks one.
        jdbc.sql("""
            UPDATE habit_instance i
            SET status = 'SKIPPED'
            WHERE (i.goal OR EXISTS (SELECT 1 FROM petrification p WHERE p.user_id = i.user_id
                                     AND i.period_start BETWEEN p.from_day AND COALESCE(p.woken_on, p.until_day)))
            AND i.user_id = :userId
            AND i.status = 'OPEN'
            AND i.period_start < :today
        """)
        .param("userId", userId)
        .param("today", today)
        .update();

        jdbc.sql("""
            UPDATE habit_instance
            SET status = 'FAILED'
            WHERE user_id = :userId
            AND status = 'OPEN'
            AND period_start < :today
        """)
        .param("userId", userId)
        .param("today", today)
        .update();

        // Only habits on days judge the day; a goal habit's tick only saves it from a fall.
        DayResult result = jdbc.sql("""
            SELECT COUNT(*) FILTER (WHERE NOT i.goal) AS total,
                   COUNT(*) FILTER (WHERE NOT i.goal AND i.status = 'DONE') AS done,
                   COUNT(*) FILTER (WHERE i.goal AND i.status = 'DONE') AS goal_ticks
            FROM habit_instance i
            WHERE i.user_id = :userId
            AND i.period_start = :yesterday
        """)
        .param("userId", userId)
        .param("yesterday", yesterday)
        .query(DayResult.class)
        .single();

        if (result.total() > 0 && result.done() == result.total()) {
            awardAura(userId, Rewards.PERFECT_DAY_AURA, "PERFECT_DAY", yesterday, now);
        } else if (result.total() > 0 && result.done() == 0 && result.goalTicks() == 0
                && !petrification.wasStoneOn(userId, yesterday) && !alreadyFallen(userId, yesterday)) {
            // A fall: it costs a part of the player's Aura, and the Monastery offers a reflection that
            // wins some back. Without Aura it costs nothing, but it is written down as a fall too.
            awardAura(userId, -Rewards.auraLostInAFall(auraOf(userId)), "MISSED_DAY", yesterday, now);
        }

        generateFor(userId, today);
    }

    private long auraOf(Long userId) {
        return jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM xp_event WHERE user_id = :userId AND stat = 'AURA'")
            .param("userId", userId)
            .query(Long.class)
            .single();
    }

    /**
     * Whether a fall before {@code day} still lasts: no habit has been done since. Missed days in
     * a row are one fall, so two weeks away cost as much as one day.
     */
    private boolean alreadyFallen(Long userId, LocalDate day) {
        return jdbc.sql("""
            SELECT EXISTS (
                SELECT 1 FROM xp_event fall
                WHERE fall.user_id = :userId AND fall.source = 'MISSED_DAY' AND fall.period_start < :day
                AND NOT EXISTS (
                    SELECT 1 FROM habit_instance i
                    WHERE i.user_id = fall.user_id AND i.status = 'DONE'
                    AND i.period_start > fall.period_start AND i.period_start < :day))
        """)
        .param("userId", userId)
        .param("day", day)
        .query(Boolean.class)
        .single();
    }

}
