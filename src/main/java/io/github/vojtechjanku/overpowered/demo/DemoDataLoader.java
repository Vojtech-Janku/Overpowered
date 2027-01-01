package io.github.vojtechjanku.overpowered.demo;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import io.github.vojtechjanku.overpowered.activity.ActivityService.Completion;
import io.github.vojtechjanku.overpowered.aurafarm.FlexService;
import io.github.vojtechjanku.overpowered.guild.GuildService;
import io.github.vojtechjanku.overpowered.habit.Habit;
import io.github.vojtechjanku.overpowered.habit.HabitRepository;
import io.github.vojtechjanku.overpowered.habit.HabitService;
import io.github.vojtechjanku.overpowered.mission.MissionService;
import io.github.vojtechjanku.overpowered.mission.MissionService.Mission;
import io.github.vojtechjanku.overpowered.progression.Difficulty;
import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.progression.Stat;
import io.github.vojtechjanku.overpowered.progression.StatXp;
import io.github.vojtechjanku.overpowered.quest.QuestService;
import io.github.vojtechjanku.overpowered.user.AppUser;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;
import io.github.vojtechjanku.overpowered.user.RegistrationRequest;
import io.github.vojtechjanku.overpowered.user.RegistrationService;
import io.github.vojtechjanku.overpowered.wager.WagerService;

/**
 * The demo player (demo / demo123) and two guildmates, so that every place has something to
 * show. The past is written with SQL, because the services always write "now"; today's part goes
 * through the services. One transaction: a failed start leaves nothing half-written.
 *
 * <p>The texts (quest titles, flexes, the reflection) are placeholders for the owner to replace.
 */
@Component
@Profile("demo")
class DemoDataLoader implements ApplicationRunner {

    private static final ZoneId PRAGUE = ZoneId.of("Europe/Prague");

    private final AppUserRepository users;
    private final RegistrationService registration;
    private final HabitRepository habits;
    private final HabitService habitService;
    private final QuestService questService;
    private final MissionService missionService;
    private final FlexService flexService;
    private final GuildService guildService;
    private final WagerService wagerService;
    private final JdbcClient jdbc;
    private final Clock clock;

    DemoDataLoader(AppUserRepository users, RegistrationService registration, HabitRepository habits,
                   HabitService habitService, QuestService questService, MissionService missionService,
                   FlexService flexService, GuildService guildService, WagerService wagerService,
                   JdbcClient jdbc, Clock clock) {
        this.users = users;
        this.registration = registration;
        this.habits = habits;
        this.habitService = habitService;
        this.questService = questService;
        this.missionService = missionService;
        this.flexService = flexService;
        this.guildService = guildService;
        this.wagerService = wagerService;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.findByUsername("demo").isPresent()) {
            return;
        }
        LocalDate today = LocalDate.now(clock.withZone(PRAGUE));

        // One letter a day, oldest first, ending yesterday: D every habit done, P some done,
        // F none done (a fall). The demo player registered on the first day: day 10 today.
        AppUser demo = register("demo", "demo123", "Demo", "FIGHTER");
        addHistory(demo, "DFDDPFDDD", true);
        AppUser dude = register("dude", "dude123", "DuDe", "SORCERER");
        addHistory(dude, "DDDDD", false);
        AppUser mate = register("mate", "mate123", "mate", "BARD");
        addHistory(mate, "DDPDD", false);

        // The first fall, 8 days ago, got its reflection the day after. The second one,
        // 4 days ago, is still open, so the Monastery shows the reflection form.
        reflectOnFall(demo.getId(), today.minusDays(8),
                "Worked late and went to bed without doing anything. Next time the habits come in the morning, before work can take the evening.",
                "Steel your body and overcome any obstacle.");

        // A practice before the open fall charged the Fighter's skill, and one yesterday the Bard's,
        // so a visitor can try a skill at once. The Sorcerer's waits for the Monastery.
        pastPractice(demo.getId(), today.minusDays(5));
        pastPractice(mate.getId(), today.minusDays(1));

