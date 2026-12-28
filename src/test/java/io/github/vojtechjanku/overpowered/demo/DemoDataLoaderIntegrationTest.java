package io.github.vojtechjanku.overpowered.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;
import io.github.vojtechjanku.overpowered.aurafarm.FlexService;
import io.github.vojtechjanku.overpowered.habit.HabitService;
import io.github.vojtechjanku.overpowered.progression.StatusService;
import io.github.vojtechjanku.overpowered.quest.QuestService;
import io.github.vojtechjanku.overpowered.skill.SkillService;
import io.github.vojtechjanku.overpowered.wager.WagerService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/**
 * Starting with the demo profile has already run the loader once by the time a test begins. The
 * profile also gives this class its own Spring context, and so its own empty database.
 */
@SpringBootTest
@ActiveProfiles("demo")
@Import(TestcontainersConfiguration.class)
class DemoDataLoaderIntegrationTest {

    @Autowired
    DemoDataLoader loader;

    @Autowired
    HabitService habitService;

    @Autowired
    QuestService questService;

    @Autowired
    FlexService flexService;

    @Autowired
    StatusService statusService;

    @Autowired
    SkillService skillService;

    @Autowired
    WagerService wagerService;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    Clock clock;

    @Test
    void theDemoPlayerHasAHistoryAndOpenHabitsToday() {
        long demo = idOf("demo");

        assertThat(habitService.todayInstances(demo)).hasSize(2).allSatisfy(habit -> {
            assertThat(habit.status()).isEqualTo("OPEN");
            assertThat(habit.streak()).isEqualTo(3);
        });
        // Two quests left open for the visitor, and the sofa carried this morning.
        assertThat(questService.list(demo))
                .extracting(QuestService.QuestView::status)
                .containsExactlyInAnyOrder("OPEN", "OPEN", "DONE");
    }

    @Test
    void theDemoStatusShowsEveryPlace() {
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of("Europe/Prague")));

        var status = statusService.status(idOf("demo"));

        assertThat(status.dayNumber()).isEqualTo(10);
        assertThat(status.marketOpen()).isTrue();
        assertThat(status.fallenDay()).isEqualTo(today.minusDays(4));
        // 6 perfect days, 7 missions, 2 paid flexes, 2 kudos, 1 practice; a fall at 13 Aura with its
        // reflection and one at 40.
        assertThat(status.aura()).isEqualTo(6 * 10 + 7 * 3 + 2 * 2 + 2 + 1 - 2 + 1 - 4);
        // 13 habits, 7 missions, 3 past quests and the sofa, minus the helmet and the lantern.
        assertThat(status.gold()).isEqualTo(13 * 5 + 7 * 5 + (20 + 10 + 20) + 20 - (80 + 50));
        assertThat(status.equipped()).hasSize(1);
        assertThat(status.guild()).isNotNull();
        assertThat(count("SELECT COUNT(*) FROM player_item")).isEqualTo(2);
    }

    /**
     * A past day's practice charged the demo Fighter's and the Bard's skills, so a visitor can try
     * one at once. The Sorcerer didn't practise: his skill shows the way to the Monastery.
     */
    @Test
    void theFighterAndTheBardHaveACharge() {
        assertThat(skillService.view(idOf("demo")).ready()).isTrue();
        assertThat(skillService.view(idOf("mate")).ready()).isTrue();
        assertThat(skillService.view(idOf("dude")).ready()).isFalse();
    }

    @Test
    void theRaidIsHurtButNotOver() {
        // The three things done today: dude's habit, mate's mission and the demo player's sofa.
        assertThat(count("SELECT COUNT(*) FROM raid_hit")).isEqualTo(3);
        assertThat(count("SELECT max_hp - hp_remaining FROM raid")).isEqualTo(count("SELECT SUM(damage) FROM raid_hit"));
        assertThat(count("SELECT COUNT(*) FROM raid WHERE status = 'ACTIVE'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM guild_member")).isEqualTo(3);
    }

    @Test
    void aGuildmatesWagerWaitsForTheDemoPlayer() {
        assertThat(wagerService.list(idOf("demo")).wagers()).singleElement().satisfies(wager -> {
            assertThat(wager.status()).isEqualTo("OPEN");
            assertThat(wager.mine()).isFalse();
            assertThat(wager.fresh()).isTrue();
        });
    }

    @Test
    void theFeedHasFlexesWithKudos() {
        var feed = flexService.feed(idOf("demo"));

        assertThat(feed).hasSize(4);
        assertThat(feed).filteredOn(flex -> flex.text().equals("Three days in a row now."))
                .singleElement()
                .satisfies(flex -> assertThat(flex.kudos()).isEqualTo(2));
    }

    @Test
    void aSecondStartAndTheDailyResetChangeNothing() {
        List<Long> before = rowCounts();

        loader.run(new DefaultApplicationArguments());
        jdbc.sql("SELECT id FROM app_user").query(Long.class).list().forEach(habitService::rollOver);

        assertThat(rowCounts()).isEqualTo(before);
    }

    private List<Long> rowCounts() {
        return List.of("app_user", "habit", "habit_instance", "quest", "activity", "xp_event", "gold_event",
                        "player_item", "wager", "flex", "kudos", "reflection", "guild", "raid_hit").stream()
                .map(table -> count("SELECT COUNT(*) FROM " + table))
                .toList();
    }

    private long idOf(String username) {
        return jdbc.sql("SELECT id FROM app_user WHERE username = :username")
                .param("username", username)
                .query(Long.class)
                .single();
    }

    private long count(String sql) {
        return jdbc.sql(sql).query(Long.class).single();
    }
}
