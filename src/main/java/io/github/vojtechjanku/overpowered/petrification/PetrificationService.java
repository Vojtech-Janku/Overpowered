package io.github.vojtechjanku.overpowered.petrification;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;
import io.github.vojtechjanku.overpowered.user.PlayerLock;

/**
 * Petrification: a player who takes a break turns to stone in the Monastery's chamber until a day
 * they pick, that day included. A statue can do nothing that pays, and loses nothing: no fall, no
 * broken streak, no questline failed behind its back. It wakes by itself the day after, or earlier
 * by hand, and must then stay awake for a week before the next time. The day it wakes is an
 * ordinary day either way: who wakes by hand has chosen to be back.
 *
 * <p>Days are the player's own ({@code AppUser.today}). Whoever judges a day asks this service
 * whether the player spent it in stone; nothing is written for the days themselves.
 */
@Service
public class PetrificationService {

    private final AppUserRepository users;
    private final PlayerLock playerLock;
    private final JdbcClient jdbc;
    private final Clock clock;

    public PetrificationService(AppUserRepository users, PlayerLock playerLock, JdbcClient jdbc, Clock clock) {
        this.users = users;
        this.playerLock = playerLock;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /**
     * {@code until}, the last day in stone, and {@code reason} are null while the player is awake.
     * {@code today} and {@code latest} are the first and the last day they may pick, and
     * {@code availableFrom} the day they may go in again, null when they may go in now.
     * {@code woken} holds the reason of a statue that woke up, until the player has read it.
     */
    public record PetrificationView(LocalDate until, String reason, LocalDate today, LocalDate latest,
                                    LocalDate availableFrom, String woken) { }

    private record Statue(long userId, String reason) { }

    /** {@code untilDay} is the last day in stone. Woken by hand on {@code wokenOn}, it is the day before. */
    private record Stone(long id, LocalDate fromDay, LocalDate untilDay, LocalDate wokenOn, String reason, boolean seen) {

        boolean lasts(LocalDate today) {
            return wokenOn == null && !today.isAfter(untilDay);
        }

        LocalDate firstDayAwake() {
            return wokenOn == null ? untilDay.plusDays(1) : wokenOn;
        }
    }

    @Transactional(readOnly = true)
    public PetrificationView view(long userId) {
        LocalDate today = today(userId);
        LocalDate latest = today.plusDays(Rewards.PETRIFICATION_MAX_DAYS_AHEAD);
        Stone last = lastOf(userId).orElse(null);
        if (last == null) {
            return new PetrificationView(null, null, today, latest, null, null);
        }
        if (last.lasts(today)) {
            return new PetrificationView(last.untilDay(), last.reason(), today, latest, null, null);
        }
        LocalDate next = last.firstDayAwake().plusDays(Rewards.PETRIFICATION_DAYS_AWAKE);
        return new PetrificationView(null, null, today, latest, today.isBefore(next) ? next : null,
                last.seen() ? null : last.reason());
    }

    /**
     * Turns the player to stone, today included: what they did today counts, and what they did not
     * is not held against them. 400 for a day before today or too far ahead; 409 for a statue, and
     * for a player who has not been awake for a week.
     */
    @Transactional
    public PetrificationView petrify(long userId, LocalDate until, String reason) {
        playerLock.lock(userId);
        PetrificationView now = view(userId);
        if (now.until() != null) {
            throw conflict("Already petrified");
        }
        if (now.availableFrom() != null) {
            throw conflict("The chamber opens again on %s".formatted(now.availableFrom()));
        }
        if (until.isBefore(now.today()) || until.isAfter(now.latest())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The last day must be from today to %d days ahead".formatted(Rewards.PETRIFICATION_MAX_DAYS_AHEAD));
        }
        jdbc.sql("""
                INSERT INTO petrification (user_id, from_day, until_day, reason, created_at)
                VALUES (:userId, :today, :until, :reason, :now)
                """)
                .param("userId", userId)
                .param("today", now.today())
                .param("until", until)
                .param("reason", reason.strip())
                .param("now", clock.instant().atOffset(ZoneOffset.UTC))
                .update();
        return view(userId);
    }

    /**
     * Wakes the statue before its time. Yesterday was its last day in stone; today counts again. On
     * the day they went in it was a mistake, so it is taken back as if it never happened. 409 when
     * the player is awake.
     */
    @Transactional
    public PetrificationView wake(long userId) {
        playerLock.lock(userId);
        LocalDate today = today(userId);
        Stone stone = lastOf(userId).filter(s -> s.lasts(today)).orElseThrow(() -> conflict("Not petrified"));
        if (stone.fromDay().equals(today)) {
            jdbc.sql("DELETE FROM petrification WHERE id = :id").param("id", stone.id()).update();
        } else {
            jdbc.sql("UPDATE petrification SET woken_on = :today, until_day = :yesterday WHERE id = :id")
                    .param("today", today)
                    .param("yesterday", today.minusDays(1))
                    .param("id", stone.id())
                    .update();
        }
        return view(userId);
    }

    /** The player has read their reason again. A statue has not woken yet, so nothing changes for one. */
    @Transactional
    public void seen(long userId) {
        jdbc.sql("""
                UPDATE petrification SET seen_at = :now
                WHERE user_id = :userId AND seen_at IS NULL AND (woken_on IS NOT NULL OR until_day < :today)
                """)
                .param("now", clock.instant().atOffset(ZoneOffset.UTC))
                .param("userId", userId)
                .param("today", today(userId))
                .update();
    }

    /** 409 for a statue. Every deed that pays or costs asks this first, under the player's lock. */
    @Transactional(readOnly = true)
    public void requireFlesh(long userId) {
        LocalDate today = today(userId);
        if (lastOf(userId).filter(stone -> stone.lasts(today)).isPresent()) {
            throw conflict("You are petrified");
        }
    }

    /** Which of these players are statues at this moment, each by their own day, with the reason they gave. */
    @Transactional(readOnly = true)
    public Map<Long, String> statuesAmong(Collection<Long> userIds) {
        Map<Long, LocalDate> todays = users.findAllById(userIds).stream()
                .collect(Collectors.toMap(user -> user.getId(), user -> user.today(clock)));
        if (todays.isEmpty()) {
            return Map.of();
        }
        List<Object[]> players = todays.entrySet().stream()
                .map(entry -> new Object[] {entry.getKey(), entry.getValue()})
                .toList();
        return jdbc.sql("""
                SELECT p.user_id, p.reason FROM petrification p
                JOIN (VALUES :players) AS player (id, today) ON player.id = p.user_id
                WHERE p.woken_on IS NULL AND player.today <= p.until_day
                """)
                .param("players", players)
                .query(Statue.class)
                .stream()
                .collect(Collectors.toMap(Statue::userId, Statue::reason));
    }

    /** Whether the player spent {@code day} in stone, the day they went in included. */
    @Transactional(readOnly = true)
    public boolean wasStoneOn(long userId, LocalDate day) {
        return daysInStone(userId, day, day) > 0;
    }

    /** How many of the days from {@code first} to {@code last}, both included, the player spent in stone. */
    @Transactional(readOnly = true)
    public int daysInStone(long userId, LocalDate first, LocalDate last) {
        return jdbc.sql("""
                SELECT COALESCE(SUM(GREATEST(0,
                           LEAST(until_day, CAST(:last AS date))
                           - GREATEST(from_day, CAST(:first AS date)) + 1)), 0)
                FROM petrification
                WHERE user_id = :userId
                """)
                .param("userId", userId)
                .param("first", first)
                .param("last", last)
                .query(Integer.class)
                .single();
    }

    private Optional<Stone> lastOf(long userId) {
        return jdbc.sql("""
                SELECT id, from_day, until_day, woken_on, reason, seen_at IS NOT NULL AS seen
                FROM petrification
                WHERE user_id = :userId
                ORDER BY from_day DESC
                LIMIT 1
                """)
                .param("userId", userId)
                .query(Stone.class)
                .optional();
    }

    private LocalDate today(long userId) {
        return users.findById(userId).orElseThrow().today(clock);
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