        pastQuest(demo.getId(), "Assemble the new bookshelf", Difficulty.HARD, Set.of(Stat.STR, Stat.DEX), today.minusDays(7));
        pastQuest(demo.getId(), "Book a dentist appointment", Difficulty.MEDIUM, Set.of(Stat.CHA), today.minusDays(6));
        pastQuest(demo.getId(), "Run 5 km without stopping", Difficulty.HARD, Set.of(Stat.STR, Stat.TEN), today.minusDays(3));

        // Bought a few days ago with that gold, the Market having opened on day 3. The horned
        // helmet is worn; it carries the one buff written so far.
        pastPurchase(demo.getId(), "A helmet with two long curved horns.", true, today.minusDays(2));
        pastPurchase(demo.getId(), "A lantern on a long pole.", false, today.minusDays(2));

        String inviteCode = guildService.create(demo.getId(), "Demo Gorgon").inviteCode();
        guildService.join(dude.getId(), inviteCode);
        guildService.join(mate.getId(), inviteCode);

        // Today, through the services: every one of these hits this week's boss.
        habitService.complete(dude.getId(), habitService.todayInstances(dude.getId()).getFirst().instanceId(), null);
        missionService.complete(mate.getId());
        long sofa = questService.create(demo.getId(), "Carry the old sofa to the recycling yard",
                Difficulty.HARD, Set.of(Stat.STR), null).id();
        questService.complete(demo.getId(), sofa);
        questService.create(demo.getId(), "Learn to do a pull-up", Difficulty.HARD, Set.of(Stat.STR), null);
        questService.create(demo.getId(), "Call grandma", Difficulty.EASY, Set.of(Stat.CHA), null);
        // The demo player's own habits and today's mission are left for the visitor.

        long dudeFlex = flexService.post(dude.getId(), "Read 30 pages tonight.").id();
        flexService.post(mate.getId(), "Drew the view from my window. Finished, not perfect.");
        long demoFlex = flexService.post(demo.getId(), "Three days in a row now.").id();
        flexService.post(demo.getId(), "The sofa is gone. Carried it down four floors.");
        flexService.kudos(dude.getId(), demoFlex);
        flexService.kudos(mate.getId(), demoFlex);
        flexService.kudos(demo.getId(), dudeFlex);

