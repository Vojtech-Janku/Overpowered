package io.github.vojtechjanku.overpowered.demo;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import io.github.vojtechjanku.overpowered.activity.ActivityService;
import io.github.vojtechjanku.overpowered.guild.GuildService;
import io.github.vojtechjanku.overpowered.habit.HabitService;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;
import io.github.vojtechjanku.overpowered.user.RegistrationRequest;
import io.github.vojtechjanku.overpowered.user.RegistrationService;

@Component
@Profile("demo")
class DemoDataLoader implements ApplicationRunner {

    private final AppUserRepository users;
    private final RegistrationService registration;
    private final HabitService habitService;
    private final GuildService guildService;
    private final ActivityService activityService;
    private final JdbcClient jdbc;
    private final Clock clock;

    DemoDataLoader(AppUserRepository users, RegistrationService registration, Clock clock, GuildService guildService,
                   HabitService habitService, ActivityService activityService, JdbcClient jdbc) {
        this.users = users;
        this.registration = registration;
        this.habitService = habitService;
        this.guildService = guildService;
        this.activityService = activityService;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.findByUsername("demo").isPresent()) {
            return;
        }

        var demo = registration.register(new RegistrationRequest(
            "demo", "demo123", "Demo", 
            "Europe/Prague", "FIGHTER"
        ));

        habitService.addStarterHabits(
            demo.getId(), 
            habitService.starterHabitsFor(demo.getId()).stream().map(hr -> hr.title()).toList()
        );
        String inviteCode = guildService.create(demo.getId(), "Demo Gorgon").inviteCode();

        // generate friends
        var dude = registration.register(new RegistrationRequest(
            "dude", "dude123", "DuDe", 
            "Europe/Prague", "SORCERER"
        ));
        habitService.addStarterHabits(
            dude.getId(), 
            habitService.starterHabitsFor(dude.getId()).stream().map(hr -> hr.title()).toList()
        );
        guildService.join(dude.getId(), inviteCode);

        var mate = registration.register(new RegistrationRequest(
            "mate", "mate123", "mate", 
            "Europe/Prague", "BARD"
        ));
        habitService.addStarterHabits(
            mate.getId(), 
            habitService.starterHabitsFor(mate.getId()).stream().map(hr -> hr.title()).toList()
        );
        guildService.join(mate.getId(), inviteCode);

        addHistory(demo.getId());
        addHistory(dude.getId());
        addHistory(mate.getId());

        // The friends have already hit this week's boss. Running is not one of their habits, so
        // these runs complete nothing. The demo player's own hits are left to the visitor.
        activityService.log(dude.getId(), "RUN", new BigDecimal("30"), UUID.randomUUID(), null);
        activityService.log(mate.getId(), "RUN", new BigDecimal("20"), UUID.randomUUID(), null);
    }

    /**
     * Two weeks of check-offs with one missed day. SQL and not the services, which always write
     * "now". The aura events also keep the daily reset from paying for yesterday a second time.
     */
    private void addHistory(long userId) {
        ZoneId zone = ZoneId.of("Europe/Prague");
        LocalDate today = LocalDate.now(clock.withZone(zone));

        for (int daysAgo = 14; daysAgo >= 1; daysAgo--) {    // stops at 1, so today stays open
            LocalDate day = today.minusDays(daysAgo);
            boolean done = daysAgo != 6;
            OffsetDateTime at = day.atTime(18, 0).atZone(zone).toOffsetDateTime();

            jdbc.sql("""
                    INSERT INTO habit_instance (habit_id, user_id, period_start, status, completed_at)
                    SELECT id, user_id, :day,
                        CASE WHEN :done THEN 'DONE' ELSE 'FAILED' END,
                        CASE WHEN :done THEN CAST(:at AS timestamptz) END
                    FROM habit
                    WHERE user_id = :userId
                    """)
                    .param("userId", userId)
                    .param("day", day)
                    .param("done", done)
                    .param("at", at)
                    .update();

            jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
                VALUES (:userId, 'AURA', :amount, :source, :day, :now)
                ON CONFLICT DO NOTHING
            """)
            .param("userId", userId)
            .param("amount", done ? 10 : -5)
            .param("source", done ? "PERFECT_DAY" : "MISSED_DAY")
            .param("day", day)
            .param("now", at)
            .update();

            // One activity for every habit done that day, at exactly its threshold, like a tap.
            jdbc.sql("""
                    INSERT INTO activity (user_id, activity_type_code, amount, client_request_id,
                                          created_at, habit_instance_id)
                    SELECT i.user_id, h.activity_type_code, h.threshold, gen_random_uuid(),
                           i.completed_at, i.id
                    FROM habit_instance i
                    JOIN habit h ON h.id = i.habit_id
                    WHERE i.user_id = :userId AND i.period_start = :day AND i.status = 'DONE'
                    """)
                    .param("userId", userId)
                    .param("day", day)
                    .update();
        }

        // The XP of all those activities at once: one event per stat the activity type pays.
        jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, activity_id, created_at)
                SELECT a.user_id, s.stat_code, FLOOR(a.amount * s.xp_per_unit)::int, 'ACTIVITY',
                       a.id, a.created_at
                FROM activity a
                JOIN activity_type_stat s ON s.activity_type_code = a.activity_type_code
                WHERE a.user_id = :userId AND FLOOR(a.amount * s.xp_per_unit) > 0
                """)
                .param("userId", userId)
                .update();
    }
}
