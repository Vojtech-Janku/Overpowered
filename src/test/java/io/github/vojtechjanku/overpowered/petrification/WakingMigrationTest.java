package io.github.vojtechjanku.overpowered.petrification;

import java.time.LocalDate;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V54 makes the day a player wakes by hand an ordinary one from then on, and leaves the days that
 * were safe before it as they were. It runs here on a second copy of the tables, in a schema of its
 * own, stopped at V53 and filled by hand.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class WakingMigrationTest {

    private static final String SCHEMA = "before_v54";
    private static final LocalDate DEC_28 = LocalDate.parse("2026-12-28");

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void theTablesAsTheyWere() {
        flyway("53").migrate();
    }

    @AfterEach
    void dropThem() {
        jdbc.sql("DROP SCHEMA " + SCHEMA + " CASCADE").update();
    }

    @Test
    void theDaysThatWereSafeStaySafe() {
        long woken = stone(player("woken"), DEC_28.plusDays(10), DEC_28.plusDays(4));
        long still = stone(player("still"), DEC_28.plusDays(10), null);

        flyway("54").migrate();

        // The last day in stone: for the one who woke by hand the day they did, as it was then.
        assertThat(lastDayInStone(woken)).isEqualTo(DEC_28.plusDays(4));
        assertThat(lastDayInStone(still)).isEqualTo(DEC_28.plusDays(10));

        // From now on the days in stone end the day before, and there is no gap between the two.
        wake(still, DEC_28.plusDays(5), DEC_28.plusDays(6));
        assertThat(lastDayInStone(still)).isEqualTo(DEC_28.plusDays(5));
        assertThatThrownBy(() -> wake(still, DEC_28.plusDays(5), DEC_28.plusDays(7)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private Flyway flyway(String target) {
        return Flyway.configure().dataSource(dataSource).schemas(SCHEMA).target(target).load();
    }

    private long player(String username) {
        return jdbc.sql("INSERT INTO " + SCHEMA + ".app_user (username, password_hash, display_name, timezone, "
                        + "class_code, first_day, created_at) "
                        + "VALUES (:name, 'x', :name, 'Europe/Prague', 'BARD', current_date, now()) RETURNING id")
                .param("name", username)
                .query(Long.class)
                .single();
    }

    private long stone(long userId, LocalDate until, LocalDate wokenOn) {
        return jdbc.sql("INSERT INTO " + SCHEMA + ".petrification (user_id, from_day, until_day, reason, woken_on, "
                        + "created_at) VALUES (:userId, :from, :until, 'Away', :wokenOn, now()) RETURNING id")
                .param("userId", userId)
                .param("from", DEC_28)
                .param("until", until)
                .param("wokenOn", wokenOn)
                .query(Long.class)
                .single();
    }

    private void wake(long id, LocalDate until, LocalDate wokenOn) {
        jdbc.sql("UPDATE " + SCHEMA + ".petrification SET until_day = :until, woken_on = :wokenOn WHERE id = :id")
                .param("until", until)
                .param("wokenOn", wokenOn)
                .param("id", id)
                .update();
    }

    private LocalDate lastDayInStone(long id) {
        return jdbc.sql("SELECT until_day FROM " + SCHEMA + ".petrification WHERE id = :id")
                .param("id", id)
                .query(LocalDate.class)
                .single();
    }
}
