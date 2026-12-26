package io.github.vojtechjanku.overpowered.habit;

import java.time.LocalDate;
import java.util.List;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V35 gives back the Aura that missed days in a row cost before they were one fall. It runs here
 * on a second copy of the tables, in a schema of its own, stopped at V34 and filled by hand.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RepeatedFallsMigrationTest {

    private static final String SCHEMA = "before_v35";
    private static final LocalDate DEC_1 = LocalDate.parse("2026-12-01");

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void theTablesAsTheyWere() {
        flyway("34").migrate();
    }

    @AfterEach
    void dropThem() {
        jdbc.sql("DROP SCHEMA " + SCHEMA + " CASCADE").update();
    }

    @Test
    void ofMissedDaysInARowOnlyTheLastStaysAFall() {
        long away = player("away");
        for (int day = 0; day < 14; day++) event(away, "MISSED_DAY", -5, DEC_1.plusDays(day));
        event(away, "ATONEMENT", 3, DEC_1.plusDays(2));

        // Two stretches with a habit done between them, the second one a single day.
        long back = player("back");
        event(back, "PERFECT_DAY", 10, DEC_1);
        event(back, "MISSED_DAY", -5, DEC_1.plusDays(1));
        event(back, "MISSED_DAY", -5, DEC_1.plusDays(2));
        habitDone(back, DEC_1.plusDays(3));
        event(back, "MISSED_DAY", -5, DEC_1.plusDays(4));

        flyway("35").migrate();

        assertThat(falls(away)).containsExactly(DEC_1.plusDays(13));
        assertThat(aura(away)).isEqualTo(-5 + 3);
        assertThat(falls(back)).containsExactly(DEC_1.plusDays(2), DEC_1.plusDays(4));
        assertThat(aura(back)).isEqualTo(10 - 5 - 5);
    }

    private Flyway flyway(String target) {
        return Flyway.configure().dataSource(dataSource).schemas(SCHEMA).target(target).load();
    }

    private long player(String username) {
        long id = jdbc.sql("INSERT INTO " + SCHEMA + ".app_user (username, password_hash, display_name, timezone, "
                        + "class_code, created_at) VALUES (:name, 'x', :name, 'Europe/Prague', 'BARD', now()) RETURNING id")
                .param("name", username)
                .query(Long.class)
                .single();
        jdbc.sql("INSERT INTO " + SCHEMA + ".habit (user_id, title, created_at) VALUES (:id, 'Sing', now())")
                .param("id", id)
                .update();
        return id;
    }

    private void event(long userId, String source, int amount, LocalDate day) {
        jdbc.sql("INSERT INTO " + SCHEMA + ".xp_event (user_id, stat, amount, source, period_start, created_at) "
                        + "VALUES (:userId, 'AURA', :amount, :source, :day, now())")
                .param("userId", userId)
                .param("amount", amount)
                .param("source", source)
                .param("day", day)
                .update();
    }

    private void habitDone(long userId, LocalDate day) {
        jdbc.sql("INSERT INTO " + SCHEMA + ".habit_instance (habit_id, user_id, period_start, status, completed_at) "
                        + "SELECT id, user_id, :day, 'DONE', now() FROM " + SCHEMA + ".habit WHERE user_id = :userId")
                .param("userId", userId)
                .param("day", day)
                .update();
    }

    private List<LocalDate> falls(long userId) {
        return jdbc.sql("SELECT period_start FROM " + SCHEMA + ".xp_event "
                        + "WHERE user_id = :userId AND source = 'MISSED_DAY' ORDER BY period_start")
                .param("userId", userId)
                .query(LocalDate.class)
                .list();
    }

    private int aura(long userId) {
        return jdbc.sql("SELECT SUM(amount) FROM " + SCHEMA + ".xp_event WHERE user_id = :userId AND stat = 'AURA'")
                .param("userId", userId)
                .query(Integer.class)
                .single();
    }
}