        // A guildmate's wager, waiting for the visitor.
        long dinner = questService.create(dude.getId(), "Cook dinner for someone", Difficulty.MEDIUM,
                Set.of(Stat.DEX, Stat.CHA), null).id();
        wagerService.place(dude.getId(), dinner);
    }

    /** The demo players have picked their class's first silhouette already, so the Aura Farm shows the avatar. */
    private AppUser register(String username, String password, String displayName, String classCode) {
        AppUser user = registration.register(new RegistrationRequest(username, password, displayName,
                "Europe/Prague", classCode, null));
        jdbc.sql("UPDATE app_user SET silhouette = 1 WHERE id = :id").param("id", user.getId()).update();
        return user;
    }

    /**
     * Days of habits, one letter a day. Registration is moved to the first of them, and every
     * habit done gets the activity, XP and gold the service would have written. With missions,
     * every day that wasn't a fall also has today's mission of that day done.
     */
    private void addHistory(AppUser user, String days, boolean withMissions) {
        long userId = user.getId();
        LocalDate today = LocalDate.now(clock.withZone(PRAGUE));
        LocalDate first = today.minusDays(days.length());
        jdbc.sql("UPDATE app_user SET created_at = :at, first_day = :first WHERE id = :userId")
                .param("first", first)
                .param("at", first.atTime(9, 0).atZone(PRAGUE).toOffsetDateTime())
                .param("userId", userId)
                .update();
        List<Habit> userHabits = habits.findByUserIdAndDeletedAtIsNullOrderByPosition(userId);

        for (int i = 0; i < days.length(); i++) {
            LocalDate day = first.plusDays(i);
            char letter = days.charAt(i);
            for (int h = 0; h < userHabits.size(); h++) {
                Habit habit = userHabits.get(h);
                // On a P day only the first habit was done.
                boolean done = letter == 'D' || (letter == 'P' && h == 0);
                long instanceId = jdbc.sql("""
                        INSERT INTO habit_instance (habit_id, user_id, period_start, status, completed_at)
                        VALUES (:habitId, :userId, :day, :status, :completedAt)
                        RETURNING id
                        """)
                        .param("habitId", habit.getId())
                        .param("userId", userId)
                        .param("day", day)
                        .param("status", done ? "DONE" : "FAILED")
                        .param("completedAt", done ? evening(day) : null)
                        .query(Long.class)
                        .single();
                if (done) {
                    var completion = Completion.habit(instanceId, habit.getTitle(), habit.getDifficulty(),
                            habit.getStats(), day, 0);
                    pastActivity(userId, completion, habit.getDifficulty().xpFor(habit.getStats()),
                            habit.getDifficulty().gold(), 0);
                }
            }
            if (letter == 'D' || letter == 'F') {
                // What the daily reset would have paid; it also keeps the reset from paying again.
                jdbc.sql("""
                        INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
                        VALUES (:userId, 'AURA', :amount, :source, :day, :at)
                        """)
                        .param("userId", userId)
                        .param("amount", letter == 'D'
                                ? Rewards.PERFECT_DAY_AURA : -Rewards.auraLostInAFall(auraSoFar(userId)))
                        .param("source", letter == 'D' ? "PERFECT_DAY" : "MISSED_DAY")
                        .param("day", day)
                        .param("at", day.plusDays(1).atStartOfDay(PRAGUE).toOffsetDateTime())
                        .update();
            }
            if (withMissions && letter != 'F') {
                Mission mission = missionService.missionOn(day);
                pastActivity(userId, Completion.mission(mission.text(), mission.statCode(), day),
                        List.of(new StatXp(mission.statCode(), Rewards.MISSION_XP)), Rewards.MISSION_GOLD,
                        Rewards.MISSION_AURA);
            }
        }
    }

    /** A quest created in the morning and done in the evening of a past day. */
    private void pastQuest(long userId, String title, Difficulty difficulty, Set<Stat> stats, LocalDate day) {
        long questId = jdbc.sql("""
                INSERT INTO quest (user_id, title, difficulty, status, position, created_at, completed_at)
                VALUES (:userId, :title, :difficulty, 'DONE',
                        (SELECT COALESCE(MAX(position), 0) + 1 FROM quest WHERE user_id = :userId),
                        :createdAt, :completedAt)
                RETURNING id
                """)
                .param("userId", userId)
                .param("title", title)
                .param("difficulty", difficulty.name())
                .param("createdAt", day.atTime(8, 0).atZone(PRAGUE).toOffsetDateTime())
                .param("completedAt", evening(day))
                .query(Long.class)
                .single();
        for (Stat stat : stats) {
            jdbc.sql("INSERT INTO quest_stat (quest_id, stat_code) VALUES (:questId, :stat)")
                    .param("questId", questId)
                    .param("stat", stat.name())
                    .update();
        }
        pastActivity(userId, Completion.quest(questId, title, difficulty, stats, day),
                difficulty.xpFor(stats), difficulty.gold(), 0);
    }

    /** The day's first practice, and the charge it left on the class skill (MonasteryService). */
    private void pastPractice(long userId, LocalDate day) {
        long activityId = pastActivity(userId, Completion.practice("Breathing, 1 min", day),
                List.of(), 0, Rewards.PRACTICE_AURA);
        jdbc.sql("INSERT INTO skill_charge (activity_id, user_id, created_at) VALUES (:activityId, :userId, :at)")
                .param("activityId", activityId)
                .param("userId", userId)
                .param("at", evening(day))
                .update();
    }

    /**
     * One thing done on a past day, as ActivityService writes it: the activity, its XP, its
     * Aura (a mission's or a practice's) and its gold, if any. Without the Dexterity bonus and the raid hit, which
     * belong to that day's levels and that week's boss. Returns the activity's id.
     */
    private long pastActivity(long userId, Completion completion, List<StatXp> xp, int gold, int aura) {
        OffsetDateTime at = evening(completion.day());
        long activityId = jdbc.sql("""
                INSERT INTO activity (user_id, kind, title, difficulty, day, client_request_id, created_at,
                                      habit_instance_id, quest_id)
                VALUES (:userId, :kind, :title, :difficulty, :day, :requestId, :at, :habitInstanceId, :questId)
                RETURNING id
                """)
                .param("userId", userId)
                .param("kind", completion.kind().name())
                .param("title", completion.title())
                .param("difficulty", completion.difficulty() == null ? null : completion.difficulty().name())
                .param("day", completion.day())
                .param("requestId", completion.requestId())
                .param("at", at)
                .param("habitInstanceId", completion.habitInstanceId())
                .param("questId", completion.questId())
                .query(Long.class)
                .single();
        for (StatXp e : xp) {
            xpEvent(userId, e.stat().name(), e.amount(), "ACTIVITY", activityId, at);
        }
        if (aura != 0) {
            xpEvent(userId, "AURA", aura, completion.kind().name(), activityId, at);
        }
        if (gold != 0) {
            jdbc.sql("""
                    INSERT INTO gold_event (user_id, amount, source, activity_id, created_at)
                    VALUES (:userId, :amount, 'ACTIVITY', :activityId, :at)
                    """)
                    .param("userId", userId)
                    .param("amount", gold)
                    .param("activityId", activityId)
                    .param("at", at)
                    .update();
        }
        return activityId;
    }

    private void xpEvent(long userId, String stat, int amount, String source, long activityId, OffsetDateTime at) {
        jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, activity_id, created_at)
                VALUES (:userId, :stat, :amount, :source, :activityId, :at)
                """)
                .param("userId", userId)
                .param("stat", stat)
                .param("amount", amount)
                .param("source", source)
                .param("activityId", activityId)
                .param("at", at)
                .update();
    }

    /** The history is written day by day, so this is what the player had on the day being written. */
    private long auraSoFar(long userId) {
        return jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM xp_event WHERE user_id = :userId AND stat = 'AURA'")
                .param("userId", userId)
                .query(Long.class)
                .single();
    }

    /** The reflection written the day after the fall, and the Aura it won back. */
    private void reflectOnFall(long userId, LocalDate fallDay, String lesson, String reminder) {
        int lost = jdbc.sql("""
                SELECT -amount FROM xp_event
                WHERE user_id = :userId AND source = 'MISSED_DAY' AND period_start = :fallDay
                """)
                .param("userId", userId)
                .param("fallDay", fallDay)
                .query(Integer.class)
                .single();
        OffsetDateTime at = fallDay.plusDays(1).atTime(21, 0).atZone(PRAGUE).toOffsetDateTime();
        jdbc.sql("""
                INSERT INTO reflection (user_id, fall_day, lesson, reminder, created_at)
                VALUES (:userId, :fallDay, :lesson, :reminder, :at)
                """)
                .param("userId", userId)
                .param("fallDay", fallDay)
                .param("lesson", lesson)
                .param("reminder", reminder)
                .param("at", at)
                .update();
        jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
                VALUES (:userId, 'AURA', :amount, 'ATONEMENT', :fallDay, :at)
                """)
                .param("userId", userId)
                .param("amount", Rewards.auraBackAfterAFall(lost))
                .param("fallDay", fallDay)
                .param("at", at)
                .update();
    }

    /** An item bought on a past day: the payment and the item, as MarketService writes them. */
    private void pastPurchase(long userId, String description, boolean equipped, LocalDate day) {
        OffsetDateTime at = day.atTime(12, 0).atZone(PRAGUE).toOffsetDateTime();
        jdbc.sql("""
                INSERT INTO gold_event (user_id, amount, source, item_id, created_at)
                SELECT :userId, -price, 'PURCHASE', id, :at FROM item WHERE description = :description
                """)
                .param("userId", userId)
                .param("at", at)
                .param("description", description)
                .update();
        jdbc.sql("""
                INSERT INTO player_item (user_id, item_id, slot, equipped, bought_at)
                SELECT :userId, id, slot, :equipped, :at FROM item WHERE description = :description
                """)
                .param("userId", userId)
                .param("equipped", equipped)
                .param("at", at)
                .param("description", description)
                .update();
    }

    private static OffsetDateTime evening(LocalDate day) {
        return day.atTime(18, 0).atZone(PRAGUE).toOffsetDateTime();
    }
}
