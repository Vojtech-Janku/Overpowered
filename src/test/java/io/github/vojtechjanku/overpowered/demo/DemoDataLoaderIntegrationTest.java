package io.github.vojtechjanku.overpowered.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;
import io.github.vojtechjanku.overpowered.habit.HabitService;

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
    JdbcClient jdbc;

    @Test
    void theDemoPlayerHasAHistoryAndOpenHabitsToday() {
        long demo = jdbc.sql("SELECT id FROM app_user WHERE username = 'demo'").query(Long.class).single();

        assertThat(habitService.todayInstances(demo)).hasSize(2).allSatisfy(habit -> {
            assertThat(habit.status()).isEqualTo("OPEN");
            assertThat(habit.streak()).isEqualTo(5);
        });
        // 13 perfect days and a missed one.
        assertThat(totalXp(demo, "AURA")).isEqualTo(13 * 10 - 5);
        // 13 days of 1 km (10 VIT, 5 STR) and 10 push-ups (10 STR).
        assertThat(totalXp(demo, "VIT")).isEqualTo(13 * 10);
        assertThat(totalXp(demo, "STR")).isEqualTo(13 * 15);
    }

    @Test
    void theRaidIsHurtButNotOver() {
        // 30 km and 20 km, 15 damage per km.
        assertThat(count("SELECT max_hp - hp_remaining FROM raid")).isEqualTo(750);
        assertThat(count("SELECT COUNT(*) FROM raid WHERE status = 'ACTIVE'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM guild_member")).isEqualTo(3);
    }

    @Test
    void aSecondStartAndTheDailyResetChangeNothing() {
        List<Long> before = rowCounts();

        loader.run(new DefaultApplicationArguments());
        jdbc.sql("SELECT id FROM app_user").query(Long.class).list().forEach(habitService::rollOver);

        assertThat(rowCounts()).isEqualTo(before);
    }

    private List<Long> rowCounts() {
        return List.of("app_user", "habit", "habit_instance", "activity", "xp_event", "guild", "raid_hit").stream()
                .map(table -> count("SELECT COUNT(*) FROM " + table))
                .toList();
    }

    private long totalXp(long userId, String stat) {
        return jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM xp_event WHERE user_id = :userId AND stat = :stat")
                .param("userId", userId)
                .param("stat", stat)
                .query(Long.class)
                .single();
    }

    private long count(String sql) {
        return jdbc.sql(sql).query(Long.class).single();
    }
}
