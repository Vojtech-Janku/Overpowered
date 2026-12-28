package io.github.vojtechjanku.overpowered.user;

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
 * V48 moves the latest end of a day from six to four in the morning. It runs here on a second copy
 * of the tables, in a schema of its own, stopped at V47 and filled by hand.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class DayEndMigrationTest {

    private static final String SCHEMA = "before_v48";

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void theTablesAsTheyWere() {
        flyway("47").migrate();
    }

    @AfterEach
    void dropThem() {
        jdbc.sql("DROP SCHEMA " + SCHEMA + " CASCADE").update();
    }

    @Test
    void aDayThatEndedAfterFourEndsAtFourNow() {
        for (int hour : new int[] {0, 3, 4, 5, 6}) player(hour);

        flyway("48").migrate();

        assertThat(jdbc.sql("SELECT day_ends_at FROM " + SCHEMA + ".app_user ORDER BY username").query(Integer.class).list())
                .containsExactly(0, 3, 4, 4, 4);
    }

    private void player(int dayEndsAt) {
        jdbc.sql("""
                INSERT INTO %s.app_user (username, password_hash, display_name, timezone, created_at, first_day, class_code, day_ends_at)
                VALUES (:name, 'hash', :name, 'Europe/Prague', now(), current_date, 'BARD', :hour)
                """.formatted(SCHEMA))
                .param("name", "ends-at-" + dayEndsAt)
                .param("hour", dayEndsAt)
                .update();
    }

    private Flyway flyway(String target) {
        return Flyway.configure().dataSource(dataSource).schemas(SCHEMA).target(target).load();
    }
}
